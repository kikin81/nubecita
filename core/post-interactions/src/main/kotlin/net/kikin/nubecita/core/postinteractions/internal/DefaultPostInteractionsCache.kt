package net.kikin.nubecita.core.postinteractions.internal

import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import net.kikin.nubecita.core.bookmarks.BookmarkRepository
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.session.SessionClearable
import net.kikin.nubecita.core.postinteractions.LikeRepostRepository
import net.kikin.nubecita.core.postinteractions.PendingState
import net.kikin.nubecita.core.postinteractions.PostEditOverlay
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.PublicationInteractionState
import net.kikin.nubecita.core.postinteractions.SubscriptionRepository
import net.kikin.nubecita.core.postinteractions.ThreadMuteRepository
import net.kikin.nubecita.core.profile.PinnedPostRepository
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.publication
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default implementation of [PostInteractionsCache]. See the interface
 * KDoc for the full contract.
 *
 * Holds:
 * - `_state`: the canonical state map. Exposed read-only via [state].
 * - `likeJobs` / `repostJobs`: single-flight guards keyed on postUri.
 *   Cleared when a network call resolves (in `finally`).
 *
 * Coroutine scope: writes are launched on the application-scoped
 * dispatcher (`@ApplicationScope CoroutineScope`) so they survive the
 * screen that initiated them leaving the back stack. Awaits the launched
 * job before returning so the calling VM gets the Result it can route.
 */
