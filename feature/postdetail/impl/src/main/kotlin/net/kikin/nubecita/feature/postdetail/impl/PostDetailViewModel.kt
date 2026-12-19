package net.kikin.nubecita.feature.postdetail.impl

import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.actors.MuteRepository
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.signIns
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.toUi
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.mergeInteractionState
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.core.posttranslation.PostTranslations
import net.kikin.nubecita.data.models.OutgoingPostUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ThreadItem
import net.kikin.nubecita.designsystem.component.FocusFollowState
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.search.api.Hashtag
import net.kikin.nubecita.feature.settings.api.ContentFilters
import java.io.IOException

/**
 * Presenter for the post-detail screen.
 *
 * Uses Hilt's assisted-injection bridge so the [PostDetailRoute] (the
 * Nav 3 NavKey carrying the focus URI) flows from the entry-provider
 * call site into the VM constructor without a SavedStateHandle decode
 * step. The canonical Nav 3 pattern documented in the official Hilt
 * recipe — `hiltViewModel<VM, Factory>(creationCallback = { it.create(key) })`
 * — preserves a per-NavEntry VM instance via the
 * `rememberViewModelStoreNavEntryDecorator` already wired in `MainShell`.
 *
 * Implements [PostInteractionHandler] via Kotlin `by` delegation onto
 * the injected [handler] (a [net.kikin.nubecita.core.postinteractions.internal.DefaultPostInteractionHandler]
 * bound by Hilt). Like / repost / share calls from the screen Composable
 * reach the handler directly; [onOverflowAction] is overridden locally
 * to intercept MuteAuthor / UnmuteAuthor (optimistic flag-flip + rollback
 * on the thread items) before delegating all other actions to [handler].
 */
