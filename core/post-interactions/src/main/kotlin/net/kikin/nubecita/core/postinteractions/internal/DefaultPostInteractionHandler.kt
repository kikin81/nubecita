package net.kikin.nubecita.core.postinteractions.internal

import io.github.kikin81.atproto.runtime.AtUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.actors.MuteRepository
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.InteractPost
import net.kikin.nubecita.core.analytics.LinkCardAction
import net.kikin.nubecita.core.analytics.LinkCardTap
import net.kikin.nubecita.core.analytics.PostAction
import net.kikin.nubecita.core.analytics.PostMenuAction
import net.kikin.nubecita.core.analytics.PostMenuSelect
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.PostTextTap
import net.kikin.nubecita.core.analytics.PostTextTarget
import net.kikin.nubecita.core.analytics.Share
import net.kikin.nubecita.core.analytics.ShareMethod
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.InteractionEffect
import net.kikin.nubecita.core.postinteractions.InteractionError
import net.kikin.nubecita.core.postinteractions.InteractionNotice
import net.kikin.nubecita.core.postinteractions.PostDeletionListener
import net.kikin.nubecita.core.postinteractions.PostDeletionRepository
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.PostTapMarkers
import net.kikin.nubecita.core.postinteractions.googleTranslateUrl
import net.kikin.nubecita.core.postinteractions.sharing.toShareIntent
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.LinkCardTarget
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.publication
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * Default implementation of [PostInteractionHandler].
 *
 * Inject one instance per ViewModel (unscoped). Call [bind] once from
 * the owning VM's `init` block before dispatching any interaction.
 *
 * # Per-URI double-tap guard
 *
 * [onLike] / [onRepost] guard against duplicate taps on the same post URI
 * via [activeLikeJobs] / [activeRepostJobs]: if a job for [PostUi.id] is
 * already active when the second tap arrives, the second call returns
 * immediately without firing analytics or a network call. This matches the
 * pattern in the existing `PostInteractionsCache` (which already
 * single-flights the network layer) and prevents duplicate analytics
 * logging that a timing race would otherwise cause.
 *
 * # Effect delivery
 *
 * [interactionEffects] is backed by an [Channel.UNLIMITED]-capacity
 * [Channel], matching the [MviViewModel][net.kikin.nubecita.core.common.mvi.MviViewModel]
 * effect pattern: emitters never suspend or drop, and each element is
 * consumed by exactly one collector.
 *
 * # Analytics
 *
 * Analytics events fire optimistically at the call site (before the
 * network resolves), consistent with the existing `FeedViewModel`
 * behavior. The per-URI guard ensures each user tap produces at most one
 * analytics event.
 */