@Singleton
internal class DefaultPostInteractionsCache
    @Inject
    constructor(
        private val likeRepostRepository: LikeRepostRepository,
        private val bookmarkRepository: BookmarkRepository,
        private val threadMuteRepository: ThreadMuteRepository,
        private val pinnedPostRepository: PinnedPostRepository,
        private val subscriptionRepository: SubscriptionRepository,
        @param:ApplicationScope private val applicationScope: CoroutineScope,
    ) : PostInteractionsCache,
        SessionClearable {
        private val _state = MutableStateFlow<PersistentMap<String, PostInteractionState>>(persistentMapOf())
        private val likeJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
        private val repostJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
        private val bookmarkJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
        private val subscriptionJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
        private val threadMuteJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

        // One profile record holds the pin, so at most one pin write at a time.
        private val pinJob =
            java.util.concurrent.atomic
                .AtomicReference<kotlinx.coroutines.Job?>(null)

        override val state: StateFlow<PersistentMap<String, PostInteractionState>> = _state.asStateFlow()

        override fun seed(posts: List<PostUi>) {
            _state.update { current ->
                posts.fold(current) { acc, post ->
                    val existing = acc[post.id]
                    val merged =
                        when {
                            // Deletion outranks everything, including in-flight
                            // writes. The appview keeps serving a deleted post
                            // briefly, so without this the next refresh would
                            // seed it straight back into view.
                            existing?.isDeleted == true -> existing.withWireReplyCount(post).withWireOverlays(post)
                            // In-flight optimistic state takes precedence over wire data.
                            existing?.pendingLikeWrite == PendingState.Pending ||
                                existing?.pendingRepostWrite == PendingState.Pending ||
                                existing?.pendingBookmarkWrite == PendingState.Pending -> existing.withWireReplyCount(post).withWireOverlays(post)
                            // Cached likeUri non-null but wire says null: assume appview lag,
                            // preserve cache. Same for repost / bookmark.
                            existing != null &&
                                existing.viewerLikeUri != null &&
                                post.viewer.likeUri == null -> existing.withWireReplyCount(post).withWireOverlays(post)
                            existing != null &&
                                existing.viewerRepostUri != null &&
                                post.viewer.repostUri == null -> existing.withWireReplyCount(post).withWireOverlays(post)
                            existing != null &&
                                existing.isBookmarked &&
                                !post.viewer.isBookmarked -> existing.withWireReplyCount(post).withWireOverlays(post)
                            else ->
                                PostInteractionState(
                                    viewerLikeUri = post.viewer.likeUri,
                                    viewerRepostUri = post.viewer.repostUri,
                                    likeCount = post.stats.likeCount.toLong(),
                                    repostCount = post.stats.repostCount.toLong(),
                                    isBookmarked = post.viewer.isBookmarked,
                                    bookmarkCount = post.stats.bookmarkCount.toLong(),
                                    replyCount = post.stats.replyCount.toLong(),
                                    replyCountFloor = existing?.replyCountFloor?.liveAbove(post),
                                    threadMuteOverride = existing?.threadMuteOverride,
                                    pinOverride = existing?.pinOverride,
                                    edit = existing?.edit,
                                ).withWireOverlays(post)
                        }
                    acc.putting(post.id, merged.copy(publication = acc.resolvePublication(post)))
                }
            }
        }

        override suspend fun toggleLike(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            // Single-flight: if a like call is already in flight for this postUri,
            // return synthetic success without firing anything.
            if (likeJobs[postUri]?.isActive == true) {
                return Result.success(Unit)
            }

            val before = _state.value[postUri] ?: PostInteractionState()
            val optimistic =
                before.copy(
                    viewerLikeUri = if (before.viewerLikeUri == null) PENDING_LIKE_SENTINEL else null,
                    likeCount = (before.likeCount + if (before.viewerLikeUri == null) 1 else -1).coerceAtLeast(0),
                    pendingLikeWrite = PendingState.Pending,
                )
            _state.update { it.putting(postUri, optimistic) }

            val job =
                applicationScope.async {
                    val callResult =
                        runCatchingCancellable {
                            if (before.viewerLikeUri == null) {
                                likeRepostRepository.like(StrongRef(uri = AtUri(postUri), cid = Cid(postCid))).getOrThrow()
                            } else {
                                likeRepostRepository.unlike(AtUri(before.viewerLikeUri)).getOrThrow()
                                null
                            }
                        }

                    callResult.fold(
                        onSuccess = { newLikeUri: AtUri? ->
                            _state.update {
                                // Merge only this write's fields into the latest entry: a
                                // mute or pin that landed meanwhile must survive.
                                it.mergeAt(postUri) { now ->
                                    now.copy(viewerLikeUri = newLikeUri?.raw, pendingLikeWrite = PendingState.None)
                                }
                            }
                            Result.success(Unit)
                        },
                        onFailure = { throwable ->
                            _state.update {
                                it.mergeAt(postUri) { now ->
                                    now.copy(
                                        viewerLikeUri = before.viewerLikeUri,
                                        likeCount = before.likeCount,
                                        pendingLikeWrite = before.pendingLikeWrite,
                                    )
                                }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            likeJobs[postUri] = job
            return try {
                job.await()
            } finally {
                likeJobs.remove(postUri)
            }
        }

        override suspend fun toggleRepost(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            if (repostJobs[postUri]?.isActive == true) {
                return Result.success(Unit)
            }

            val before = _state.value[postUri] ?: PostInteractionState()
            val optimistic =
                before.copy(
                    viewerRepostUri = if (before.viewerRepostUri == null) PENDING_REPOST_SENTINEL else null,
                    repostCount = (before.repostCount + if (before.viewerRepostUri == null) 1 else -1).coerceAtLeast(0),
                    pendingRepostWrite = PendingState.Pending,
                )
            _state.update { it.putting(postUri, optimistic) }

            val job =
                applicationScope.async {
                    val callResult =
                        runCatchingCancellable {
                            if (before.viewerRepostUri == null) {
                                likeRepostRepository.repost(StrongRef(uri = AtUri(postUri), cid = Cid(postCid))).getOrThrow()
                            } else {
                                likeRepostRepository.unrepost(AtUri(before.viewerRepostUri)).getOrThrow()
                                null
                            }
                        }

                    callResult.fold(
                        onSuccess = { newRepostUri: AtUri? ->
                            _state.update {
                                it.mergeAt(postUri) { now ->
                                    now.copy(viewerRepostUri = newRepostUri?.raw, pendingRepostWrite = PendingState.None)
                                }
                            }
                            Result.success(Unit)
                        },
                        onFailure = { throwable ->
                            _state.update {
                                it.mergeAt(postUri) { now ->
                                    now.copy(
                                        viewerRepostUri = before.viewerRepostUri,
                                        repostCount = before.repostCount,
                                        pendingRepostWrite = before.pendingRepostWrite,
                                    )
                                }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            repostJobs[postUri] = job
            return try {
                job.await()
            } finally {
                repostJobs.remove(postUri)
            }
        }

        override suspend fun toggleBookmark(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            if (bookmarkJobs[postUri]?.isActive == true) {
                return Result.success(Unit)
            }

            val before = _state.value[postUri] ?: PostInteractionState()
            // Both create and delete take the post's own StrongRef — there is no
            // separate bookmark-record URI (see BookmarkRepository).
            val ref = StrongRef(uri = AtUri(postUri), cid = Cid(postCid))
            val optimistic =
                before.copy(
                    isBookmarked = !before.isBookmarked,
                    bookmarkCount = (before.bookmarkCount + if (before.isBookmarked) -1 else 1).coerceAtLeast(0),
                    pendingBookmarkWrite = PendingState.Pending,
                )
            _state.update { it.putting(postUri, optimistic) }

            val job =
                applicationScope.async {
                    runCatchingCancellable {
                        if (before.isBookmarked) {
                            bookmarkRepository.unbookmark(ref).getOrThrow()
                        } else {
                            bookmarkRepository.bookmark(ref).getOrThrow()
                        }
                    }.fold(
                        onSuccess = {
                            _state.update {
                                it.mergeAt(postUri) { now -> now.copy(pendingBookmarkWrite = PendingState.None) }
                            }
                            Result.success(Unit)
                        },
                        onFailure = { throwable ->
                            _state.update {
                                it.mergeAt(postUri) { now ->
                                    now.copy(
                                        isBookmarked = before.isBookmarked,
                                        bookmarkCount = before.bookmarkCount,
                                        pendingBookmarkWrite = before.pendingBookmarkWrite,
                                    )
                                }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            bookmarkJobs[postUri] = job
            return try {
                job.await()
            } finally {
                bookmarkJobs.remove(postUri)
            }
        }

        override suspend fun togglePin(
            postUri: String,
            postCid: String,
            target: Boolean?,
        ): Result<Boolean?> {
            if (pinJob.get()?.isActive == true) return Result.success(null)
            val current = _state.value[postUri]
            val isPinnedNow = current?.isPinned == true
            // An explicit target (the menu's Pin vs Unpin) wins over toggling, so a
            // stale "Unpin" can never pin; already there → no write.
            val target = target ?: !isPinnedNow
            if (target == isPinnedNow && current?.pinOverride == null) return Result.success(target)

            // Flip this post, and (when pinning) clear every other pinned post,
            // atomically. A post absent from the cache is not inserted — a
            // default entry would zero its counts on merge — so it simply
            // isn't flipped; every surface seeds before it renders.
            var before: Map<String, PostInteractionState> = emptyMap()
            _state.update { map ->
                // Only B's author's pins move: another author's pinned post (as the
                // appview may flag it) is never touched.
                val author = postUri.atUriAuthority()
                val affected =
                    map.filter { (id, state) ->
                        id == postUri || (target && state.isPinned && id.atUriAuthority() == author)
                    }
                before = affected
                affected.entries.fold(map) { acc, (id, state) ->
                    val pinned = id == postUri && target
                    acc.putting(id, state.copy(isPinned = pinned, pinOverride = pinned))
                }
            }

            val job =
                applicationScope.async {
                    runCatchingCancellable {
                        if (target) {
                            pinnedPostRepository.pin(uri = postUri, cid = postCid).getOrThrow()
                        } else {
                            pinnedPostRepository.unpin(uri = postUri).getOrThrow()
                        }
                    }.fold(
                        onSuccess = { Result.success<Boolean?>(target) },
                        onFailure = { throwable ->
                            _state.update { map ->
                                before.entries.fold(map) { acc, (id, previous) ->
                                    acc.mergeAt(id) { now -> now.copy(isPinned = previous.isPinned, pinOverride = previous.pinOverride) }
                                }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            pinJob.set(job)
            // The job clears its own guard: the awaiting caller (a VM scope) can be
            // cancelled while the write keeps running on the application scope,
            // and a finally there would reopen the guard mid-write.
            job.invokeOnCompletion { pinJob.compareAndSet(job, null) }
            return job.await()
        }

        override suspend fun toggleThreadMute(
            postUri: String,
            threadRootUri: String?,
            target: Boolean?,
        ): Result<Boolean> {
            val current = _state.value[postUri] ?: PostInteractionState()
            // The caller's PostUi root wins when the cache has none (an unseeded
            // or locally-projected post, e.g. a just-sent reply).
            val threadKey = current.threadRootUri ?: threadRootUri ?: postUri
            if (threadMuteJobs[threadKey]?.isActive == true) {
                return Result.success(current.isThreadMuted)
            }
            // An explicit target (the menu's Mute vs Unmute) wins over toggling, so
            // a stale menu can never invert the request; already there → no write.
            val target = target ?: !current.isThreadMuted
            if (target == current.isThreadMuted && current.threadMuteOverride == null) {
                return Result.success(target)
            }

            // Snapshot the thread's posts and flip them all in one atomic update.
            var before: Map<String, PostInteractionState> = emptyMap()
            _state.update { map ->
                val inThread = map.filter { (id, state) -> (state.threadRootUri ?: id) == threadKey }
                before = inThread
                inThread.entries.fold(map) { acc, (id, state) ->
                    acc.putting(id, state.copy(isThreadMuted = target, threadMuteOverride = target))
                }
            }

            val job =
                applicationScope.async {
                    runCatchingCancellable {
                        if (target) {
                            threadMuteRepository.mute(threadKey).getOrThrow()
                        } else {
                            threadMuteRepository.unmute(threadKey).getOrThrow()
                        }
                    }.fold(
                        onSuccess = { Result.success(target) },
                        onFailure = { throwable ->
                            // Restore only the thread-mute fields, so a like or
                            // bookmark that landed meanwhile is not rolled back too.
                            _state.update { map ->
                                before.entries.fold(map) { acc, (id, previous) ->
                                    acc.mergeAt(id) { now ->
                                        now.copy(
                                            isThreadMuted = previous.isThreadMuted,
                                            threadMuteOverride = previous.threadMuteOverride,
                                        )
                                    }
                                }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            threadMuteJobs[threadKey] = job
            // Cleared by the job itself, not the (cancellable) awaiting caller.
            job.invokeOnCompletion { threadMuteJobs.remove(threadKey, job) }
            return job.await()
        }

        override suspend fun setSubscribed(
            postUri: String,
            subscribed: Boolean,
        ): Result<Unit> {
            val current =
                _state.value[postUri]?.publication
                    ?: return Result.failure(IllegalStateException("no publication to subscribe to"))
            val publicationUri = current.subscription.publicationUri
            if (current.subscription.isSubscribed == subscribed || subscriptionJobs[publicationUri]?.isActive == true) {
                return Result.success(Unit)
            }

            var before: Map<String, PublicationInteractionState> = emptyMap()
            _state.update { map ->
                before = map.publicationEntries(publicationUri)
                map.updatePublication(publicationUri) { _, now -> now.changedTo(subscribed) }
            }

            val job =
                applicationScope.async {
                    runCatchingCancellable {
                        if (subscribed) {
                            subscriptionRepository.subscribe(publicationUri).getOrThrow()
                        } else {
                            val recordUri = requireNotNull(current.subscription.recordUri) { "subscription has no record" }
                            subscriptionRepository.unsubscribe(recordUri).getOrThrow()
                            null
                        }
                    }.fold(
                        onSuccess = { recordUri ->
                            _state.update { map ->
                                map.updatePublication(publicationUri) { _, now ->
                                    now.copy(subscription = now.subscription.copy(isSubscribed = subscribed, recordUri = recordUri))
                                }
                            }
                            Result.success(Unit)
                        },
                        onFailure = { throwable ->
                            _state.update { map ->
                                // A post seeded during the write took the change over and has no state of its own to go back to.
                                map.updatePublication(publicationUri) { id, _ -> before[id] ?: current }
                            }
                            Result.failure(throwable)
                        },
                    )
                }
            subscriptionJobs[publicationUri] = job
            // Cleared by the job itself, not the (cancellable) awaiting caller.
            job.invokeOnCompletion { subscriptionJobs.remove(publicationUri, job) }
            return job.await()
        }

        override fun markDeleted(postUri: String) {
            _state.update { current ->
                val existing = current[postUri] ?: PostInteractionState()
                current.putting(postUri, existing.copy(isDeleted = true))
            }
        }

        override fun markEdited(
            postUri: String,
            edit: PostEditOverlay,
        ) {
            _state.update { current ->
                // Only a post some surface seeded: a fresh entry would carry zero
                // counts, and merging it would blank the post's stats. A post not
                // on screen loads the edited version from the wire anyway.
                val existing = current[postUri] ?: return@update current
                current.putting(postUri, existing.copy(edit = edit))
            }
        }

        override fun noteReplySent(parentUri: String) {
            _state.update { current ->
                val existing = current[parentUri] ?: return@update current
                val shown = maxOf(existing.replyCount, existing.replyCountFloor ?: 0)
                current.putting(parentUri, existing.copy(replyCountFloor = shown + 1))
            }
        }

        override fun noteReplyDiscarded(parentUri: String) {
            _state.update { current ->
                val existing = current[parentUri] ?: return@update current
                val floor = existing.replyCountFloor ?: return@update current
                current.putting(parentUri, existing.copy(replyCountFloor = (floor - 1).takeIf { it > existing.replyCount }))
            }
        }

        override fun clear() {
            _state.value = persistentMapOf()
        }

        // SessionClearable — delegates to clear() so sign-out and the
        // PostInteractionsCache.clear() contract stay in sync. The
        // override is `suspend` to match the interface; the body itself
        // is a synchronous StateFlow assignment.
        override suspend fun clearSession() = clear()

        /**
         * Test-only seam: directly inserts [state] for [postUri] without going through
         * `seed(List<PostUi>)`. Type-safe alternative to reaching `_state` via reflection.
         * Do NOT call from production code.
         */
        @org.jetbrains.annotations.TestOnly
        internal fun putForTest(
            postUri: String,
            state: PostInteractionState,
        ) {
            _state.update { it.putting(postUri, state) }
        }
    }

/**
 * Apply [block] to the LATEST entry for [postUri], so a completing or rolled-back
 * write touches only its own fields. A missing entry (the cache was cleared on
 * sign-out meanwhile) stays missing instead of being recreated.
 */
private fun PersistentMap<String, PostInteractionState>.mergeAt(
    postUri: String,
    block: (PostInteractionState) -> PostInteractionState,
): PersistentMap<String, PostInteractionState> = this[postUri]?.let { putting(postUri, block(it)) } ?: this

/** Keeps the latest wire reply count (the floor's base) when the rest of [this] is preserved. */
private fun PostInteractionState.withWireReplyCount(post: PostUi): PostInteractionState = copy(replyCount = post.stats.replyCount.toLong(), replyCountFloor = replyCountFloor?.liveAbove(post))

/**
 * Refresh the server-sourced overlay fields from [post], honouring any local
 * override: an override is kept until the wire reports the same value, then
 * cleared so the server is the source of truth again.
 */
private fun PostInteractionState.withWireOverlays(post: PostUi): PostInteractionState {
    val (muted, muteOverride) = resolveOverride(wire = post.viewer.isThreadMuted, override = threadMuteOverride)
    val (pinned, pinnedOverride) = resolveOverride(wire = post.viewer.isPinned, override = pinOverride)
    return copy(
        threadRootUri = post.threadRootUri,
        isThreadMuted = muted,
        threadMuteOverride = muteOverride,
        isPinned = pinned,
        pinOverride = pinnedOverride,
    )
}

/**
 * The publication state [post] should have: what the server says, unless an
 * unconfirmed local change says otherwise. That change may have been made from another
 * post of the publication, so all of them are looked at; only the rare post that links
 * to a publication pays for it.
 */
private fun PersistentMap<String, PostInteractionState>.resolvePublication(post: PostUi): PublicationInteractionState? {
    val linked = post.embed.publication ?: return null
    // Loaded before sign-in, so it says nothing newer than what is already known.
    val subscription = linked.subscription ?: return this[post.id]?.publication
    val wire = PublicationInteractionState(subscription, linked.subscriberCount)
    val own = this[post.id]?.publication?.takeIf { it.isLocalFor(subscription.publicationUri) }
    val local = own ?: values.firstNotNullOfOrNull { state -> state.publication?.takeIf { it.isLocalFor(subscription.publicationUri) } }
    return if (local == null || local.subscription.isSubscribed == subscription.isSubscribed) wire else local
}

private fun PublicationInteractionState.isLocalFor(publicationUri: String): Boolean = isLocal && subscription.publicationUri == publicationUri

/** The state right after a tap. A count the server didn't send stays unknown. */
private fun PublicationInteractionState.changedTo(subscribed: Boolean): PublicationInteractionState =
    PublicationInteractionState(
        subscription = subscription.copy(isSubscribed = subscribed, recordUri = null),
        subscriberCount = subscriberCount?.let { it + if (subscribed) 1 else -1 }?.takeIf { it > 0 },
        isLocal = true,
    )

private fun Map<String, PostInteractionState>.publicationEntries(publicationUri: String): Map<String, PublicationInteractionState> =
    buildMap {
        this@publicationEntries.forEach { (id, state) ->
            state.publication?.takeIf { it.subscription.publicationUri == publicationUri }?.let { put(id, it) }
        }
    }

/** Applies [block] to the publication state of every post of [publicationUri]. */
private fun PersistentMap<String, PostInteractionState>.updatePublication(
    publicationUri: String,
    block: (id: String, now: PublicationInteractionState) -> PublicationInteractionState,
): PersistentMap<String, PostInteractionState> =
    publicationEntries(publicationUri).entries.fold(this) { acc, (id, now) ->
        acc.mergeAt(id) { it.copy(publication = block(id, now)) }
    }

private fun resolveOverride(
    wire: Boolean,
    override: Boolean?,
): Pair<Boolean, Boolean?> =
    when (override) {
        null, wire -> wire to null
        else -> override to override
    }

/** A floor the wire count has reached no longer does anything; drop it. */
private fun Long.liveAbove(post: PostUi): Long? = takeIf { it > post.stats.replyCount }

/** The DID authority of an `at://<did>/<collection>/<rkey>` URI. */
private fun String.atUriAuthority(): String = removePrefix("at://").substringBefore('/')