@HiltViewModel(assistedFactory = PostDetailViewModel.Factory::class)
internal class PostDetailViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: PostDetailRoute,
        private val postThreadRepository: PostThreadRepository,
        private val postInteractionsCache: PostInteractionsCache,
        private val muteRepository: MuteRepository,
        private val handler: PostInteractionHandler,
        private val outgoingPostStore: OutgoingPostStore,
        private val followRepository: FollowRepository,
        private val moderationPreferences: ModerationPreferencesRepository,
        private val sessionStateProvider: SessionStateProvider,
        /**
         * The app-wide translation store, for the screen's Compose layer.
         *
         * Exposed rather than consumed, as the feed does: translation state
         * is snapshot-backed and read per card, so it belongs to the
         * composition, not to `UiState`. The ViewModel never reads or writes
         * it.
         */
        val translations: PostTranslations,
    ) : MviViewModel<PostDetailState, PostDetailEvent, PostDetailEffect>(PostDetailState()),
        PostInteractionHandler by handler {
        @AssistedFactory
        interface Factory {
            fun create(route: PostDetailRoute): PostDetailViewModel
        }

        init {
            handler.bind(PostSurface.PostDetail, viewModelScope)

            // Replies the user just sent into this thread, under their parent
            // (the focus or a reply below it) until a load includes them.
            combine(
                outgoingPostStore.posts,
                uiState.map { it.items }.distinctUntilChanged(),
            ) { outgoing, items -> outgoing.visibleIn(items) }
                .distinctUntilChanged()
                .onEach { visible -> setState { copy(outgoingReplies = visible) } }
                .launchIn(viewModelScope)

            // The thread's media covers are baked from the moderation prefs at
            // load time. When the viewer changes them (typically via the cover's
            // "Content filter settings" link, then back here), re-fetch so the
            // covers reflect the new choice. drop(1) skips the current value —
            // the initial load already used it. A StateFlow already conflates
            // equal values, so no distinctUntilChanged is needed.
            moderationPreferences.prefs
                .drop(1)
                .onEach { refresh() }
                .launchIn(viewModelScope)

            // A guest who signs in with the thread open re-reads it as the
            // account, so their likes and follows show. A refresh keeps the
            // thread on screen until the new one arrives.
            sessionStateProvider
                .signIns()
                .onEach { refresh() }
                .launchIn(viewModelScope)

            // Mirror handler tap-markers into PostDetailState so PostDetailScreenContent
            // can animate the ±1 count transition before the network resolves.
            viewModelScope.launch {
                handler.tapMarkers.collect { markers ->
                    setState {
                        copy(
                            lastLikeTapPostUri = markers.lastLikeTapPostUri,
                            lastRepostTapPostUri = markers.lastRepostTapPostUri,
                        )
                    }
                }
            }

            // Atomic merge: reads + applies the interaction snapshot INSIDE setState
            // so a concurrent load or refresh cannot clobber the cache update between
            // the read and the write. Mirrors ProfileViewModel's identical pattern.
            // The handler owns the cache WRITES (toggleLike/toggleRepost + tapMarkers);
            // this VM-side collector owns the READ-merge so liked-state and counts
            // propagate to the thread items after the network resolves.
            viewModelScope.launch {
                postInteractionsCache.state.collect { snapshot ->
                    // A deleted FOCUS leaves this screen with nothing to show,
                    // so pop instead of rendering a thread around a hole. Any
                    // other deleted item is simply filtered out below — the
                    // reader stays where they are.
                    if (uiState.value.items.focusIsDeleted(snapshot)) {
                        sendEffect(PostDetailEffect.CloseAfterDelete)
                        return@collect
                    }
                    setState { copy(items = items.applyInteractions(snapshot)) }
                }
            }
        }

        override fun handleEvent(event: PostDetailEvent) {
            when (event) {
                PostDetailEvent.Load -> load()
                is PostDetailEvent.RetryOutgoing -> outgoingPostStore.retry(event.localId)
                is PostDetailEvent.DiscardOutgoing -> outgoingPostStore.discard(event.localId)
                PostDetailEvent.Refresh -> refresh()
                PostDetailEvent.FocusFollowTapped -> onFocusFollowTapped()
                PostDetailEvent.Retry -> load()
                is PostDetailEvent.OnPostTapped -> sendEffect(PostDetailEffect.NavigateToPost(event.postUri))
                // Both rows continue a thread the server returned in part, the
                // same way: the post they name opens as its own thread.
                is PostDetailEvent.OnMoreRepliesTapped -> sendEffect(PostDetailEffect.NavigateToPost(event.postUri))
                is PostDetailEvent.OnMoreParentsTapped -> sendEffect(PostDetailEffect.NavigateToPost(event.postUri))
                PostDetailEvent.OnOtherRepliesTapped -> loadOtherReplies()
                is PostDetailEvent.OnQuotedPostTapped ->
                    sendEffect(PostDetailEffect.NavigateToPost(event.quotedPostUri))
                is PostDetailEvent.OnAuthorTapped -> sendEffect(PostDetailEffect.NavigateToAuthor(event.authorDid))
                is PostDetailEvent.TagTapped -> sendEffect(PostDetailEffect.NavigateTo(Hashtag(event.tag, event.author)))
                PostDetailEvent.OnContentFiltersTapped -> sendEffect(PostDetailEffect.NavigateTo(ContentFilters))
                PostDetailEvent.OnReplyClicked -> {
                    // The composer's parent context is the focus post. Gate on the
                    // same `showReplyFab` predicate the FAB uses: drop silently
                    // while no Focus is resolved (still loading) AND on reply-gated
                    // threads (the FAB is hidden, but defend the path in case a
                    // stale tap lands). Use the resolved focus post's *canonical*
                    // (DID-based) URI rather than `route.postUri` — the latter can
                    // be handle-based when post-detail was opened from a deep link
                    // (`PostDeepLinkKey.toPostDetailRoute` builds
                    // `at://<handle>/app.bsky.feed.post/<rkey>`), and a handle-based
                    // parent URI would break reply-ref resolution in the composer.
                    // `focusPost` is non-null whenever `showReplyFab` is true.
                    val focus = uiState.value.focusPost
                    if (uiState.value.showReplyFab && focus != null) {
                        sendEffect(PostDetailEffect.NavigateToComposer(parentPostUri = focus.id))
                    }
                }
                is PostDetailEvent.OnPostImageClicked ->
                    // The screen supplies the tapped post's canonical (DID-based)
                    // id — `item.post.id` from the loaded thread — for ancestor,
                    // focus, AND reply posts alike. This is why we forward it
                    // verbatim instead of reaching for route.postUri: on a deep
                    // link the route URI is handle-based (PostDeepLinkKey builds
                    // at://<handle>/...) and the media viewer's getPost(handle)
                    // 404s, whereas the loaded post's id always resolves.
                    sendEffect(
                        PostDetailEffect.NavigateToMediaViewer(
                            postUri = event.postUri,
                            imageIndex = event.imageIndex,
                        ),
                    )
                is PostDetailEvent.OnQuotedImageClicked ->
                    // Quoted-post image tap → media viewer for the quoted post.
                    sendEffect(
                        PostDetailEffect.NavigateToMediaViewer(
                            postUri = event.quotedPostUri,
                            imageIndex = event.imageIndex,
                        ),
                    )
                is PostDetailEvent.OnVideoTapped ->
                    sendEffect(PostDetailEffect.NavigateToVideoPlayer(event.postUri))
                is PostDetailEvent.OnOverflowAction -> onOverflowAction(event.post, event.action)
            }
        }

        /**
         * Post-detail–specific override: [PostOverflowAction.MuteAuthor] /
         * [PostOverflowAction.UnmuteAuthor] carry optimistic flag-flip mutations
         * across all thread items authored by the same DID, with rollback on failure.
         * Unlike the feed / profile surfaces, posts in the thread are NOT removed —
         * the thread view keeps the muted author's posts visible but marked muted.
         * All other overflow actions are forwarded to [handler] which emits the
         * appropriate [net.kikin.nubecita.core.postinteractions.InteractionEffect]
         * onto the channel consumed by [net.kikin.nubecita.core.postinteractions.ui.rememberPostInteractions].
         */
        override fun onOverflowAction(
            post: PostUi,
            action: PostOverflowAction,
        ) {
            // A guest's mute goes to the handler, which asks for sign-in.
            if (sessionStateProvider.viewerIsGuest) return handler.onOverflowAction(post, action)
            when (action) {
                PostOverflowAction.MuteAuthor -> {
                    val authorDid = post.author.did
                    setState { copy(items = items.updateMutedByAuthor(authorDid, muted = true)) }
                    viewModelScope.launch {
                        muteRepository
                            .muteActor(authorDid)
                            .onFailure {
                                setState { copy(items = items.updateMutedByAuthor(authorDid, muted = false)) }
                                sendEffect(PostDetailEffect.ShowError(it.toPostDetailError()))
                            }
                    }
                }
                PostOverflowAction.UnmuteAuthor -> {
                    val authorDid = post.author.did
                    setState { copy(items = items.updateMutedByAuthor(authorDid, muted = false)) }
                    viewModelScope.launch {
                        muteRepository
                            .unmuteActor(authorDid)
                            .onFailure {
                                setState { copy(items = items.updateMutedByAuthor(authorDid, muted = true)) }
                                sendEffect(PostDetailEffect.ShowError(it.toPostDetailError()))
                            }
                    }
                }
                else -> handler.onOverflowAction(post, action)
            }
        }

        private fun load() {
            // Allow initial load (from Idle, the default) and Retry from
            // InitialError. Any other status (InitialLoading, Refreshing)
            // means a fetch is already in flight — second Load is a no-op
            // so the UI can dispatch on every recomposition without N
            // concurrent fetches racing on setState.
            val status = uiState.value.loadStatus
            if (status != PostDetailLoadStatus.Idle && status !is PostDetailLoadStatus.InitialError) return
            setState { copy(loadStatus = PostDetailLoadStatus.InitialLoading) }
            viewModelScope.launch {
                // Cache-first: the last-seen thread (or the focus alone, from
                // the feed's cache) renders immediately; the fetch below always
                // follows and replaces it. Projected through the in-memory
                // interactions cache but NOT seeded into it — a stale snapshot
                // must not pin an old like/repost over the fresh wire state.
                postThreadRepository.cachedPostThread(route.postUri)?.let { cached ->
                    val snapshot = postInteractionsCache.state.value
                    if (!cached.focusIsDeleted(snapshot)) {
                        setState {
                            copy(
                                items = cached.applyInteractions(snapshot),
                                loadStatus = PostDetailLoadStatus.Refreshing,
                                isShowingCache = true,
                            )
                        }
                    }
                }
                postThreadRepository
                    .getOrderedThread(uri = route.postUri)
                    .onSuccess { items ->
                        // An empty list means the lexicon surface degraded the
                        // focus to either an Unknown open-union variant OR a
                        // record that failed to decode. Both surface as
                        // NotFound to the user — there's nothing renderable.
                        if (items.isEmpty()) {
                            setState {
                                copy(
                                    items = persistentListOf(),
                                    isShowingCache = false,
                                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.NotFound),
                                )
                            }
                        } else {
                            postInteractionsCache.seed(
                                items.mapNotNull { item ->
                                    (item as? ThreadItem.Ancestor)?.post
                                        ?: (item as? ThreadItem.Focus)?.post
                                        ?: (item as? ThreadItem.Reply)?.post
                                },
                            )
                            // Merge synchronously rather than waiting for the
                            // collector. Seeding a post already marked deleted
                            // produces an identical cache entry, so the
                            // StateFlow does not emit and the collector never
                            // runs — leaving the raw, unfiltered items on
                            // screen, deleted focus and all.
                            val snapshot = postInteractionsCache.state.value
                            if (items.focusIsDeleted(snapshot)) {
                                sendEffect(PostDetailEffect.CloseAfterDelete)
                                return@onSuccess
                            }
                            setState {
                                copy(
                                    items = items.applyInteractions(snapshot),
                                    loadStatus = PostDetailLoadStatus.Idle,
                                    isShowingCache = false,
                                    focusFollow = focusFollow.from(items),
                                )
                            }
                        }
                    }.onFailure { throwable ->
                        val error = throwable.toPostDetailError()
                        if (uiState.value.isShowingCache && error != PostDetailError.NotFound) {
                            // Transient failure over a cached thread: keep reading
                            // it (still marked as cache) and say the refresh failed.
                            setState { copy(loadStatus = PostDetailLoadStatus.Idle) }
                            sendEffect(PostDetailEffect.ShowError(error))
                        } else {
                            // Includes NotFound over a cached thread: a gone post
                            // must not stay up from cache.
                            setState {
                                copy(
                                    items = persistentListOf(),
                                    isShowingCache = false,
                                    loadStatus = PostDetailLoadStatus.InitialError(error),
                                )
                            }
                        }
                    }
            }
        }

        private fun refresh() {
            // Mutually exclusive with initial-load: dispatching Refresh
            // while another load is in flight is a no-op (drop the event
            // rather than queue, so back-pressure on a flapping
            // pull-to-refresh gesture stays at the user's wrist).
            if (uiState.value.loadStatus != PostDetailLoadStatus.Idle) return
            setState { copy(loadStatus = PostDetailLoadStatus.Refreshing) }
            viewModelScope.launch {
                postThreadRepository
                    .getOrderedThread(uri = route.postUri)
                    .onSuccess { items ->
                        // A refresh that returns an empty list means the
                        // post became unavailable since the previous fetch.
                        // Preserve the prior items and stay on Idle — the
                        // user can keep reading what they had.
                        if (items.isEmpty()) {
                            if (uiState.value.isShowingCache) {
                                // What's on screen is a cached copy of a post
                                // that's now gone — it must not stay readable.
                                showGone(PostDetailError.NotFound)
                            } else {
                                setState { copy(loadStatus = PostDetailLoadStatus.Idle) }
                            }
                        } else {
                            postInteractionsCache.seed(
                                items.mapNotNull { item ->
                                    (item as? ThreadItem.Ancestor)?.post
                                        ?: (item as? ThreadItem.Focus)?.post
                                        ?: (item as? ThreadItem.Reply)?.post
                                },
                            )
                            // Merge synchronously rather than waiting for the
                            // collector. Seeding a post already marked deleted
                            // produces an identical cache entry, so the
                            // StateFlow does not emit and the collector never
                            // runs — leaving the raw, unfiltered items on
                            // screen, deleted focus and all.
                            val snapshot = postInteractionsCache.state.value
                            if (items.focusIsDeleted(snapshot)) {
                                sendEffect(PostDetailEffect.CloseAfterDelete)
                                return@onSuccess
                            }
                            setState {
                                copy(
                                    items = items.applyInteractions(snapshot),
                                    loadStatus = PostDetailLoadStatus.Idle,
                                    isShowingCache = false,
                                    focusFollow = focusFollow.from(items),
                                )
                            }
                        }
                    }.onFailure { throwable ->
                        val error = throwable.toPostDetailError()
                        if (uiState.value.isShowingCache && error == PostDetailError.NotFound) {
                            showGone(error)
                        } else {
                            // Preserve items on refresh failure; surface as a snackbar.
                            setState { copy(loadStatus = PostDetailLoadStatus.Idle) }
                            sendEffect(PostDetailEffect.ShowError(error))
                        }
                    }
            }
        }

        /**
         * Loads the replies the thread read left out and puts them where the
         * "show more replies" row was.
         *
         * A reply already on screen is not added again — the list is keyed by
         * post, and a duplicate key would crash it — and a "read more" row is
         * kept only together with the reply it belongs to. A refresh brings
         * the row back, collapsed, because it replaces the whole list.
         */
        private fun loadOtherReplies() {
            val current = uiState.value
            if (current.isLoadingOtherReplies || ThreadItem.OtherReplies !in current.items) return
            setState { copy(isLoadingOtherReplies = true) }
            viewModelScope.launch {
                postThreadRepository
                    .getOtherReplies(uri = route.postUri)
                    .onSuccess { loaded ->
                        postInteractionsCache.seed(loaded.mapNotNull { (it as? ThreadItem.Reply)?.post })
                        val snapshot = postInteractionsCache.state.value
                        setState {
                            val shown = items.mapTo(HashSet()) { it.key }
                            val fresh =
                                buildList {
                                    var keptReply = false
                                    for (row in loaded) {
                                        val keep = if (row is ThreadItem.MoreReplies) keptReply && shown.add(row.key) else shown.add(row.key)
                                        if (row !is ThreadItem.MoreReplies) keptReply = keep
                                        if (keep) add(row)
                                    }
                                }
                            val merged =
                                buildList(items.size + fresh.size) {
                                    for (row in items) {
                                        if (row == ThreadItem.OtherReplies) addAll(fresh) else add(row)
                                    }
                                }
                            copy(
                                items = merged.toImmutableList().applyInteractions(snapshot),
                                isLoadingOtherReplies = false,
                            )
                        }
                    }.onFailure { throwable ->
                        setState { copy(isLoadingOtherReplies = false) }
                        sendEffect(PostDetailEffect.ShowError(throwable.toPostDetailError()))
                    }
            }
        }

        /** Clears a thread that is gone (cached or not) and shows the error state. */
        private fun showGone(error: PostDetailError) {
            setState {
                copy(
                    items = persistentListOf(),
                    isShowingCache = false,
                    loadStatus = PostDetailLoadStatus.InitialError(error),
                )
            }
        }

        /**
         * The Follow toggle for a FRESH thread (never a cached one — follow
         * state is not trusted from Room). Hidden on the viewer's own post, a
         * blocked relationship, or an author already followed when the screen
         * loaded; an in-session follow stays up as is.
         */
        private fun FocusFollowUi.from(items: List<ThreadItem>): FocusFollowUi {
            val focus = items.firstNotNullOfOrNull { (it as? ThreadItem.Focus)?.post } ?: return FocusFollowUi()
            val viewer = focus.viewer
            return when {
                viewer.isOwnPost || viewer.isAuthorBlockedByViewer || viewer.isAuthorBlockingViewer -> FocusFollowUi()
                followedInSession -> this
                focus.author.viewerFollowUri != null -> FocusFollowUi(followUri = focus.author.viewerFollowUri)
                else -> FocusFollowUi(state = FocusFollowState.NotFollowing)
            }
        }

        private fun onFocusFollowTapped() {
            val prior = uiState.value.focusFollow
            if (prior.isPending || prior.state == FocusFollowState.Hidden) return
            val authorDid =
                uiState.value.focusPost
                    ?.author
                    ?.did ?: return
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(PostDetailEffect.RequireSignIn(PendingAction.Follow(authorDid), SignInTrigger.Follow))
                return
            }
            when (prior.state) {
                FocusFollowState.NotFollowing -> {
                    setState {
                        copy(focusFollow = prior.copy(state = FocusFollowState.Following, isPending = true, followedInSession = true))
                    }
                    viewModelScope.launch {
                        followRepository
                            .follow(authorDid)
                            .onSuccess { uri -> setState { copy(focusFollow = focusFollow.copy(followUri = uri, isPending = false)) } }
                            .onFailure { throwable -> rollbackFollow(prior, throwable) }
                    }
                }
                FocusFollowState.Following -> {
                    val followUri = prior.followUri ?: return
                    setState { copy(focusFollow = prior.copy(state = FocusFollowState.NotFollowing, isPending = true)) }
                    viewModelScope.launch {
                        followRepository
                            .unfollow(followUri)
                            .onSuccess { setState { copy(focusFollow = focusFollow.copy(followUri = null, isPending = false)) } }
                            .onFailure { throwable -> rollbackFollow(prior, throwable) }
                    }
                }
                FocusFollowState.Hidden -> Unit
            }
        }

        private fun rollbackFollow(
            prior: FocusFollowUi,
            throwable: Throwable,
        ) {
            setState { copy(focusFollow = prior) }
            sendEffect(PostDetailEffect.ShowError(throwable.toPostDetailError()))
        }

        private fun Throwable.toPostDetailError(): PostDetailError =
            when (this) {
                is NoSessionException -> PostDetailError.Unauthenticated
                is IOException -> PostDetailError.Network
                is XrpcError -> {
                    // The lexicon declares `NotFound` as the only typed error
                    // for getPostThread; the runtime's open-union mapper also
                    // routes any 4xx whose body says `error: "NotFound"` to
                    // an XrpcError with `errorName == "NotFound"`. Either
                    // shape collapses to the same UI surface.
                    if (errorName.equals("NotFound", ignoreCase = true) || status == HTTP_NOT_FOUND) {
                        PostDetailError.NotFound
                    } else {
                        PostDetailError.Unknown(cause = errorName)
                    }
                }
                else -> PostDetailError.Unknown(cause = message)
            }

        private companion object {
            const val HTTP_NOT_FOUND = 404
        }
    }