internal class DefaultPostInteractionHandler
    @Inject
    constructor(
        private val cache: PostInteractionsCache,
        private val muteRepository: MuteRepository,
        private val analytics: AnalyticsClient,
        private val postDeletionRepository: PostDeletionRepository,
        private val postDeletionListeners: Set<@JvmSuppressWildcards PostDeletionListener>,
        private val reviewManager: ReviewManager,
        private val sessionStateProvider: SessionStateProvider,
    ) : PostInteractionHandler {
        // ──────────────────────────────────────────────────────────────────────
        // Binding state — set once per VM lifecycle via bind()
        // ──────────────────────────────────────────────────────────────────────

        private var surface: PostSurface = PostSurface.Feed
        private var scope: CoroutineScope? = null

        // ──────────────────────────────────────────────────────────────────────
        // Public streams
        // ──────────────────────────────────────────────────────────────────────

        private val _tapMarkers = MutableStateFlow(PostTapMarkers())
        override val tapMarkers: StateFlow<PostTapMarkers> = _tapMarkers.asStateFlow()

        /**
         * Unlimited-capacity channel: emitters never suspend or drop, each
         * element is delivered to exactly one collector. Mirrors the
         * [net.kikin.nubecita.core.common.mvi.MviViewModel] effects channel.
         */
        private val _interactionEffects = Channel<InteractionEffect>(Channel.UNLIMITED)
        override val interactionEffects: Flow<InteractionEffect> = _interactionEffects.receiveAsFlow()

        // ──────────────────────────────────────────────────────────────────────
        // Per-URI job guards (prevent double-tap duplicate analytics + calls)
        // ──────────────────────────────────────────────────────────────────────

        private val activeLikeJobs = ConcurrentHashMap<String, Job>()
        private val activeRepostJobs = ConcurrentHashMap<String, Job>()
        private val activeBookmarkJobs = ConcurrentHashMap<String, Job>()
        private val activeSubscriptionJobs = ConcurrentHashMap<String, Job>()
        private val activeDeleteJobs = ConcurrentHashMap<String, Job>()

        // ──────────────────────────────────────────────────────────────────────
        // PostInteractionHandler contract
        // ──────────────────────────────────────────────────────────────────────

        override fun bind(
            surface: PostSurface,
            scope: CoroutineScope,
        ) {
            this.surface = surface
            this.scope = scope
        }

        override fun onLike(post: PostUi) {
            if (requireSignIn(PendingAction.Like(uri = post.id, cid = post.cid), SignInTrigger.Like)) return
            // Per-URI guard: ignore a second tap while the first is in flight.
            if (activeLikeJobs[post.id]?.isActive == true) return

            val action = if (post.viewer.isLikedByViewer) PostAction.Unlike else PostAction.Like
            analytics.log(InteractPost(action = action, surface = surface))
            _tapMarkers.value = _tapMarkers.value.copy(lastLikeTapPostUri = post.id)

            val job =
                requireScope().launch {
                    cache
                        .toggleLike(post.id, post.cid)
                        // A like is the reader path's proof of real use for the
                        // review prompt; an unlike isn't.
                        .onSuccess { if (action == PostAction.Like) reviewManager.recordLike() }
                        .onFailure { emitError(it) }
                }
            activeLikeJobs[post.id] = job
            job.invokeOnCompletion { activeLikeJobs.remove(post.id, job) }
        }

        override fun onBookmark(post: PostUi) {
            if (requireSignIn(PendingAction.Bookmark(uri = post.id, cid = post.cid), SignInTrigger.Bookmark)) return
            // Per-URI guard: ignore a second tap while the first is in flight.
            if (activeBookmarkJobs[post.id]?.isActive == true) return

            val action = if (post.viewer.isBookmarked) PostAction.Unbookmark else PostAction.Bookmark
            analytics.log(InteractPost(action = action, surface = surface))

            val job =
                requireScope().launch {
                    cache
                        .toggleBookmark(post.id, post.cid)
                        .onFailure { emitError(it) }
                }
            activeBookmarkJobs[post.id] = job
            job.invokeOnCompletion { activeBookmarkJobs.remove(post.id, job) }
        }

        override fun onRepost(post: PostUi) {
            if (requireSignIn(PendingAction.Repost(uri = post.id, cid = post.cid), SignInTrigger.Repost)) return
            if (activeRepostJobs[post.id]?.isActive == true) return

            val action = if (post.viewer.isRepostedByViewer) PostAction.Unrepost else PostAction.Repost
            analytics.log(InteractPost(action = action, surface = surface))
            _tapMarkers.value = _tapMarkers.value.copy(lastRepostTapPostUri = post.id)

            val job =
                requireScope().launch {
                    cache
                        .toggleRepost(post.id, post.cid)
                        .onFailure { emitError(it) }
                }
            activeRepostJobs[post.id] = job
            job.invokeOnCompletion { activeRepostJobs.remove(post.id, job) }
        }

        override fun onSubscribe(post: PostUi) {
            val subscription = post.embed.publication?.subscription ?: return
            if (requireSignIn(PendingAction.Subscribe(uri = post.id), SignInTrigger.Subscribe)) return
            if (activeSubscriptionJobs[post.id]?.isActive == true) return

            val action = if (subscription.isSubscribed) PostAction.Unsubscribe else PostAction.Subscribe
            analytics.log(InteractPost(action = action, surface = surface))

            seedIfUncached(post)
            val job =
                requireScope().launch {
                    cache
                        .setSubscribed(post.id, subscribed = !subscription.isSubscribed)
                        .onFailure { emitError(it) }
                }
            activeSubscriptionJobs[post.id] = job
            job.invokeOnCompletion { activeSubscriptionJobs.remove(post.id, job) }
        }

        override fun onReply(post: PostUi) {
            emit(InteractionEffect.NavigateToComposer(replyToUri = post.id, quoteUri = null))
        }

        override fun onQuote(post: PostUi) {
            emit(InteractionEffect.NavigateToComposer(replyToUri = null, quoteUri = post.id))
        }

        override fun onShare(post: PostUi) {
            analytics.log(Share(method = ShareMethod.ShareSheet, surface = surface))
            emit(InteractionEffect.SharePost(post.toShareIntent()))
        }

        override fun onShareLongPress(post: PostUi) {
            analytics.log(Share(method = ShareMethod.CopyLink, surface = surface))
            emit(InteractionEffect.CopyPermalink(post.toShareIntent().permalink))
        }

        override fun onConfirmDeletePost(post: PostUi) {
            // Per-URI guard, same idiom as onLike/onRepost/onBookmark. It
            // matters more here: until 8vsx.3 removes the post from the list,
            // it stays on screen after a successful delete, so a second
            // confirmation is easy to reach. The second call would get a
            // record-not-found from the PDS and surface an error for a post
            // that was in fact deleted. Sequential re-taps (after the first
            // completes) are not covered by an in-flight guard — those go away
            // with 8vsx.3, which is the actual fix.
            if (activeDeleteJobs[post.id]?.isActive == true) return
            analytics.log(PostMenuSelect(action = PostMenuAction.DeleteConfirmed, surface = surface))

            val job =
                requireScope().launch {
                    postDeletionRepository
                        .deletePost(AtUri(post.id))
                        .onSuccess {
                            // Listeners first: a surface hides a sent post's
                            // local copy only while its row is loaded, so marking
                            // first would flash that copy back on screen.
                            try {
                                notifyPostDeleted(post.id)
                            } finally {
                                // Before the effect, and even if cancelled: the
                                // cache is what every surface filters on, so none
                                // may observe a stale snapshot.
                                cache.markDeleted(post.id)
                            }
                            emit(InteractionEffect.PostDeleted(post))
                        }
                        // No optimistic removal to roll back: the post is removed
                        // only once the PDS has accepted the deletion, so a failure
                        // leaves it exactly where it was.
                        .onFailure { emitError(it) }
                }
            activeDeleteJobs[post.id] = job
            // Two-arg remove: a completing older job must not evict a newer one
            // stored under the same URI.
            job.invokeOnCompletion { activeDeleteJobs.remove(post.id, job) }
        }

        /**
         * The record is already gone, so a listener failing is logged rather
         * than reported: an error here would invite a retry that the PDS
         * answers with record-not-found.
         */
        private suspend fun notifyPostDeleted(postUri: String) {
            postDeletionListeners.forEach { listener ->
                runCatchingCancellable { listener.onPostDeleted(postUri) }
                    .onFailure { throwable ->
                        Timber.tag(TAG).w(throwable, "post deletion listener failed: %s", throwable.javaClass.name)
                    }
            }
        }

        override fun recordOverflowAction(action: PostOverflowAction) {
            analytics.log(PostMenuSelect(action = action.toMenuAction(), surface = surface))
        }

        override fun recordFacetTap(target: FacetTarget) {
            val kind =
                when (target) {
                    is FacetTarget.Mention -> PostTextTarget.Mention
                    is FacetTarget.Link -> PostTextTarget.Link
                    is FacetTarget.Tag -> if (target.tag.startsWith("$")) PostTextTarget.Cashtag else PostTextTarget.Hashtag
                }
            analytics.log(PostTextTap(target = kind, surface = surface))
        }

        override fun recordLinkCardTap(target: LinkCardTarget) {
            val action =
                when (target) {
                    LinkCardTarget.Article -> LinkCardAction.OpenArticle
                    LinkCardTarget.Publication -> LinkCardAction.OpenPublication
                    LinkCardTarget.Link -> LinkCardAction.OpenLink
                }
            analytics.log(LinkCardTap(action = action, surface = surface))
        }

        override fun onOverflowAction(
            post: PostUi,
            action: PostOverflowAction,
        ) {
            if (action.needsAccount && requireSignIn(PendingAction.None, SignInTrigger.Other)) return
            when (action) {
                // Confirmation first — deleteRecord cannot be undone, so the
                // menu action alone must never reach the network.
                PostOverflowAction.DeletePost ->
                    emit(InteractionEffect.ConfirmDeletePost(post))

                // The editor loads the post itself and re-checks that it can
                // still be edited, so only the URI travels.
                PostOverflowAction.EditPost ->
                    emit(InteractionEffect.NavigateToComposer(replyToUri = null, quoteUri = null, editPostUri = post.id))

                PostOverflowAction.ReportPost ->
                    emit(InteractionEffect.NavigateToReport(post))

                PostOverflowAction.ReportAuthor ->
                    emit(InteractionEffect.NavigateToReportAccount(post.author.did))

                PostOverflowAction.BlockAuthor ->
                    emit(
                        InteractionEffect.NavigateToBlock(
                            did = post.author.did,
                            handle = post.author.handle,
                        ),
                    )

                PostOverflowAction.MuteAuthor -> {
                    val did = post.author.did
                    requireScope().launch {
                        muteRepository
                            .muteActor(did)
                            .onFailure { emitError(it) }
                    }
                }

                PostOverflowAction.UnmuteAuthor -> {
                    val did = post.author.did
                    requireScope().launch {
                        muteRepository
                            .unmuteActor(did)
                            .onFailure { emitError(it) }
                    }
                }

                PostOverflowAction.CopyPostText ->
                    emit(InteractionEffect.CopyPostText(post.text))

                PostOverflowAction.TranslatePost ->
                    emit(InteractionEffect.OpenTranslation(googleTranslateUrl(post.text)))

                PostOverflowAction.OpenInNewWindow ->
                    emit(InteractionEffect.OpenInNewWindow(post.id))

                PostOverflowAction.MuteThread,
                PostOverflowAction.UnmuteThread,
                -> {
                    val muting = action == PostOverflowAction.MuteThread
                    seedIfUncached(post)
                    requireScope().launch {
                        cache.toggleThreadMute(post.id, post.threadRootUri, target = muting).fold(
                            onSuccess = { nowMuted ->
                                emit(
                                    InteractionEffect.ShowNotice(
                                        if (nowMuted) InteractionNotice.ThreadMuted else InteractionNotice.ThreadUnmuted,
                                    ),
                                )
                            },
                            onFailure = { throwable ->
                                if (throwable is CancellationException) throw throwable
                                emit(
                                    InteractionEffect.ShowNotice(
                                        if (muting) InteractionNotice.MuteThreadFailed else InteractionNotice.UnmuteThreadFailed,
                                    ),
                                )
                            },
                        )
                    }
                }

                PostOverflowAction.PinPost,
                PostOverflowAction.UnpinPost,
                -> {
                    val pinning = action == PostOverflowAction.PinPost
                    seedIfUncached(post)
                    requireScope().launch {
                        cache.togglePin(post.id, post.cid, target = pinning).fold(
                            onSuccess = { nowPinned ->
                                // null: ignored because a pin write was already in flight.
                                if (nowPinned != null) {
                                    emit(
                                        InteractionEffect.ShowNotice(
                                            if (nowPinned) InteractionNotice.PostPinned else InteractionNotice.PostUnpinned,
                                        ),
                                    )
                                }
                            },
                            onFailure = { throwable ->
                                if (throwable is CancellationException) throw throwable
                                emit(
                                    InteractionEffect.ShowNotice(
                                        if (pinning) InteractionNotice.PinFailed else InteractionNotice.UnpinFailed,
                                    ),
                                )
                            },
                        )
                    }
                }

                // Block removal is not implemented yet. Surface a coming-soon snackbar.
                PostOverflowAction.UnblockAuthor ->
                    emit(InteractionEffect.ShowComingSoon(action))
            }
        }

        // ──────────────────────────────────────────────────────────────────────
        // Helpers
        // ──────────────────────────────────────────────────────────────────────

        /**
         * When the reader is a guest, asks the surface to start sign-in for
         * [action] and returns true: the caller then does nothing else, so the
         * cache and the network are untouched. `Loading` counts as signed in, as
         * the push guard does.
         */
        private fun requireSignIn(
            action: PendingAction,
            trigger: SignInTrigger,
        ): Boolean {
            if (sessionStateProvider.state.value != SessionState.SignedOut) return false
            emit(InteractionEffect.RequireSignIn(action = action, trigger = trigger))
            return true
        }

        /**
         * A post can be interactive before any surface seeded it (a just-sent
         * outgoing card resolving to its server copy). Seed it from the PostUi in
         * hand so the optimistic flip — and the profile slot that follows the
         * cache — has an entry to work on. A seeded post keeps its own counts.
         */
        private fun seedIfUncached(post: PostUi) {
            if (cache.state.value[post.id] == null) cache.seed(listOf(post))
        }

        /**
         * Returns the bound [CoroutineScope], throwing if [bind] was never called.
         * The VM contract guarantees `bind()` runs in `init`; this guard surfaces
         * mis-wiring early in tests rather than producing a cryptic NPE.
         */
        private fun requireScope(): CoroutineScope =
            checkNotNull(scope) {
                "PostInteractionHandler.bind() must be called before dispatching interactions"
            }

        /**
         * Send [effect] onto the unlimited-capacity channel. Never suspends.
         */
        private fun emit(effect: InteractionEffect) {
            _interactionEffects.trySend(effect)
        }

        /**
         * Map a raw [Throwable] to an [InteractionError] variant and emit a
         * [InteractionEffect.ShowError]. Mirrors `FeedViewModel.toFeedError()`.
         *
         * [CancellationException] is rethrown without mapping so cooperative
         * cancellation is preserved and the VM-cleared / screen-disposed path
         * does not surface a spurious error snackbar.
         */
        private fun emitError(throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            val error =
                when (throwable) {
                    is NoSessionException -> InteractionError.Unauthenticated
                    is IOException -> InteractionError.Network
                    else -> InteractionError.Unknown
                }
            emit(InteractionEffect.ShowError(error))
        }

        private companion object {
            const val TAG = "PostInteractionHandler"
        }
    }

