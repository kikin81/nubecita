package net.kikin.nubecita.core.postinteractions

import kotlinx.collections.immutable.PersistentMap
import kotlinx.coroutines.flow.StateFlow
import net.kikin.nubecita.data.models.PostUi

/**
 * Singleton cache + broadcast layer for post interactions (like / repost).
 *
 * Owns the canonical "is post X liked/reposted right now" state across the
 * app session. Every screen that renders PostCards subscribes to [state]
 * and projects the cached interaction onto its own `PostUi` list. A like
 * on PostDetail mutates the cache; Feed's subscriber receives the
 * emission and re-renders without re-fetching.
 *
 * # Subscriber pattern
 *
 * ```kotlin
 * viewModelScope.launch {
 *     cache.state
 *         .map { interactionMap -> currentItems().applyInteractions(interactionMap) }
 *         .distinctUntilChanged()
 *         .collect { setState { copy(items = it) } }
 * }
 * ```
 *
 * # Seed contract
 *
 * Every screen that LOADS posts (initial fetch, refresh, pagination)
 * MUST call [seed] with the loaded wire posts. The cache merges wire
 * data with any in-flight optimistic state, preserving pending writes
 * against the appview's eventual consistency lag.
 *
 * # Toggle contract
 *
 * [toggleLike] and [toggleRepost] are suspending and single-flight per
 * postUri. Double-taps during in-flight return [Result.success] without
 * re-firing the network call. On failure, the cache rolls back state
 * internally and returns [Result.failure] so the calling VM can route
 * the error to its own effect channel.
 *
 * # Sign-out
 *
 * [clear] resets the cache. Wired into `:core/auth/DefaultAuthRepository`
 * to fire before session revocation.
 */
interface PostInteractionsCache {
    /**
     * Canonical interaction state per postUri. Emits on every mutation
     * ([toggleLike] / [toggleRepost] / [seed] / [clear]).
     *
     * Keyed by `PostUi.id` (the post's AtUri).
     */
    val state: StateFlow<PersistentMap<String, PostInteractionState>>

    /**
     * Seed / refresh the cache from freshly-loaded wire posts. Idempotent;
     * safe to call on every wire fetch (initial load, refresh, tab switch,
     * pagination page).
     *
     * Merger rules:
     * - If `cache[postUri].pendingLikeWrite == Pending` OR
     *   `pendingRepostWrite == Pending`: preserve existing state entirely.
     *   Wire data is presumed stale during in-flight writes.
     * - Else if `cache[postUri].viewerLikeUri != null` AND wire's
     *   `viewer.likeUri == null`: preserve cache state for this post
     *   (atproto appview lags; user's recent like not yet indexed).
     * - Else: seed from wire (counts, viewerLikeUri/viewerRepostUri).
     *
     * Same shape for repost.
     */
    fun seed(posts: List<PostUi>)

    /**
     * Toggle like for [postUri]. Suspending: returns when the network call
     * resolves (success or failure).
     *
     * Behavior:
     * 1. Single-flight: if a like call is already in flight for this
     *    postUri, returns `Result.success(Unit)` synthetically without
     *    dispatching anything.
     * 2. Optimistic flip: writes a new state with `pendingLikeWrite =
     *    Pending`, flipped viewerLikeUri (null → PENDING_LIKE_SENTINEL or
     *    vice-versa), and ±1 likeCount delta. Emits.
     * 3. Fires the underlying repository call.
     * 4. Success: promotes pending to real (wire-returned AtUri on like;
     *    null on unlike); clears pendingLikeWrite. Emits.
     * 5. Failure: rolls back to the pre-tap snapshot; clears
     *    pendingLikeWrite. Emits. Returns `Result.failure(throwable)`.
     *
     * @param postUri The post's AtUri (`PostUi.id`).
     * @param postCid The post's CID (`PostUi.cid`), required for the
     *   `StrongRef` that `app.bsky.feed.like` records.
     */
    suspend fun toggleLike(
        postUri: String,
        postCid: String,
    ): Result<Unit>

    /**
     * Symmetric for repost. Same single-flight semantics, same rollback
     * shape, same return contract.
     */
    suspend fun toggleRepost(
        postUri: String,
        postCid: String,
    ): Result<Unit>

    /**
     * Toggle bookmark for [postUri]. Same single-flight + optimistic-flip +
     * rollback contract as [toggleLike], except the state is a boolean
     * ([PostInteractionState.isBookmarked]) with no record URI: the underlying
     * `BookmarkRepository.bookmark` / `unbookmark` calls (AT Protocol
     * `app.bsky.bookmark.createBookmark` / `deleteBookmark`) both key off the
     * post's own `StrongRef`, so [postCid] is required to build it.
     */
    suspend fun toggleBookmark(
        postUri: String,
        postCid: String,
    ): Result<Unit>

