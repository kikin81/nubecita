package net.kikin.nubecita.feature.videoplayer.impl

import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.PipAttempt
import net.kikin.nubecita.core.analytics.PipOutcome
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.Share
import net.kikin.nubecita.core.analytics.ShareMethod
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.mergeInteractionState
import net.kikin.nubecita.core.postinteractions.sharing.toShareIntent
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.preferences.CurvedScreenPreference
import net.kikin.nubecita.core.video.OpenedVideo
import net.kikin.nubecita.core.video.PlaybackMode
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.VIDEO_SKIP_INCREMENT_MS
import net.kikin.nubecita.core.video.WindowPlayback
import net.kikin.nubecita.core.videofeed.VideoFeedSourceFactory
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.video
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute
import timber.log.Timber

/**
 * Presenter for the fullscreen video player.
 *
 * Uses Hilt's assisted-injection bridge so the [VideoPlayerRoute] (the
 * Nav 3 NavKey carrying the post AT URI) flows from the entry-provider
 * call site into the VM constructor without a SavedStateHandle decode
 * step. The canonical Nav 3 pattern documented in the official Hilt
 * recipe — `hiltViewModel<VM, Factory>(creationCallback = { it.create(route) })`
 * — preserves a per-NavEntry VM instance via the
 * `rememberViewModelStoreNavEntryDecorator` already wired in `MainShell`.
 * (NavKey types aren't reachable through SavedStateHandle by default; see
 * `ChatScreenInstrumentationTest.kt` for the failure mode the assisted-
 * inject route prevents.)
 *
 * On init: resolves the post via [PostRepository.getPost] (network
 * round-trip) — the project's single `getPosts` read surface, which
 * returns a fully-mapped `PostUi` carrying both the video embed and the
 * post's social metadata (author / stats / viewer). The VM extracts the
 * `EmbedUi.Video` for playback and projects the social fields into
 * [VideoPlayerState]; it checks if the holder is already bound to the
 * resolved URL (instance-transfer payoff if true), and either skips the
 * rebind or calls [SharedVideoPlayer.bind] before flipping the mode to
 * [PlaybackMode.Fullscreen]. A resolved post with no video embed is a
 * resolution error (the caller routed a non-video URI here).
 *
 * Observes [SharedVideoPlayer]'s state flows (isPlaying, positionMs,
 * durationMs, playbackError) and projects them into the flat
 * [VideoPlayerState] via a single `combine` operator. Chrome auto-hide
 * is a screen-local timer; the initial timer arms on first entry to
 * [VideoPlayerLoadStatus.Ready] (not in init), so a slow resolver doesn't
 * hide the controls before the user ever sees them.
 *
 * Restores `PlaybackMode.FeedPreview` on `viewModelScope.cancellation`
 * via the registered `addCloseable { … }` — this is the symmetric
 * dispose of the init-time `setMode(Fullscreen)`.
 *
 * [sharedVideoPlayer] is `val` (not `private val`) so the Screen
 * composable can read `sharedVideoPlayer.player` to render
 * `PlayerSurface(player = …)`.
 */
