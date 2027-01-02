package net.kikin.nubecita.feature.videos.impl

import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.VideoFeedSeek
import net.kikin.nubecita.core.analytics.VideoSeekOutcome
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.mergeInteractionState
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.video.OpenedVideo
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.VIDEO_SKIP_INCREMENT_MS
import net.kikin.nubecita.core.video.WindowPlayback
import net.kikin.nubecita.core.video.playback.DataSaverStatus
import net.kikin.nubecita.core.video.playback.PlaylistPlaybackState
import net.kikin.nubecita.core.video.playback.VerticalVideoPlaylistPlayer
import net.kikin.nubecita.core.video.playback.VideoSource
import net.kikin.nubecita.core.videofeed.VideoFeedSource
import net.kikin.nubecita.core.videofeed.VideoFeedSourceFactory
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.videos.api.VideoFeed
import timber.log.Timber

/**
 * Drives the vertical video feed: loads video posts from [VideoFeedSource]
 * (cursor-paginated), feeds them to the [VerticalVideoPlaylistPlayer] pool
 * (active + next-prewarmed), and paginates as the user nears the end.
 *
 * Decoder handoff (video-playback-engine design D3/D5): releases
 * [SharedVideoPlayer] on entry so its decoder is free for the pool's ≤2, and the
 * screen drives [onStart]/[onStop] on the surface lifecycle. The pool is
 * released in [onCleared].
 */