/**
 * Whether the action writes to, or reports from, the reader's account. Copying
 * and translating work for a guest; everything else asks them to sign in.
 */
internal val PostOverflowAction.needsAccount: Boolean
    get() =
        when (this) {
            PostOverflowAction.CopyPostText,
            PostOverflowAction.TranslatePost,
            PostOverflowAction.OpenInNewWindow,
            -> false
            PostOverflowAction.ReportPost,
            PostOverflowAction.ReportAuthor,
            PostOverflowAction.MuteAuthor,
            PostOverflowAction.UnmuteAuthor,
            PostOverflowAction.BlockAuthor,
            PostOverflowAction.UnblockAuthor,
            PostOverflowAction.MuteThread,
            PostOverflowAction.UnmuteThread,
            PostOverflowAction.DeletePost,
            PostOverflowAction.EditPost,
            PostOverflowAction.PinPost,
            PostOverflowAction.UnpinPost,
            -> true
        }

internal fun PostOverflowAction.toMenuAction(): PostMenuAction =
    when (this) {
        PostOverflowAction.ReportPost -> PostMenuAction.ReportPost
        PostOverflowAction.ReportAuthor -> PostMenuAction.ReportAuthor
        PostOverflowAction.MuteAuthor -> PostMenuAction.MuteAuthor
        PostOverflowAction.UnmuteAuthor -> PostMenuAction.UnmuteAuthor
        PostOverflowAction.BlockAuthor -> PostMenuAction.BlockAuthor
        PostOverflowAction.UnblockAuthor -> PostMenuAction.UnblockAuthor
        PostOverflowAction.MuteThread -> PostMenuAction.MuteThread
        PostOverflowAction.UnmuteThread -> PostMenuAction.UnmuteThread
        PostOverflowAction.CopyPostText -> PostMenuAction.CopyText
        PostOverflowAction.TranslatePost -> PostMenuAction.Translate
        PostOverflowAction.DeletePost -> PostMenuAction.Delete
        PostOverflowAction.PinPost -> PostMenuAction.PinPost
        PostOverflowAction.UnpinPost -> PostMenuAction.UnpinPost
        PostOverflowAction.EditPost -> PostMenuAction.EditPost
        PostOverflowAction.OpenInNewWindow -> PostMenuAction.OpenInNewWindow
    }