/**
 * Flip [ViewerStateUi.isAuthorMutedByViewer] to [muted] for every
 * [ThreadItem] whose post is authored by [did]. Items without a [PostUi]
 * (Blocked, NotFound, Fold) are passed through unchanged.
 *
 * Returns the same instance for items that are not authored by [did],
 * preserving reference equality so LazyColumn can skip recomposition
 * for unchanged items.
 */
private fun ImmutableList<ThreadItem>.updateMutedByAuthor(
    did: String,
    muted: Boolean,
): ImmutableList<ThreadItem> =
    map { item ->
        when (item) {
            is ThreadItem.Ancestor ->
                if (item.post.author.did == did) {
                    item.copy(post = item.post.copy(viewer = item.post.viewer.copy(isAuthorMutedByViewer = muted)))
                } else {
                    item
                }
            is ThreadItem.Focus ->
                if (item.post.author.did == did) {
                    item.copy(post = item.post.copy(viewer = item.post.viewer.copy(isAuthorMutedByViewer = muted)))
                } else {
                    item
                }
            is ThreadItem.Reply ->
                if (item.post.author.did == did) {
                    item.copy(post = item.post.copy(viewer = item.post.viewer.copy(isAuthorMutedByViewer = muted)))
                } else {
                    item
                }
            // Blocked, NotFound, Fold carry no PostUi — pass through.
            is ThreadItem.Blocked,
            is ThreadItem.NotFound,
            is ThreadItem.SignedInOnly,
            is ThreadItem.MoreParents,
            is ThreadItem.MoreReplies,
            ThreadItem.OtherReplies,
            -> item
        }
    }.toImmutableList()