@HiltViewModel(assistedFactory = VideoFeedViewModel.Factory::class)
class VideoFeedViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: VideoFeed,
        private val sourceFactory: VideoFeedSourceFactory,
        private val postRepository: PostRepository,
        private val pool: VerticalVideoPlaylistPlayer,
        private val sharedVideoPlayer: SharedVideoPlayer,
        private val windowPlayback: WindowPlayback,
        private val dataSaver: DataSaverStatus,
        private val handler: PostInteractionHandler,
        private val postInteractionsCache: PostInteractionsCache,
        private val analytics: AnalyticsClient,
        private val sessionStateProvider: SessionStateProvider,
    ) : MviViewModel<VideoFeedState, VideoFeedEvent, VideoFeedEffect>(
            VideoFeedState(),
        ),
        PostInteractionHandler by handler {
        @AssistedFactory
        interface Factory {
            fun create(route: VideoFeed): VideoFeedViewModel
        }

        /** The ExoPlayer for the active page — the screen renders `PlayerSurface(activePlayer)`. */
        val activePlayer: StateFlow<Player?> = pool.activePlayer
        val playbackState: StateFlow<PlaylistPlaybackState> = pool.playbackState

        private val source: VideoFeedSource = sourceFactory.create(route.authorDid)
        private val loaded = mutableListOf<VideoFeedItem>()
        private var cursor: String? = null
        private var endReached = false
        private var loadingMore = false
        private var loadJob: Job? = null
        private var loadMoreJob: Job? = null

        private val openedVideo =
            object : OpenedVideo {
                // The screen stops the pool with its window, and starts it again.
                override fun pause() = Unit

                override fun resume() {
                    if (uiState.value.isPaused) togglePlayPause()
                }
            }

        init {
            handler.bind(PostSurface.Videos, viewModelScope)
            // READ-merge only: the handler owns writes and tap markers. Without this the
            // optimistic like/repost state never reaches the rail, so a tap appears to
            // work and then reverts — a regression that has happened before on a
            // handler migration, hence its own test.
            viewModelScope.launch {
                // The read and the merge happen atomically INSIDE setState. Mapping over
                // `uiState.value` outside it would let a concurrent page-append land
                // between the read and the write and be silently overwritten.
                postInteractionsCache.state.collect { snapshot ->
                    setState {
                        val current = status
                        if (current is VideoFeedStatus.Content) {
                            val updatedActivePost =
                                activeCommentsPost?.let { post ->
                                    val interaction = snapshot[post.id]
                                    if (interaction != null && !interaction.isDeleted) {
                                        post.mergeInteractionState(interaction)
                                    } else {
                                        post
                                    }
                                }
                            copy(
                                status = current.copy(items = current.items.applyInteractions(snapshot)),
                                activeCommentsPost = updatedActivePost ?: activeCommentsPost,
                            )
                        } else {
                            this
                        }
                    }
                }
            }
            // First, so that another window's fullscreen player keeps its place.
            windowPlayback.take(openedVideo)
            windowPlayback.hasPlayer
                .onEach { hasPlayer -> if (!hasPlayer) onPlayerLost() }
                .launchIn(viewModelScope)
            // Free the feed player's decoder for the pool's budget (rebuilds lazily on return).
            sharedVideoPlayer.release()
            // Under Data Saver, don't prefetch the next clip (the active one still plays).
            pool.setPrewarmEnabled(!dataSaver.isActive())
            loadFirstPage()
            // A guest who signs in on the trending feed gets it without a retry.
            sessionStateProvider.state
                .filterIsInstance<SessionState.SignedIn>()
                .onEach { if (uiState.value.status == VideoFeedStatus.SignInRequired) loadFirstPage() }
                .launchIn(viewModelScope)
        }

        private fun ImmutableList<VideoFeedItem>.applyInteractions(
            interactionMap: PersistentMap<String, PostInteractionState>,
        ): ImmutableList<VideoFeedItem> =
            // One pass: deleted posts drop out (the flag is set only after
            // the PDS accepted the deletion, so there is nothing to undo),
            // everything else merges. Single lookup per item.
            mapNotNull { item ->
                val state = interactionMap[item.post.id] ?: return@mapNotNull item
                if (state.isDeleted) null else item.copy(post = item.post.mergeInteractionState(state))
            }.toImmutableList()

        override fun handleEvent(event: VideoFeedEvent) {
            when (event) {
                is VideoFeedEvent.ActiveIndexChanged -> onActiveIndexChanged(event.index)
                VideoFeedEvent.ToggleMute -> toggleMute()
                VideoFeedEvent.TogglePlayPause -> togglePlayPause()
                is VideoFeedEvent.MediaKey -> onMediaKey(event.action)
                is VideoFeedEvent.DoubleTapLike -> doubleTapLike(event.post)
                VideoFeedEvent.Retry -> loadFirstPage()
                is VideoFeedEvent.AuthorTapped ->
                    sendEffect(VideoFeedEffect.NavigateTo(Profile(handle = event.post.author.did)))

                is VideoFeedEvent.PostTapped ->
                    sendEffect(VideoFeedEffect.NavigateTo(PostDetailRoute(postUri = event.post.id)))

                is VideoFeedEvent.ToggleComments -> {
                    setState {
                        if (isCommentsOpen && activeCommentsPost?.id == event.post.id) {
                            withCommentsClosed()
                        } else {
                            copy(
                                isCommentsOpen = true,
                                activeCommentsPost = event.post,
                                isAutoAdvanceSuspended = true,
                            )
                        }
                    }
                }

                VideoFeedEvent.DismissComments -> setState { withCommentsClosed() }

                VideoFeedEvent.AutoAdvance -> {
                    if (!uiState.value.isAutoAdvanceSuspended && !uiState.value.isCommentsOpen) {
                        val currentStatus = uiState.value.status
                        if (currentStatus is VideoFeedStatus.Content) {
                            val nextIndex = uiState.value.activeIndex + 1
                            if (nextIndex < currentStatus.items.size) {
                                onActiveIndexChanged(nextIndex)
                            }
                        }
                    }
                }
            }
        }

        private fun VideoFeedState.withCommentsClosed(): VideoFeedState =
            copy(
                isCommentsOpen = false,
                activeCommentsPost = null,
                isAutoAdvanceSuspended = false,
            )

        private fun loadFirstPage() {
            // Cancel any in-flight loads so a retry can't race a pending page append onto the cleared list.
            loadJob?.cancel()
            loadMoreJob?.cancel()
            loadingMore = false
            if (route.authorDid == null && sessionStateProvider.state.value is SessionState.SignedOut) {
                // The trending feed needs a viewer (401 for a guest): ask for nothing.
                setState { copy(status = VideoFeedStatus.SignInRequired) }
                return
            }
            setState { copy(status = VideoFeedStatus.Loading) }
            loadJob =
                viewModelScope.launch {
                    loaded.clear()
                    cursor = null
                    endReached = false
                    var pages = 0
                    // seenIds dedups across ALL accumulated pages (the appview can return a
                    // post twice, which would duplicate pager keys — it keys on post.id) and
                    // gives an O(1) "have we hit the target yet" check, so the accumulation
                    // stays O(total items) rather than rebuilding the list each page.
                    val seenIds = mutableSetOf<String>()
                    var targetFound = false
                    // Seek: page from the top until the tapped post appears, so it opens at its
                    // ABSOLUTE index (not 0). Both the Media grid and this feed are the same
                    // reverse-chron author posts under different filters, so the target is
                    // guaranteed present for a real tap; the loop terminates on it. With no
                    // startPostUri the do-body runs once and the while short-circuits (today's
                    // trending behaviour: one page, open at 0). MAX_SEEK_PAGES bounds pathological
                    // depth / bug cases → fall back to top.
                    do {
                        val result = source.loadPage(cursor)
                        val page =
                            result.getOrElse {
                                Timber.w(it, "video feed page load failed")
                                setState { copy(status = VideoFeedStatus.Error) }
                                return@launch
                            }
                        page.items.mapNotNull { it.toVideoFeedItemOrNull() }.forEach { item ->
                            // add() is false for a post already seen on an earlier page → skip it,
                            // keeping the first occurrence (insertion order preserved).
                            if (seenIds.add(item.post.id)) {
                                loaded += item
                                if (item.post.id == route.startPostUri) targetFound = true
                            }
                        }
                        cursor = page.cursor
                        endReached = page.cursor == null
                        pages++
                    } while (
                        route.startPostUri != null &&
                        !targetFound &&
                        cursor != null &&
                        pages < MAX_SEEK_PAGES
                    )

                    // Before the empty check: a feed page that came back with nothing
                    // playable is exactly when recovering the tapped post matters most —
                    // erroring out first would refuse to play a video the user just tapped
                    // and the carousel was just showing.
                    resolveStartPost(pages)
                    // applyInteractions DROPS deleted posts, so `merged` can be shorter than
                    // `loaded`. The pager and the pool must be addressed against the SAME
                    // list or index N denotes two different clips — resolve the index in
                    // `merged` and bind the pool to `merged` too. Guarding on `merged`
                    // (not `loaded`) also means "nothing to render" is one condition: an
                    // empty page and an all-deleted page both land on Error rather than a
                    // zero-page pager.
                    val merged = loaded.toImmutableList().applyInteractions(postInteractionsCache.state.value)
                    if (merged.isEmpty()) {
                        setState { copy(status = VideoFeedStatus.Error) }
                    } else {
                        val initialIndex =
                            route.startPostUri
                                ?.let { uri -> merged.indexOfFirst { it.post.id == uri }.coerceAtLeast(0) }
                                ?: 0
                        setState { copy(status = VideoFeedStatus.Content(merged), activeIndex = initialIndex) }
                        pool.bind(merged.map { it.source }, startIndex = initialIndex)
                        if (!windowPlayback.hasPlayerNow) onPlayerLost()
                        // Seeded from `loaded`: seed() treats deletion as outranking wire data,
                        // so re-seeding a deleted post cannot resurrect it.
                        postInteractionsCache.seed(loaded.map { it.post })
                    }
                }
        }

        /**
         * Make sure the post the user tapped ([VideoFeed.startPostUri]) is present in
         * [loaded]. Does NOT return an index — the caller resolves that against the
         * post-interaction-merged list, which may be shorter than [loaded].
         *
         * Those pages are a **second, independent fetch** of a live feed, so they
         * need not contain the tapped post at all — device-confirmed in
         * nubecita-zdv8.16, where the carousel's page and the feed's page came back
         * with disjoint heads and the user was dropped on a video they never tapped.
         * Legitimate misses exist too (aged out, past [MAX_SEEK_PAGES], or a Media
         * cell absent from `posts_with_video`).
         *
         * So a miss is RECOVERED rather than absorbed: hydrate the post directly by
         * URI and pin it to the top, which makes "the tapped video plays" hold
         * regardless of what the refetch returned. Only a post that cannot be
         * hydrated at all (deleted, blocked, or no longer carrying a video embed)
         * falls back to the top — and that outcome is logged and counted instead of
         * being silent, which is why this bug reached a user as a mystery.
         *
         * No-op when the route carried no URI (opening at the top is the intent).
         */
        private suspend fun resolveStartPost(pagesWalked: Int) {
            val startPostUri = route.startPostUri ?: return

            if (loaded.any { it.post.id == startPostUri }) {
                analytics.log(VideoFeedSeek(VideoSeekOutcome.Resolved, pagesWalked.toLong()))
                return
            }

            // Not in any page we loaded. `loaded` provably lacks it, so prepending
            // cannot duplicate a pager key.
            val recovered = postRepository.getPost(startPostUri).getOrNull()?.toVideoFeedItemOrNull()
            if (recovered != null) {
                loaded.add(0, recovered)
                // Abnormal but handled: the feed's own pages disagreed with the surface the
                // user tapped from. Worth seeing in a bug report, hence info and not debug.
                Timber.i(
                    "video feed seek RECOVERED: tapped post absent from %d loaded page(s), hydrated by URI",
                    pagesWalked,
                )
                analytics.log(VideoFeedSeek(VideoSeekOutcome.Recovered, pagesWalked.toLong()))
                return
            }

            Timber.w(
                "video feed seek MISS: tapped post absent from %d loaded page(s) and not hydratable; opening at top",
                pagesWalked,
            )
            analytics.log(VideoFeedSeek(VideoSeekOutcome.FellBackToTop, pagesWalked.toLong()))
        }

        private fun onActiveIndexChanged(index: Int) {
            if (index == uiState.value.activeIndex) return
            // The pool's settle() resumes playback on promotion, so clear the flag with
            // it or the glyph would linger over a playing clip.
            windowPlayback.take(openedVideo)
            setState {
                copy(
                    activeIndex = index,
                    isPaused = false,
                    // Beside the video the pager still swipes while the comments are
                    // open, and they are the comments of the video on screen.
                    activeCommentsPost =
                        if (isCommentsOpen) {
                            (status as? VideoFeedStatus.Content)?.items?.getOrNull(index)?.post ?: activeCommentsPost
                        } else {
                            activeCommentsPost
                        },
                )
            }
            viewModelScope.launch { pool.onActiveIndexChanged(index) }
            maybeLoadMore(index)
        }

        private fun maybeLoadMore(index: Int) {
            if (loadingMore || endReached) return
            // `index` addresses the list the PAGER renders, which drops deleted posts, so
            // the threshold has to use that list's size too. Measured against `loaded.size`
            // the trigger sits past the real tail — with enough deletions the user reaches
            // the end and pagination silently never fires.
            val renderedCount = (uiState.value.status as? VideoFeedStatus.Content)?.items?.size ?: return
            if (index < renderedCount - PREFETCH_THRESHOLD) return
            loadingMore = true
            loadMoreJob =
                viewModelScope.launch {
                    try {
                        source
                            .loadPage(cursor)
                            .onSuccess { page ->
                                cursor = page.cursor
                                endReached = page.cursor == null
                                // Dedupe within the page AND against what is already loaded:
                                // overlapping pages are normal from the appview, and a repeat
                                // would duplicate a pager key.
                                val seenIds = loaded.mapTo(mutableSetOf()) { it.post.id }
                                val fresh =
                                    page.items
                                        .mapNotNull { it.toVideoFeedItemOrNull() }
                                        .distinctBy { it.post.id }
                                        .filter { it.post.id !in seenIds }
                                if (fresh.isNotEmpty()) {
                                    loaded += fresh
                                    val merged = loaded.toImmutableList().applyInteractions(postInteractionsCache.state.value)
                                    setState { copy(status = VideoFeedStatus.Content(merged)) }
                                    // Re-bind with the appended items so the pool can prewarm past the old tail.
                                    // settle() reuses the active/prewarm slots by index, so this doesn't restart playback.
                                    // `merged`, not `loaded`, for the same reason as the first page: activeIndex
                                    // addresses the list the pager renders, so binding the unfiltered list here
                                    // would silently re-point the pool on the first append.
                                    pool.bind(merged.map { it.source }, startIndex = uiState.value.activeIndex)
                                    postInteractionsCache.seed(fresh.map { it.post })
                                }
                            }.onFailure { Timber.w(it, "video feed page failed") }
                    } finally {
                        // Reset even on cancellation, so a cancelled load can't leave the flag stuck true.
                        loadingMore = false
                    }
                }
        }

        /**
         * Affirmative only — never a toggle (see [VideoFeedEvent.DoubleTapLike]).
         *
         * The like state is read from CURRENT state by id rather than trusted from
         * the post the UI passed in. A stale capture at the UI layer would report an
         * already-liked post as unliked, and `onLike` toggles, so the second double
         * tap would silently UNLIKE. That happened for real: `pointerInput(Unit)`
         * never restarts, so it pinned the first lambda and its post forever.
         */
        private fun doubleTapLike(post: PostUi) {
            val current =
                (uiState.value.status as? VideoFeedStatus.Content)
                    ?.items
                    ?.firstOrNull { it.post.id == post.id }
                    ?.post ?: post
            if (!current.viewer.isLikedByViewer) onLike(current)
        }

        private fun onMediaKey(action: MediaKeyAction) {
            // No clip to drive while the feed loads or after it failed.
            if (uiState.value.status !is VideoFeedStatus.Content) return
            val isPaused = uiState.value.isPaused
            when (action) {
                MediaKeyAction.TogglePlayPause -> togglePlayPause()
                MediaKeyAction.Play -> if (isPaused) togglePlayPause()
                MediaKeyAction.Pause -> if (!isPaused) togglePlayPause()
                MediaKeyAction.SeekBack -> pool.seekBy(-VIDEO_SKIP_INCREMENT_MS)
                MediaKeyAction.SeekForward -> pool.seekBy(VIDEO_SKIP_INCREMENT_MS)
                MediaKeyAction.ToggleMute -> toggleMute()
            }
        }

        private fun togglePlayPause() {
            val paused = !uiState.value.isPaused
            setState { copy(isPaused = paused) }
            pool.setPaused(paused)
            if (!paused && !windowPlayback.hasPlayerNow) {
                windowPlayback.take(openedVideo)
                viewModelScope.launch { pool.onStart() }
            }
        }

        /** Another window plays a video: pause, and leave it the decoders. Play or a swipe goes on. */
        private fun onPlayerLost() {
            setState { copy(isPaused = true) }
            pool.setPaused(true)
            viewModelScope.launch { pool.onStop() }
        }

        private fun toggleMute() {
            val muted = !uiState.value.isMuted
            setState { copy(isMuted = muted) }
            pool.setMuted(muted)
        }

        /** Surface returned to the foreground — re-prepare playback. */
        fun onStart() {
            if (windowPlayback.hasPlayerNow) viewModelScope.launch { pool.onStart() }
        }

        /** Surface backgrounded — release the pool's decoders. */
        fun onStop() {
            viewModelScope.launch { pool.onStop() }
        }

        override fun onCleared() {
            windowPlayback.release(openedVideo)
            pool.release()
            super.onCleared()
        }

        private fun PostUi.toVideoFeedItemOrNull(): VideoFeedItem? =
            (embed as? EmbedUi.Video)?.let { video ->
                VideoFeedItem(post = this, source = VideoSource(video.playlistUrl, video.posterUrl))
            }

        private companion object {
            /** Load the next page once the active index is within this many items of the tail. */
            const val PREFETCH_THRESHOLD = 3

            /** Safety bound for the open-at-tapped seek; a real tap resolves well within this. */
            const val MAX_SEEK_PAGES = 6
        }
    }