    /**
     * Make [postUri] liked ([liked] = true) or not, from whatever the cache
     * holds now: a call that would change nothing sends nothing and succeeds.
     * Otherwise it is [toggleLike], with its single-flight, optimistic flip and
     * rollback. Used to finish a like a guest tapped before signing in, where
     * toggling could undo a like the account already had.
     *
     * Seed the post first: an unseeded post counts as not liked.
     */
    suspend fun setLiked(
        postUri: String,
        postCid: String,
        liked: Boolean,
    ): Result<Unit> = if ((state.value[postUri]?.viewerLikeUri != null) == liked) Result.success(Unit) else toggleLike(postUri, postCid)

    /** [setLiked] for repost. */
    suspend fun setReposted(
        postUri: String,
        postCid: String,
        reposted: Boolean,
    ): Result<Unit> = if ((state.value[postUri]?.viewerRepostUri != null) == reposted) Result.success(Unit) else toggleRepost(postUri, postCid)

    /** [setLiked] for bookmark. */
    suspend fun setBookmarked(
        postUri: String,
        postCid: String,
        bookmarked: Boolean,
    ): Result<Unit> = if ((state.value[postUri]?.isBookmarked ?: false) == bookmarked) Result.success(Unit) else toggleBookmark(postUri, postCid)

    /**
     * Record that the post at [postUri] was deleted, so every surface holding
     * it drops it on the next emission — not only the one it was deleted from.
     *
     * Called after the PDS accepts the deletion, never optimistically: the
     * flag is one-way, so setting it for a delete that then failed would hide
     * a post that still exists.
     */
    fun markDeleted(postUri: String)

    /**
     * Record the viewer's confirmed edit of [postUri], so every surface holding
     * the post shows [edit] on its next emission. Called only once Bluesky's
     * AppView serves the edited version: an unconfirmed edit may have been
     * rejected, and showing it would claim a change that didn't happen.
     */
    fun markEdited(
        postUri: String,
        edit: PostEditOverlay,
    ) = Unit

    /**
     * Pin [postUri] to the viewer's profile, or unpin it if it is pinned.
     * Pinning optimistically clears the pin from any other cached post (one
     * profile record holds one pin) and rolls everything back on failure.
     *
     * Returns the new pinned value, or `success(null)` when the call was
     * ignored because another pin write is already in flight. Defaulted so
     * test doubles that don't exercise pinning need no change.
     */
    suspend fun togglePin(
        postUri: String,
        postCid: String,
        target: Boolean? = null,
    ): Result<Boolean?> = Result.failure(UnsupportedOperationException("togglePin"))

    /**
     * Mute or unmute the thread [postUri] belongs to (keyed by its thread root),
     * optimistically flipping every cached post in that thread and rolling back
     * on failure. Returns the new muted value. A call while a write for the same
     * thread is in flight is ignored and returns the current value.
     *
     * Defaulted so test doubles that don't exercise thread mute need no change.
     */
    suspend fun toggleThreadMute(
        postUri: String,
        threadRootUri: String? = null,
        target: Boolean? = null,
    ): Result<Boolean> = Result.failure(UnsupportedOperationException("toggleThreadMute"))

    /**
     * Subscribe the viewer to the publication [postUri] links to, or unsubscribe them.
     * Every cached post of that publication changes at once, and changes back on
     * failure. Nothing is written when it already is so, or while a write for the same
     * publication is in flight.
     *
     * Seed the post first: without a [PostInteractionState.publication] it fails.
     *
     * Defaulted so test doubles that don't exercise subscribing need no change.
     */
    suspend fun setSubscribed(
        postUri: String,
        subscribed: Boolean,
    ): Result<Unit> = Result.failure(UnsupportedOperationException("setSubscribed"))

    /**
     * The viewer just sent a reply to [parentUri]: raise its reply count by one
     * on every surface. A no-op for a post no surface has loaded.
     */
    fun noteReplySent(parentUri: String) = Unit

    /** Undo one [noteReplySent], for a failed reply the viewer discarded. */
    fun noteReplyDiscarded(parentUri: String) = Unit

    /**
     * Reset the cache. Called by `:core/auth/DefaultAuthRepository.signOut`
     * before session revocation so a re-login starts with a fresh
     * canonical state.
     */
    fun clear()
}