/**
 * Project a [PostInteractionsCache] snapshot onto every post-carrying item in
 * the thread. Items without a [PostUi] (Blocked, NotFound, Fold) are passed
 * through unchanged. Mirrors [ProfileViewModel]'s per-tab `applyInteractions`
 * pattern — the read+merge is called INSIDE [MviViewModel.setState] so a
 * concurrent load or mute-rollback cannot clobber the cache snapshot between
 * the read and the write.
 */
private fun ImmutableList<ThreadItem>.applyInteractions(
    snapshot: PersistentMap<String, PostInteractionState>,
): ImmutableList<ThreadItem> =
    // One pass. Deleted ancestors and replies leave the thread; the focus is
    // handled by the caller, which pops rather than filtering.
    mapNotNull { item ->
        val postId = item.postIdOrNull()
        if (postId != null && snapshot[postId]?.isDeleted == true) null else item.applyInteraction(snapshot)
    }.toImmutableList()

/** True when the thread's focus post has been deleted. */
private fun ImmutableList<ThreadItem>.focusIsDeleted(snapshot: PersistentMap<String, PostInteractionState>): Boolean = any { it is ThreadItem.Focus && snapshot[it.post.id]?.isDeleted == true }

/** The post a thread item renders, or null for the postless placeholders. */
private fun ThreadItem.postIdOrNull(): String? =
    when (this) {
        is ThreadItem.Ancestor -> post.id
        is ThreadItem.Focus -> post.id
        is ThreadItem.Reply -> post.id
        is ThreadItem.Blocked,
        is ThreadItem.NotFound,
        is ThreadItem.SignedInOnly,
        is ThreadItem.MoreParents,
        is ThreadItem.MoreReplies,
        ThreadItem.OtherReplies,
        -> null
    }