@HiltViewModel(assistedFactory = VideoPlayerViewModel.Factory::class)
internal class VideoPlayerViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: VideoPlayerRoute,
        val sharedVideoPlayer: SharedVideoPlayer,
        private val windowPlayback: WindowPlayback,
        private val postRepository: PostRepository,
        private val analytics: AnalyticsClient,
        private val postInteractionsCache: PostInteractionsCache,
        private val sessionStateProvider: SessionStateProvider,
        private val videoFeedSources: VideoFeedSourceFactory,
        private val curvedScreenPreference: CurvedScreenPreference,
    ) : MviViewModel<VideoPlayerState, VideoPlayerEvent, VideoPlayerEffect>(
            VideoPlayerState(postUri = route.postUri, hasQueue = route.queue != null),
        ) {
        @AssistedFactory
        interface Factory {
            fun create(route: VideoPlayerRoute): VideoPlayerViewModel
        }

        private val postUri: String get() = uiState.value.postUri
        private var resolvedPost: PostUi? = null

        private var autoHideJob: Job? = null
        private var autoHideArmed: Boolean = false

        // A control holds keyboard focus: the controls stay up (see
        // VideoPlayerEvent.ChromeKeyboardFocusChanged).
        private var chromeHeldByKeyboard: Boolean = false

        // See VideoPlayerEvent.CinemaShown.
        private var isCinemaShown: Boolean = false

        // Every video the cinema layout has to offer, the one being watched too, so
        // that picking another puts this one back on the list. Null until asked for.
        private var cinemaVideos: List<PostUi>? = null
        private var moreVideosJob: Job? = null
        private var resolveJob: Job? = null

        // The feed the video was opened from, which then takes the place of the videos above.
        private val queue: VideoQueuePages? = route.queue?.let { VideoQueuePages(videoFeedSources.create(it.authorDid)) }

        // Tracks whether this VM has incremented the holder's refcount so
        // a successful Retry doesn't double-attach, and so that only a VM that
        // attached gives a surface back: the count is shared with other windows.
        private var surfaceAttached: Boolean = false

        // What this screen plays, to play again after another window had the player.
        private var shownVideo: EmbedUi.Video? = null

        private val openedVideo =
            object : OpenedVideo {
                override fun pause() = sharedVideoPlayer.pause()

                override fun resume() = play()
            }

        init {
            // Restore FeedPreview mode when the VM is destroyed (back-nav,
            // process death, screen leaves the back stack), unless the player is
            // another window's by now.
            addCloseable {
                if (windowPlayback.hasPlayerNow) sharedVideoPlayer.setMode(PlaybackMode.FeedPreview)
                windowPlayback.release(openedVideo)
            }

            windowPlayback.hasPlayer
                .onEach { hasPlayer -> if (!hasPlayer && surfaceAttached) onPlayerLost() }
                .launchIn(viewModelScope)

            // Begin resolution + bind + setMode(Fullscreen).
            resolveAndBind()

            // Override the lexicon's aspectRatio hint with the actual
            // decoded video dimensions once ExoPlayer reports them. The
            // lexicon's app.bsky.embed.video#view.aspectRatio field is
            // optional, so a video without it would otherwise be
            // letterboxed at the FeedMapping fallback (16:9) regardless
            // of its real frame shape. Once the decoder produces the
            // first frame, VideoSize is authoritative.
            sharedVideoPlayer.videoAspectRatio
                .whileOurs()
                .onEach { ratio ->
                    if (ratio != null) setState { copy(aspectRatio = ratio) }
                }.launchIn(viewModelScope)

            sharedVideoPlayer.hasRenderedFrame
                .whileOurs()
                .onEach { hasPicture -> setState { copy(hasPicture = hasPicture) } }
                .launchIn(viewModelScope)

            postInteractionsCache.state
                .onEach { interactionMap ->
                    val post = resolvedPost ?: return@onEach
                    val interactionState = interactionMap[post.id] ?: return@onEach
                    val merged = post.mergeInteractionState(interactionState)
                    resolvedPost = merged
                    setState {
                        copy(
                            author = merged.author,
                            stats = merged.stats,
                            viewer = merged.viewer,
                        )
                    }
                }.launchIn(viewModelScope)

            curvedScreenPreference.isCurved
                .onEach { isCurved -> setState { copy(isScreenCurved = isCurved) } }
                .launchIn(viewModelScope)

            // Project holder flows → flat VideoPlayerState.
            combine(
                sharedVideoPlayer.isPlaying,
                sharedVideoPlayer.positionMs,
                sharedVideoPlayer.durationMs,
                sharedVideoPlayer.playbackError,
                sharedVideoPlayer.isEnded,
            ) { isPlaying, positionMs, durationMs, playbackError, isEnded ->
                PlayerSnapshot(isPlaying, positionMs, durationMs, playbackError, isEnded)
            }.whileOurs()
                .onEach { (isPlaying, positionMs, durationMs, playbackError, isEnded) ->
                    // The clip just finished: bring the controls up and keep them
                    // there, so its Replay button is in reach over the cover
                    // (nubecita-96l4.2.7). They fade again once it plays.
                    val justEnded = isEnded && !uiState.value.hasEnded
                    if (justEnded) cancelChromeAutoHide()
                    if (playbackError != null) {
                        val mapped = playbackError.toVideoPlayerError()
                        // Read the code off the exception, not off `mapped`: only
                        // the Unknown bucket carries errorCodeName, but Decode and
                        // Network are the classified codes (ERROR_CODE_DECODING_-
                        // FAILED, ERROR_CODE_IO_BAD_HTTP_STATUS, …) and are just as
                        // diagnostic. `playbackError` is a Throwable, so a
                        // non-Media3 cause legitimately has no code.
                        val errorCodeName =
                            (playbackError as? PlaybackException)
                                ?.let { PlaybackException.getErrorCodeName(it.errorCode) }
                                ?: "-"
                        // WARN so CrashlyticsTree forwards it as a breadcrumb: the
                        // three user-facing strings are deliberately vague, so
                        // without this the only record of WHY playback failed is a
                        // cable and a PID-filtered logcat (nubecita-o91i).
                        Timber.w(
                            "video playback failed: %s (code=%s) uri=%s",
                            mapped.javaClass.simpleName,
                            errorCodeName,
                            postUri,
                        )
                        setState {
                            copy(loadStatus = VideoPlayerLoadStatus.Error(error = mapped))
                        }
                    } else {
                        setState {
                            copy(
                                isPlaying = isPlaying,
                                positionMs = positionMs,
                                durationMs = durationMs,
                                hasEnded = isEnded,
                                chromeVisible = chromeVisible || justEnded,
                                // If we previously transitioned to Error because of a
                                // playback failure that has since cleared (ExoPlayer
                                // internally recovered → STATE_READY clears
                                // `_playbackError`, or a Retry succeeded), bring the
                                // screen back to Ready. Gated on `surfaceAttached` so
                                // a resolver-failure Error (player never bound) can't
                                // be silently recovered by an unrelated holder-flow
                                // tick — those failures require an explicit Retry.
                                loadStatus =
                                    if (loadStatus is VideoPlayerLoadStatus.Error && surfaceAttached) {
                                        VideoPlayerLoadStatus.Ready
                                    } else {
                                        loadStatus
                                    },
                            )
                        }
                    }
                }.launchIn(viewModelScope)
        }

        /**
         * Record a picture-in-picture reach from the fullscreen player. The
         * enter-vs-upsell *decision* stays in the Compose layer (design D5); this
         * only logs the outcome so the PiP → paywall funnel is measurable.
         */
        fun onPipReach(entered: Boolean) {
            analytics.log(PipAttempt(if (entered) PipOutcome.Entered else PipOutcome.Upsell))
        }

        override fun handleEvent(event: VideoPlayerEvent) {
            when (event) {
                VideoPlayerEvent.PlayPauseClicked -> {
                    if (uiState.value.isPlaying) {
                        sharedVideoPlayer.pause()
                    } else {
                        play()
                    }
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.SkipBack -> {
                    val target = (uiState.value.positionMs - VIDEO_SKIP_INCREMENT_MS).coerceAtLeast(0L)
                    seekTo(target)
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.SkipForward -> {
                    // Clamp to duration only once it's known; while durationMs is
                    // still 0 (duration probe lagging) just advance by the
                    // increment so an early tap isn't pinned to 0.
                    val duration = uiState.value.durationMs
                    val advanced = uiState.value.positionMs + VIDEO_SKIP_INCREMENT_MS
                    val target = if (duration > 0L) advanced.coerceAtMost(duration) else advanced
                    seekTo(target)
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.MuteClicked -> {
                    if (windowPlayback.hasPlayerNow) sharedVideoPlayer.toggleMute()
                    setState { copy(isMuted = !isMuted) }
                    scheduleChromeAutoHide()
                }
                is VideoPlayerEvent.SeekTo -> {
                    seekTo(event.positionMs)
                    scheduleChromeAutoHide()
                }
                is VideoPlayerEvent.MediaKey -> onMediaKey(event.action)
                VideoPlayerEvent.KeyboardActivity -> scheduleChromeAutoHide()
                is VideoPlayerEvent.ChromeKeyboardFocusChanged -> {
                    // Only a release of a hold re-arms the fade: the content also
                    // reports "no focus" when it first composes.
                    val wasHeld = chromeHeldByKeyboard
                    chromeHeldByKeyboard = event.hasFocus
                    when {
                        event.hasFocus -> cancelChromeAutoHide()
                        wasHeld && uiState.value.chromeVisible -> scheduleChromeAutoHide()
                    }
                }
                VideoPlayerEvent.ToggleChrome -> {
                    val next = !uiState.value.chromeVisible
                    setState { copy(chromeVisible = next) }
                    if (next) scheduleChromeAutoHide() else cancelChromeAutoHide()
                }
                VideoPlayerEvent.BackClicked -> {
                    sendEffect(VideoPlayerEffect.NavigateBack)
                }
                VideoPlayerEvent.RetryClicked -> {
                    // Clear the sticky playback error first so the
                    // combine(...) projection doesn't bounce the screen
                    // straight back into Error between Retry and the next
                    // STATE_READY arriving. force=true makes the success
                    // branch call prepareCurrent() even if the holder is
                    // already bound to the same URL (the typical retry
                    // case after a transient playback failure).
                    if (windowPlayback.hasPlayerNow) sharedVideoPlayer.clearPlaybackError()
                    resolveAndBind(force = true)
                }
                VideoPlayerEvent.CommentsClicked -> {
                    if (uiState.value.isCommentsOpen) {
                        dismissComments()
                    } else {
                        cancelChromeAutoHide()
                        setState { copy(isCommentsOpen = true) }
                    }
                }
                VideoPlayerEvent.DismissComments -> dismissComments()
                is VideoPlayerEvent.CinemaShown -> onCinemaShown(event.isShown)
                is VideoPlayerEvent.MoreVideoClicked -> watch(event.post)
                VideoPlayerEvent.NextVideoClicked -> queueNeighbours().next.firstOrNull()?.let(::watch)
                VideoPlayerEvent.PreviousVideoClicked -> queueNeighbours().previous.lastOrNull()?.let(::watch)
                VideoPlayerEvent.MoreVideosEndReached -> loadMoreOfQueue()
                VideoPlayerEvent.CurvedScreenClicked -> {
                    val curved = !uiState.value.isScreenCurved
                    viewModelScope.launch { curvedScreenPreference.setCurved(curved) }
                }
                VideoPlayerEvent.LikeClicked -> {
                    val current = resolvedPost ?: return
                    if (sessionStateProvider.viewerIsGuest) {
                        sendEffect(VideoPlayerEffect.RequireSignIn(PendingAction.Like(current.id, current.cid), SignInTrigger.Like))
                        return
                    }
                    viewModelScope.launch {
                        postInteractionsCache.toggleLike(
                            postUri = current.id,
                            postCid = current.cid,
                        )
                    }
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.BookmarkClicked -> {
                    val current = resolvedPost ?: return
                    if (sessionStateProvider.viewerIsGuest) {
                        sendEffect(VideoPlayerEffect.RequireSignIn(PendingAction.Bookmark(current.id, current.cid), SignInTrigger.Bookmark))
                        return
                    }
                    viewModelScope.launch {
                        postInteractionsCache.toggleBookmark(
                            postUri = current.id,
                            postCid = current.cid,
                        )
                    }
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.ShareClicked -> {
                    val current = resolvedPost ?: return
                    analytics.log(Share(method = ShareMethod.ShareSheet, surface = PostSurface.Videos))
                    sendEffect(VideoPlayerEffect.SharePost(current.toShareIntent()))
                    scheduleChromeAutoHide()
                }
                VideoPlayerEvent.RepostClicked -> {
                    val current = resolvedPost ?: return
                    if (sessionStateProvider.viewerIsGuest) {
                        sendEffect(VideoPlayerEffect.RequireSignIn(PendingAction.Repost(current.id, current.cid), SignInTrigger.Repost))
                        return
                    }
                    viewModelScope.launch {
                        postInteractionsCache.toggleRepost(
                            postUri = current.id,
                            postCid = current.cid,
                        )
                    }
                    scheduleChromeAutoHide()
                }
            }
        }

        private fun onMediaKey(action: MediaKeyAction) {
            // The playback controls exist only once the video is ready; while it
            // resolves or after an error there is nothing for a key to drive.
            if (uiState.value.loadStatus != VideoPlayerLoadStatus.Ready) return
            when (action) {
                MediaKeyAction.TogglePlayPause -> handleEvent(VideoPlayerEvent.PlayPauseClicked)
                // Explicit Play / Pause drive the player whatever isPlaying says:
                // isPlaying is false while buffering though play-when-ready is
                // set, so a guard on it would drop a Pause and let playback
                // resume once buffering ends. Both calls are idempotent.
                MediaKeyAction.Play -> {
                    play()
                    scheduleChromeAutoHide()
                }
                MediaKeyAction.Pause -> {
                    if (windowPlayback.hasPlayerNow) sharedVideoPlayer.pause()
                    scheduleChromeAutoHide()
                }
                MediaKeyAction.SeekBack -> handleEvent(VideoPlayerEvent.SkipBack)
                MediaKeyAction.SeekForward -> handleEvent(VideoPlayerEvent.SkipForward)
                MediaKeyAction.ToggleMute -> handleEvent(VideoPlayerEvent.MuteClicked)
            }
        }

        /** What the player reports, for as long as it plays this window's video. */
        private fun <T> Flow<T>.whileOurs(): Flow<T> =
            combine(windowPlayback.hasPlayer) { value, _ -> value }
                // Asked now: the other window's first values can arrive before hasPlayer does.
                .filter { windowPlayback.hasPlayerNow }

        /** Another window plays a video: stay where this one was, with the controls up to play on. */
        private fun onPlayerLost() {
            surfaceAttached = false
            sharedVideoPlayer.detachSurface()
            cancelChromeAutoHide()
            setState { copy(hasPlayer = false, isPlaying = false, hasPicture = false, chromeVisible = true) }
        }

        private fun play() {
            if (windowPlayback.hasPlayerNow) {
                sharedVideoPlayer.play()
                return
            }
            val video = shownVideo ?: return
            val position = with(uiState.value) { if (hasEnded) 0L else positionMs }
            startPlaying(video)
            sharedVideoPlayer.seekTo(position)
        }

        private fun seekTo(positionMs: Long) {
            if (windowPlayback.hasPlayerNow) {
                sharedVideoPlayer.seekTo(positionMs)
            } else {
                setState { copy(positionMs = positionMs, hasEnded = false) }
            }
        }

        private fun resolveAndBind(force: Boolean = false) {
            setState { copy(loadStatus = VideoPlayerLoadStatus.Resolving) }
            resolveJob?.cancel()
            resolveJob =
                viewModelScope.launch {
                    postRepository
                        .getPost(postUri)
                        .onSuccess { post ->
                            val video = post.embed.video
                            if (video == null) {
                                // The post resolved but carries no video anywhere in
                                // its embed. Treat as a resolution error (no Retry
                                // will change the embed type, but the error layout
                                // is the right surface). Mirrors the old resolver's
                                // IllegalStateException → Unknown mapping.
                                //
                                // Logged at WARN because this branch is where a
                                // too-narrow extraction hides: it renders the same
                                // "Something went wrong" as a genuine playback
                                // failure, which is how quote-post videos stayed
                                // broken (nubecita-o91i). The embed class name is
                                // the fact that identifies a repeat.
                                Timber.w(
                                    "video resolve failed: no video in embed=%s uri=%s",
                                    post.embed.javaClass.simpleName,
                                    postUri,
                                )
                                setState {
                                    copy(
                                        loadStatus =
                                            VideoPlayerLoadStatus.Error(
                                                VideoPlayerError.Unknown(cause = NO_VIDEO_EMBED),
                                            ),
                                    )
                                }
                                return@onSuccess
                            }
                            show(post, video, force)
                            if (isCinemaShown) loadMoreVideos(post)
                            // Arm the auto-hide timer the first time the
                            // screen reaches Ready (subsequent Ready entries
                            // — e.g. retry — don't re-arm; the user's
                            // interactions are the only thing that does).
                            if (!autoHideArmed) {
                                autoHideArmed = true
                                scheduleChromeAutoHide()
                            }
                        }.onFailure { throwable ->
                            // DefaultPostRepository.getPost wraps its body in
                            // runCatching and does NOT rethrow, so navigating away
                            // mid-resolve arrives here as a
                            // Result.failure(CancellationException) — nothing
                            // failed, the screen is going away. Rethrow to restore
                            // the cooperative cancellation runCatching swallowed,
                            // which also skips the log and the error paint: this
                            // block is still reached on a cancelled scope because
                            // neither is a suspension point.
                            if (throwable is CancellationException) throw throwable
                            // The third failure path into the same vague "Something
                            // went wrong": getPost itself failed (network, 5xx, bad
                            // URI). Log the cause's type, don't pass the throwable
                            // — Timber folds a stack trace into the message and
                            // CrashlyticsTree makes every WARN a breadcrumb, so a
                            // trace here would eat the per-breadcrumb budget for no
                            // added signal. `name`, not `simpleName` like the two
                            // logs above: those print sealed types whose every
                            // implementor is a named declaration, whereas an
                            // arbitrary Throwable really can be anonymous — and
                            // `simpleName` is empty for those.
                            Timber.w(
                                "video resolve failed: %s uri=%s",
                                throwable.javaClass.name,
                                postUri,
                            )
                            setState {
                                copy(
                                    loadStatus =
                                        VideoPlayerLoadStatus.Error(
                                            throwable.toVideoPlayerError(),
                                        ),
                                )
                            }
                        }
                }
        }

        /** Goes on to [post], another video, in place of the current one. */
        private fun watch(post: PostUi) {
            val video = post.embed.video ?: return
            // A late answer for the last video would put that one back.
            resolveJob?.cancel()
            // A frame of the last video's shape would stretch the first of this one.
            setState { copy(aspectRatio = null) }
            // A list keeps the post as it was loaded, without a like given since.
            val interactions = postInteractionsCache.state.value[post.id]
            show(if (interactions == null) post else post.mergeInteractionState(interactions), video)
            showMoreVideos()
        }

        /** Plays [video] and shows [post] beside it. [force]: also when the player has it already. */
        private fun show(
            post: PostUi,
            video: EmbedUi.Video,
            force: Boolean = false,
        ) {
            startPlaying(video, force)
            // On instance-transfer the holder may already
            // have decoded the video and emitted a real
            // aspectRatio into state.aspectRatio via the
            // videoAspectRatio collector. Don't clobber that
            // measured value with the (possibly fallback)
            // lexicon hint — fall back to the hint only
            resolvedPost = post
            postInteractionsCache.seed(listOf(post))
            setState {
                copy(
                    postUri = post.id,
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    posterUrl = video.posterUrl,
                    altText = video.altText,
                    aspectRatio =
                        sharedVideoPlayer.videoAspectRatio.value
                            ?: aspectRatio
                            ?: video.aspectRatio,
                    // Together with the shape: the picture on the surface can be the last video's.
                    hasPicture = sharedVideoPlayer.hasRenderedFrame.value,
                    // Social metadata from the resolved post —
                    // populated together on Ready (nubecita-6rdb.2).
                    author = post.author,
                    stats = post.stats,
                    viewer = post.viewer,
                    text = post.text,
                )
            }
        }

        /** Takes the player for [video]. */
        private fun startPlaying(
            video: EmbedUi.Video,
            force: Boolean = false,
        ) {
            shownVideo = video
            windowPlayback.take(openedVideo)
            if (force) sharedVideoPlayer.clearPlaybackError()
            val alreadyBound =
                sharedVideoPlayer.boundPlaylistUrl.value == video.playlistUrl
            if (!alreadyBound) {
                sharedVideoPlayer.bind(
                    playlistUrl = video.playlistUrl,
                    posterUrl = video.posterUrl,
                )
            } else if (force) {
                // Retry path with the same URL: ask ExoPlayer
                // to re-prepare the existing media item.
                sharedVideoPlayer.prepareCurrent()
            }
            sharedVideoPlayer.setMode(PlaybackMode.Fullscreen)
            // Another window's fullscreen player may have left it at its own.
            sharedVideoPlayer.setMuted(uiState.value.isMuted)
            if (!surfaceAttached) {
                sharedVideoPlayer.attachSurface()
                surfaceAttached = true
            }
            sharedVideoPlayer.play()
            setState { copy(hasPlayer = true) }
        }

        private fun dismissComments() {
            setState { copy(isCommentsOpen = false) }
            if (uiState.value.chromeVisible) {
                scheduleChromeAutoHide()
            }
        }

        private fun onCinemaShown(isShown: Boolean) {
            if (isShown == isCinemaShown) return
            isCinemaShown = isShown
            if (isShown) {
                cancelChromeAutoHide()
                // The comments have a pane of their own there.
                setState { copy(isCommentsOpen = false, chromeVisible = true) }
                resolvedPost?.let(::loadMoreVideos)
            } else if (uiState.value.chromeVisible && uiState.value.loadStatus == VideoPlayerLoadStatus.Ready) {
                scheduleChromeAutoHide()
            }
        }

        /** The queue around [watched]; without one the author's other videos, or what is popular when there are none. */
        private fun loadMoreVideos(watched: PostUi) {
            if (cinemaVideos != null || moreVideosJob?.isActive == true) return
            moreVideosJob =
                viewModelScope.launch {
                    var retryDelayMs = FIRST_RETRY_DELAY_MS
                    repeat(MAX_RETRIES) {
                        if (loadFirstVideos(watched)) return@launch
                        delay(retryDelayMs)
                        retryDelayMs *= 4
                    }
                    loadFirstVideos(watched)
                }
        }

        /** False when they failed to load: there is nothing on screen yet that would ask for them again. */
        private suspend fun loadFirstVideos(watched: PostUi): Boolean {
            if (queue == null) {
                val ofAuthor = videosOf(watched.author.did)
                val videos = ofAuthor?.ifEmpty { null } ?: videosOf(authorDid = null)
                if (videos.isNullOrEmpty() && (ofAuthor == null || videos == null)) return false
                cinemaVideos = videos
                showMoreVideos()
            } else {
                if (!queue.loadUpTo(watched)) return false
                cinemaVideos = queue.videos
                queue.readAhead()
            }
            return true
        }

        private fun loadMoreOfQueue() {
            if (queue == null || queue.isAtEnd || cinemaVideos == null || moreVideosJob?.isActive == true) return
            moreVideosJob = viewModelScope.launch { queue.readAhead(atLeast = queueNeighbours().next.size + 1) }
        }

        /** Loads until enough videos are left to watch. More than a page when a page is all videos with a warning. */
        private suspend fun VideoQueuePages.readAhead(atLeast: Int = 0) {
            showQueue()
            while (queueNeighbours().next.size < maxOf(atLeast, MIN_VIDEOS_AHEAD) && loadMore()) {
                cinemaVideos = videos
                showQueue()
            }
        }

        /** Null when they failed to load. */
        private suspend fun videosOf(authorDid: String?): List<PostUi>? {
            val page =
                videoFeedSources
                    .create(authorDid)
                    .loadPage(cursor = null)
                    .getOrNull() ?: return null
            // A feed can repeat a post, and the list is keyed by it.
            val videos = page.items.distinctBy { it.id }
            return videos.filter { it.canBeOffered }.takeIf { it.any { video -> video.id != postUri } }.orEmpty()
        }

        private fun showMoreVideos() {
            if (queue == null) {
                setState { copy(moreVideos = cinemaVideos.orEmpty().filter { it.id != postUri }.toImmutableList()) }
                return
            }
            showQueue()
            if (uiState.value.moreVideos.size < MIN_VIDEOS_AHEAD) loadMoreOfQueue()
        }

        private fun showQueue() {
            val (previous, next) = queueNeighbours()
            setState { copy(moreVideos = next.toImmutableList(), hasPreviousVideo = previous.isNotEmpty()) }
        }

        /** The videos before and after the one being watched, without those that can't be offered. */
        private fun queueNeighbours(): QueueNeighbours {
            val videos = if (queue == null) emptyList() else cinemaVideos.orEmpty()
            val current = videos.indexOfFirst { it.id == postUri }
            if (current < 0) return QueueNeighbours(emptyList(), emptyList())
            val (previous, next) =
                videos.withIndex().filter { it.index != current && it.value.canBeOffered }.partition { it.index < current }
            return QueueNeighbours(previous.map { it.value }, next.map { it.value })
        }

        private fun scheduleChromeAutoHide() {
            autoHideJob?.cancel()
            setState { copy(chromeVisible = true) }
            if (uiState.value.isCommentsOpen || chromeHeldByKeyboard || isCinemaShown) return
            autoHideJob =
                viewModelScope.launch {
                    delay(CHROME_AUTO_HIDE_MS)
                    // A finished clip keeps its controls: the Replay button
                    // is the only thing left to do on it.
                    if (!uiState.value.isCommentsOpen && !uiState.value.hasEnded) {
                        setState { copy(chromeVisible = false) }
                    }
                }
        }

        private fun cancelChromeAutoHide() {
            autoHideJob?.cancel()
            autoHideJob = null
        }

        override fun onCleared() {
            super.onCleared()
            if (surfaceAttached) sharedVideoPlayer.detachSurface()
        }

        private companion object {
            const val CHROME_AUTO_HIDE_MS: Long = 3_000L

            /** With fewer videos than this left in the queue, more are loaded. About as many as the pane shows. */
            const val MIN_VIDEOS_AHEAD: Int = 5

            /** After 2, 8 and 32 seconds. */
            const val MAX_RETRIES: Int = 3
            const val FIRST_RETRY_DELAY_MS: Long = 2_000L
            const val NO_VIDEO_EMBED: String = "Post has no video embed"
        }

        /** Among the other videos. A still has no place for a content warning's cover, so a video that has one is left out. */
        private val PostUi.canBeOffered: Boolean
            get() = embed.video.let { it != null && it.contentWarning == null }

        private data class QueueNeighbours(
            val previous: List<PostUi>,
            val next: List<PostUi>,
        )

        // The holder flows the screen state projects, named for the combine's
        // destructuring.
        private data class PlayerSnapshot(
            val isPlaying: Boolean,
            val positionMs: Long,
            val durationMs: Long,
            val playbackError: Throwable?,
            val isEnded: Boolean,
        )
    }