private fun ThreadItem.applyInteraction(
    snapshot: PersistentMap<String, PostInteractionState>,
): ThreadItem =
    when (this) {
        is ThreadItem.Ancestor -> {
            val state = snapshot[post.id] ?: return this
            copy(post = post.mergeInteractionState(state))
        }
        is ThreadItem.Focus -> {
            val state = snapshot[post.id] ?: return this
            copy(post = post.mergeInteractionState(state))
        }
        is ThreadItem.Reply -> {
            val state = snapshot[post.id] ?: return this
            copy(post = post.mergeInteractionState(state))
        }
        // Blocked, NotFound, Fold carry no PostUi — pass through.
        is ThreadItem.Blocked,
        is ThreadItem.NotFound,
        is ThreadItem.SignedInOnly,
        is ThreadItem.MoreParents,
        is ThreadItem.MoreReplies,
        ThreadItem.OtherReplies,
        -> this
    }

/**
 * Outgoing replies whose parent is the focus or a reply below it, minus any
 * the loaded thread already contains. Replies to ancestors belong to sibling
 * branches this view doesn't show.
 *
 * An outgoing reply that shows is itself a parent, so a thread sent as a chain
 * appears whole under its first post at once, without waiting for each server
 * copy. The chain is followed to its end whatever order the store lists it in.
 */
private fun List<OutgoingPost>.visibleIn(items: List<ThreadItem>): ImmutableList<OutgoingPostUi> {
    val parents = HashSet<String>()
    val loaded = HashSet<String>()
    items.forEach { item ->
        when (item) {
            is ThreadItem.Focus -> parents += item.post.id
            is ThreadItem.Reply -> {
                parents += item.post.id
                loaded += item.post.id
            }
            else -> Unit
        }
    }
    val shown = HashSet<String>()
    var grew: Boolean
    do {
        grew = false
        for (entry in this) {
            if (entry.localId !in shown && entry.replyToUri in parents && entry.post.id !in loaded) {
                shown += entry.localId
                grew = parents.add(entry.post.id) || grew
            }
        }
    } while (grew)
    return filter { it.localId in shown }
        .map { it.toUi() }
        .toImmutableList()
}
