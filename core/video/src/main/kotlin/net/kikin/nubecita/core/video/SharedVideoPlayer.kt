@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package net.kikin.nubecita.core.video

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.NoOpAnalyticsClient
import net.kikin.nubecita.core.analytics.VideoPlay
import net.kikin.nubecita.core.analytics.VideoSurface

/**
 * Process-scoped owner of *the* `ExoPlayer` instance.
 *
 * Multiple Compose surfaces (feed cards, fullscreen route) attach and
 * detach against this holder; the underlying player is lazily created
 * on the first [bind] call and recreated after [release] or idle-release.
 * Audio-focus discipline and unmute state live here (not on the surface)
 * so flipping between [PlaybackMode.FeedPreview] and
 * [PlaybackMode.Fullscreen] is a mode change, not a re-prepare.
 *
 * Constructor takes a [playerFactory] lambda so unit tests can inject
 * relaxed mockks. Production code uses [createSharedVideoPlayer] to wire
 * the real Media3 chain.
 *
 * Design: `docs/superpowers/specs/2026-05-16-fullscreen-video-player-design.md`.
 */
class SharedVideoPlayer
    internal constructor(
        private val playerFactory: (DefaultTrackSelector) -> ExoPlayer,
        private val trackSelectorFactory: () -> DefaultTrackSelector,
        private val scope: CoroutineScope,
        // All ExoPlayer touches MUST happen on the application thread —
        // `verifyApplicationThread()` throws otherwise (see
        // https://developer.android.com/guide/topics/media/issues/player-accessed-on-wrong-thread).
        // The provided [scope] is `@ApplicationScope` in production
        // (Dispatchers.Default), so background jobs that read or release
        // the player explicitly hop to this dispatcher before touching it.
        // Tests inject the same scheduler that drives `runTest` so
        // advanceTimeBy still drives the polling deterministically.
        private val mainDispatcher: CoroutineDispatcher,
        private val idleReleaseMs: Long,
        // App/process lifecycle. Injected so unit tests can drive ON_STOP
        // through a LifecycleRegistry; production passes
        // ProcessLifecycleOwner.get().lifecycle via createSharedVideoPlayer.
        lifecycle: Lifecycle,
        // Whether the app is currently in Picture-in-Picture. Defaults to
        // `{ false }` so non-PiP callers (and existing tests) keep the original
        // background-pause behavior; production wires it to
        // `PipController.isInPip` (design D6). Read as a lambda, not a captured
        // boolean, because the PiP state changes after this holder is built.
        private val isInPip: () -> Boolean = { false },
        // Analytics sink for `video_play`. Defaults to a no-op so unit tests that
        // construct the holder directly stay analytics-free; production always
        // wires the real client through [createSharedVideoPlayer].
        private val analytics: AnalyticsClient = NoOpAnalyticsClient(),
    ) {
        // Pause playback when the whole app goes to the background so audio
        // doesn't keep playing. Pause-only: returning to the foreground leaves
        // playback paused; the user taps play. Only pauses an already-constructed
        // player (never builds one just to pause it).
        //
        // EXCEPT in Picture-in-Picture (Pro perk): entering PiP stops the
        // Activity and fires ON_STOP, but the PiP window IS the foreground for
        // playback — pausing here would defeat the whole feature. A real dismiss
        // leaves PiP first (`isInPip()` flips false via the Activity bridge), so
        // the subsequent ON_STOP pauses as normal. This is the load-bearing seam
        // for `pro-picture-in-picture` (design D6).
        private val appBackgroundObserver =
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    if (isInPip()) return
                    cachedExoPlayer?.pause()
                }
            }

        init {
            // Lifecycle.addObserver MUST run on the main thread; hop there.
            // Main.immediate is synchronous when the caller is already on Main.
            scope.launch(mainDispatcher) { lifecycle.addObserver(appBackgroundObserver) }
        }

        private val _mode = MutableStateFlow(PlaybackMode.FeedPreview)
        val mode: StateFlow<PlaybackMode> = _mode.asStateFlow()

        private val _boundPlaylistUrl = MutableStateFlow<String?>(null)
        val boundPlaylistUrl: StateFlow<String?> = _boundPlaylistUrl.asStateFlow()

        private val _isPlaying = MutableStateFlow(false)
        val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

        /**
         * True while the clip has played to its end and stopped there
         * (`STATE_ENDED`). Only the fullscreen player gets there, since it
         * plays once; the feed preview loops. Any seek or [play] leaves the
         * state, and so clears this (nubecita-96l4.2.7).
         */
        private val _isEnded = MutableStateFlow(false)
        val isEnded: StateFlow<Boolean> = _isEnded.asStateFlow()

        // The clip we've already logged a `video_play` for, so play/pause toggles
        // and the feed→fullscreen mode flip on the SAME clip don't re-log. Reset
        // on a new bind and on release. Touched only on the application thread
        // (bind / release / the ExoPlayer listener), so it needs no locking.
        private var loggedPlayForUrl: String? = null

        // positionMs / durationMs are declared on the contract here in zak.1
        // so consumers can compile against the final shape. The polling
        // Job that actually updates them lives in zak.4 (VM-level concern
        // — only matters when a fullscreen surface needs the seek bar to
        // reflect playback progress).
        private val _positionMs = MutableStateFlow(0L)
        val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

        private val _durationMs = MutableStateFlow(0L)
        val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

        // Populated by zak.4's Player.Listener wiring. Surfaces ExoPlayer
        // playback errors (ExoPlaybackException, HLS playlist 404, codec
        // failures) so the VideoPlayerViewModel can map them to a
        // VideoPlayerLoadStatus.Error variant.
        private val _playbackError = MutableStateFlow<Throwable?>(null)
        val playbackError: StateFlow<Throwable?> = _playbackError.asStateFlow()

        // Decoded video aspect ratio (`width / height`, with the codec's
        // pixelWidthHeightRatio applied for anamorphic streams). Null
        // until the first frame is rendered; once known, takes
        // precedence over the lexicon's optional aspectRatio hint —
        // covers the case where Bluesky's app.bsky.embed.video#view
        // omits aspectRatio and the consumer would otherwise fall back
        // to a hardcoded 16:9 letterbox.
        private val _videoAspectRatio = MutableStateFlow<Float?>(null)
        val videoAspectRatio: StateFlow<Float?> = _videoAspectRatio.asStateFlow()

        private val _hasRenderedFrame = MutableStateFlow(false)

        /**
         * True once the bound video has a picture on the surface. Until then the surface holds the last
         * picture of the video before it, in that one's shape.
         */
        val hasRenderedFrame: StateFlow<Boolean> = _hasRenderedFrame.asStateFlow()

        // Not yet wired — all zak.1 mutations happen on the main thread
        // (single-threaded tests). Mutex enforcement + concurrency tests
        // land in zak.2 when the feed coordinator drives this holder
        // concurrently with the VideoPlayerViewModel.
        @Suppress("unused")
        private val mutationMutex = Mutex()

        // Raw ExoPlayer reference — no underscore since it has no public counterpart;
        // the public observable is `player: StateFlow<Player?>` backed by `_player`.
        private var cachedExoPlayer: ExoPlayer? = null
        private var cachedTrackSelector: DefaultTrackSelector? = null
        private val _player = MutableStateFlow<androidx.media3.common.Player?>(null)

        /**
         * The currently-bound `DefaultTrackSelector`, lazy-constructed
         * alongside the ExoPlayer. Exposed for in-feed bitrate-floor
         * unlock logic (see `:feature:feed:impl`'s coordinator). zak.4's
         * VM will likely subsume this surface when the sustained-playback
         * unlock policy moves into the holder; for now the accessor is
         * internal and only `:feature:feed:impl` consumes it.
         *
         * Null after release / idle-release, populated lazily on the
         * next bind() that triggers requirePlayer().
         */
        val trackSelector: DefaultTrackSelector?
            get() = cachedTrackSelector

        /**
         * Reactive view of the currently-bound ExoPlayer instance. Emits
         * `null` until the first surface attaches and `bind()` triggers
         * lazy construction, then the live ExoPlayer; emits `null`
         * again when `release()` or the idle-release timer tears the
         * player down. Compose surfaces render `PlayerSurface(player =
         * player.collectAsStateWithLifecycle().value)` against this so
         * recomposition tracks the bound state automatically; the
         * static poster image underneath the surface (per the design's
         * "surface composition rule") shows through whenever the value
         * is null.
         */
        val player: StateFlow<androidx.media3.common.Player?> = _player.asStateFlow()

        private fun requirePlayer(): ExoPlayer {
            val existing = cachedExoPlayer
            if (existing != null) return existing
            val ts = cachedTrackSelector ?: trackSelectorFactory().also { cachedTrackSelector = it }
            val built = playerFactory(ts)
            built.addListener(playerStateListener)
            // Apply the loop policy for the current mode at construction: the
            // holder rests in FeedPreview, so a fresh / idle-rebuilt player must
            // loop from the first bind. setMode early-returns when the mode is
            // unchanged, so it can't establish this for the resting state.
            built.repeatMode = repeatModeFor(_mode.value)
            cachedExoPlayer = built
            _player.value = built
            return built
        }

        /**
         * Loop in [PlaybackMode.FeedPreview] so a short silent clip — e.g. an
         * uploaded GIF, which Bluesky transcodes to a sub-second muted MP4 with
         * no GIF marker (the embed is `app.bsky.embed.video` / `video/mp4`) —
         * keeps playing instead of ending on a dead/black frame, matching the
         * official app's in-feed GIF behavior. [PlaybackMode.Fullscreen] plays
         * once with controls. Conceptually: feed autoplay is a looping preview;
         * fullscreen is real playback. `repeatMode` is a player flag set on mode
         * transitions only — never in the scroll/compose path — so it adds no
         * per-frame cost and preserves the single-player invariant.
         */
        private fun repeatModeFor(mode: PlaybackMode): Int =
            when (mode) {
                PlaybackMode.FeedPreview -> androidx.media3.common.Player.REPEAT_MODE_ONE
                PlaybackMode.Fullscreen -> androidx.media3.common.Player.REPEAT_MODE_OFF
            }

        private var refcount: Int = 0
        private var idleReleaseJob: Job? = null

        private var positionPollingJob: Job? = null

        private val playerStateListener: androidx.media3.common.Player.Listener =
            object : androidx.media3.common.Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _isPlaying.value = isPlaying
                    if (isPlaying) {
                        logFirstPlay()
                        startPositionPolling()
                    } else {
                        stopPositionPolling()
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    _playbackError.value = error
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _isEnded.value = playbackState == androidx.media3.common.Player.STATE_ENDED
                    if (playbackState == androidx.media3.common.Player.STATE_READY) {
                        val p = cachedExoPlayer ?: return
                        _durationMs.value = p.duration.coerceAtLeast(0L)
                        // Successful (re-)prepare clears any prior playback
                        // error so the consuming VM doesn't get stuck in an
                        // Error LoadStatus after a transient HLS failure
                        // recovers (e.g. retry → re-prepare → STATE_READY).
                        _playbackError.value = null
                    }
                }

                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    if (videoSize.width <= 0 || videoSize.height <= 0) return
                    // pixelWidthHeightRatio accounts for anamorphic streams
                    // where the storage aspect differs from the display
                    // aspect — multiply it in so the rendered Box matches
                    // the player's actual display dimensions.
                    val ratio =
                        (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) /
                            videoSize.height.toFloat()
                    _videoAspectRatio.value = ratio
                }

                override fun onRenderedFirstFrame() {
                    _hasRenderedFrame.value = true
                }
            }

        private fun startPositionPolling() {
            if (positionPollingJob?.isActive == true) return
            positionPollingJob =
                scope.launch(mainDispatcher) {
                    while (isActive) {
                        val p = cachedExoPlayer
                        if (p != null) {
                            _positionMs.value = p.currentPosition.coerceAtLeast(0L)
                        }
                        delay(POSITION_POLLING_INTERVAL_MS)
                    }
                }
        }

        private fun stopPositionPolling() {
            positionPollingJob?.cancel()
            positionPollingJob = null
        }

        /**
         * Increment the active-surface refcount. The first call after a
         * zero-refcount state cancels any pending idle-release timer so
         * the ExoPlayer instance survives a quick detach → attach
         * round-trip (which happens during the feed → fullscreen
         * surface hand-off as one PlayerSurface unmounts and another
         * mounts).
         *
         * The 0 → 1 transition also restarts position polling if the
         * player is already in `isPlaying = true`. The polling job is
         * driven by `onIsPlayingChanged`, so a refcount-zero
         * `stopPositionPolling()` leaves no listener to restart it when
         * the next surface attaches mid-playback (e.g. fullscreen route
         * → back to feed within the idle-release grace window). Without
         * this restart, `positionMs` would freeze at its last value
         * until the user paused and resumed.
         */
        fun attachSurface() {
            val wasZero = refcount == 0
            refcount += 1
            idleReleaseJob?.cancel()
            idleReleaseJob = null
            if (wasZero && cachedExoPlayer?.isPlaying == true) {
                startPositionPolling()
            }
        }

        /**
         * Decrement the refcount. Clamps at zero so a stray detach from
         * a never-attached composable can't poison the count. When the
         * count drops to zero, schedules an idle-release job that calls
         * [ExoPlayer.release] after [idleReleaseMs] of continuous
         * zero-refcount. Hardware video decoders are finite; pinning
         * the player while the user reads text posts is wasteful.
         */
        fun detachSurface() {
            if (refcount == 0) return
            refcount -= 1
            if (refcount == 0) {
                // No surface is observing positionMs anymore — kill the
                // poller immediately to drop the 250ms background tick.
                // The idle-release timer below still tears down the player
                // itself after the grace window.
                stopPositionPolling()
                idleReleaseJob?.cancel()
                idleReleaseJob =
                    scope.launch(mainDispatcher) {
                        delay(idleReleaseMs)
                        cachedExoPlayer?.release()
                        cachedExoPlayer = null
                        cachedTrackSelector = null
                        _player.value = null
                        _isPlaying.value = false
                        _isEnded.value = false
                        _positionMs.value = 0L
                        _durationMs.value = 0L
                        _playbackError.value = null
                        _videoAspectRatio.value = null
                        _hasRenderedFrame.value = false
                        _boundPlaylistUrl.value = null
                        _mode.value = PlaybackMode.FeedPreview
                    }
            }
        }

        /**
         * Flip the holder's [PlaybackMode]. Idempotent on same mode.
         *
         * On [PlaybackMode.Fullscreen]: ExoPlayer's audio attributes get
         * `handleAudioFocus = true`, so Media3's built-in handler claims
         * focus on the next `play()` and pauses on transient loss
         * (incoming call, other media). Volume goes to 1, and the HLS
         * bitrate floor is LIFTED — fullscreen viewing is an explicit
         * user signal that quality matters, so ExoPlayer's adaptive
         * bitrate selector chooses the best variant the network and
         * decoder can sustain.
         *
         * On [PlaybackMode.FeedPreview]: `handleAudioFocus = false`
         * (silent preview must never interrupt the user's music),
         * volume = 0, and the HLS bitrate floor is RE-PINNED to the
         * lowest variant. Feed autoplay-muted previews are the
         * data-intensive case (every visible card preloads, most plays
         * are scroll-past seconds); pinning low keeps cellular costs
         * sane. The coordinator's sustained-playback unlock timer
         * still applies if the user deliberately lingers on a single
         * feed card.
         */
        fun setMode(target: PlaybackMode) {
            if (_mode.value == target) return
            val attrs = audioAttributes
            val p = requirePlayer()
            // Feed preview loops (GIF-like); fullscreen plays once. See repeatModeFor.
            p.repeatMode = repeatModeFor(target)
            when (target) {
                PlaybackMode.Fullscreen -> {
                    p.setAudioAttributes(attrs, true)
                    p.volume = 1f
                    applyBitrateFloor(forceLowest = false)
                }
                PlaybackMode.FeedPreview -> {
                    p.setAudioAttributes(attrs, false)
                    p.volume = 0f
                    applyBitrateFloor(forceLowest = true)
                }
            }
            _mode.value = target
        }

        /**
         * Mutate the cached [DefaultTrackSelector]'s `forceLowestBitrate`
         * parameter. No-op if the track selector hasn't been
         * lazy-constructed yet (no `bind` / `setMode` has touched the
         * player). Safe to call from any code path already on the
         * application thread — the VM hops to [mainDispatcher] for
         * its player accesses, the coordinator uses
         * `Dispatchers.Main.immediate` for its scope, and unit tests
         * single-thread through the test scheduler.
         */
        private fun applyBitrateFloor(forceLowest: Boolean) {
            val ts = cachedTrackSelector ?: return
            ts.setParameters(ts.buildUponParameters().setForceLowestBitrate(forceLowest))
        }

        private val audioAttributes: androidx.media3.common.AudioAttributes =
            androidx.media3.common.AudioAttributes
                .Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()

        /**
         * Log `video_play` the first time playback starts for the bound clip.
         * Deduped per URL (so play/pause and the feed→fullscreen mode flip don't
         * re-log); the surface/autoplay split is derived from [mode]
         * ([PlaybackMode.FeedPreview] = silent in-feed autoplay, else a deliberate
         * fullscreen play). PII-free — no clip URI leaves the process.
         */
        private fun logFirstPlay() {
            val url = _boundPlaylistUrl.value ?: return
            if (url == loggedPlayForUrl) return
            loggedPlayForUrl = url
            val autoplay = _mode.value == PlaybackMode.FeedPreview
            analytics.log(
                VideoPlay(
                    surface = if (autoplay) VideoSurface.Feed else VideoSurface.VideoPlayer,
                    autoplay = autoplay,
                ),
            )
        }

        /** Resume playback. Volume + audio-focus state come from the current [mode]. */
        fun play() {
            val p = requirePlayer()
            // A fullscreen clip plays once (REPEAT_MODE_OFF) and then sits in
            // STATE_ENDED, where play() alone does nothing: the frame stays
            // frozen while the controls flip to Pause. Play on a finished clip
            // means "again", as in Media3's own play button (nubecita-96l4.2.3).
            if (p.playbackState == androidx.media3.common.Player.STATE_ENDED) p.seekTo(0)
            p.play()
            // _isPlaying.value driven by playerStateListener.onIsPlayingChanged.
        }

        /** Pause playback. The bound URL stays — re-binding to the same URL is idempotent. */
        fun pause() {
            requirePlayer().pause()
            // _isPlaying.value driven by playerStateListener.onIsPlayingChanged.
        }

        /**
         * Seek within the current media item. [positionMs] follows at once: the
         * poller only runs while playing, so a paused seek would otherwise leave
         * the read-out (and the next relative skip) on the old position.
         */
        fun seekTo(positionMs: Long) {
            requirePlayer().seekTo(positionMs)
            _positionMs.value = positionMs.coerceAtLeast(0L)
        }

        /**
         * Flip volume between 0f and 1f when in [PlaybackMode.Fullscreen].
         * No-op in [PlaybackMode.FeedPreview]: the silent-preview
         * contract pins volume at 0, and unmute requires entering
         * Fullscreen first (which itself flips volume to 1). Calling
         * this in FeedPreview would otherwise silently break the
         * "never interrupt the user's music" invariant.
         */
        fun toggleMute() {
            if (_mode.value != PlaybackMode.Fullscreen) return
            val p = requirePlayer()
            p.volume = if (p.volume > 0f) 0f else 1f
        }

        /**
         * Sets the sound of the fullscreen player, whatever the screen that had it before left it at.
         * No-op in [PlaybackMode.FeedPreview], as [toggleMute].
         */
        fun setMuted(muted: Boolean) {
            if (_mode.value != PlaybackMode.Fullscreen) return
            requirePlayer().volume = if (muted) 0f else 1f
        }

        /**
         * Force-release the underlying ExoPlayer immediately and clear
         * the bound URL. Used by the auth-state-cleared broadcaster on
         * logout so a stale player doesn't survive across users. Also
         * called by the idle-release timer, which goes through the same
         * cleanup path.
         */
        fun release() {
            stopPositionPolling()
            idleReleaseJob?.cancel()
            idleReleaseJob = null
            cachedExoPlayer?.release()
            cachedExoPlayer = null
            cachedTrackSelector = null
            _player.value = null
            _mode.value = PlaybackMode.FeedPreview
            _boundPlaylistUrl.value = null
            loggedPlayForUrl = null
            _isPlaying.value = false
            _isEnded.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
            _playbackError.value = null
            _videoAspectRatio.value = null
            _hasRenderedFrame.value = false
        }

        /**
         * Bind the holder to a video. Idempotent on same `playlistUrl`:
         * a re-bind to the URL already in [boundPlaylistUrl] is a no-op,
         * which is the load-bearing property for the feed → fullscreen
         * instance-transfer. Different URL triggers `setMediaItem` +
         * `prepare`; the previous media item is replaced.
         *
         * If the player was previously released (manual or idle-release),
         * the factory is invoked to construct a fresh [ExoPlayer] before
         * proceeding — this is the lazy-reconstruction contract.
         *
         * [posterUrl] is reserved for a future poster-binding seam — the
         * surface composables resolve their own poster image today, so
         * this method only stores the URL but doesn't act on it. Kept on
         * the contract so future bind-time poster fetches don't require
         * a breaking API change.
         */
        fun bind(
            playlistUrl: String,
            posterUrl: String?,
        ) {
            if (_boundPlaylistUrl.value == playlistUrl) {
                val p = cachedExoPlayer
                if (p != null && (p.playbackState == androidx.media3.common.Player.STATE_IDLE || p.playbackState == androidx.media3.common.Player.STATE_ENDED || _playbackError.value != null)) {
                    _playbackError.value = null
                    p.seekTo(0)
                    p.prepare()
                }
                return
            }
            val p = requirePlayer()
            // New media item — drop any prior playback error so the VM
            // doesn't immediately bounce back into Error before the new
            // prepare() either succeeds (STATE_READY clears) or fails
            // (onPlayerError re-sets). Also drop the cached video
            // dimensions: the next clip's aspect ratio may differ, and
            // until the new first frame is rendered the consumer should
            // fall back to the lexicon hint rather than the prior clip's
            // measured ratio. The position and the length are the prior
            // clip's too until this one plays, and a skip counts from them.
            _playbackError.value = null
            _isEnded.value = false
            _videoAspectRatio.value = null
            _hasRenderedFrame.value = false
            _positionMs.value = 0L
            _durationMs.value = 0L
            p.setMediaItem(
                androidx.media3.common.MediaItem
                    .fromUri(playlistUrl),
            )
            p.prepare()
            _boundPlaylistUrl.value = playlistUrl
            // New clip — arm a fresh `video_play` for its first play.
            loggedPlayForUrl = null
        }

        /**
         * Re-prepare the currently-bound media item without changing
         * [boundPlaylistUrl]. Used by retry flows: after a transient
         * playback failure, the consumer clears the error and asks the
         * player to try the same URL again. No-op if no media item is
         * bound (i.e. the player has been released).
         */
        fun prepareCurrent() {
            val p = cachedExoPlayer ?: return
            _playbackError.value = null
            p.prepare()
        }

        /**
         * Drop a sticky [playbackError] without otherwise touching the
         * player. Used by the VM's retry path so the
         * combine(...).onEach handler doesn't bounce the screen straight
         * back into Error between the user tapping Retry and the next
         * STATE_READY (or fresh onPlayerError) arriving.
         */
        fun clearPlaybackError() {
            _playbackError.value = null
        }
    }

/**
 * Production factory for [SharedVideoPlayer]. Wires the real Media3
 * chain: an `ExoPlayer` built with a `DefaultTrackSelector` whose
 * HLS-bitrate floor starts pinned to the lowest variant (the
 * sustained-playback unlock arrives in a follow-up task for
 * `nubecita-zak.4`; the floor stays unconditionally pinned for
 * `zak.1`). Audio attributes start at `FeedPreview` defaults
 * (`handleAudioFocus = false`, volume = 0) — `setMode(Fullscreen)`
 * flips them in.
 *
 * The [ExoPlayer] is constructed lazily inside the [playerFactory] lambda
 * so the holder can recreate it after [SharedVideoPlayer.release] without
 * needing a new [SharedVideoPlayer] instance.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun createSharedVideoPlayer(
    context: android.content.Context,
    scope: CoroutineScope,
    idleReleaseMs: Long = DEFAULT_IDLE_RELEASE_MS,
    lifecycle: Lifecycle = ProcessLifecycleOwner.get().lifecycle,
    isInPip: () -> Boolean = { false },
    // Last (with a safe default) so existing positional callers / baseline-profile
    // method descriptors for createSharedVideoPlayer(Context, CoroutineScope, Long…)
    // stay stable.
    analytics: AnalyticsClient = NoOpAnalyticsClient(),
): SharedVideoPlayer {
    val appContext = context.applicationContext
    return SharedVideoPlayer(
        playerFactory = { trackSelector ->
            val attrs =
                androidx.media3.common.AudioAttributes
                    .Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build()
            val renderersFactory =
                DefaultRenderersFactory(appContext)
                    .setEnableDecoderFallback(true)
                    .forceDisableMediaCodecAsynchronousQueueing()
                    .setMediaCodecSelector(emulatorSafeMediaCodecSelector)
            ExoPlayer
                .Builder(appContext, renderersFactory)
                .setTrackSelector(trackSelector)
                .build()
                .apply {
                    volume = 0f
                    setAudioAttributes(attrs, false)
                }
        },
        trackSelectorFactory = {
            DefaultTrackSelector(appContext).apply {
                setParameters(buildUponParameters().setForceLowestBitrate(true))
            }
        },
        scope = scope,
        lifecycle = lifecycle,
        isInPip = isInPip,
        // The ExoPlayer is lazily constructed inside `playerFactory` on
        // the first `requirePlayer()` (called from bind() / setMode()),
        // and `verifyApplicationThread()` rejects any access from a
        // different thread thereafter. The internal background jobs
        // (position polling, idle-release teardown) launch on the
        // application scope (Dispatchers.Default) and hop to this
        // dispatcher before touching the player. Main.immediate keeps
        // the hop synchronous when callers are already on Main, avoiding
        // an unnecessary post-back to the looper for every player access.
        mainDispatcher = Dispatchers.Main.immediate,
        analytics = analytics,
        idleReleaseMs = idleReleaseMs,
    )
}

/** 30 seconds. Calibrated to the design's idle-release rule. */
const val DEFAULT_IDLE_RELEASE_MS: Long = 30_000L

private const val POSITION_POLLING_INTERVAL_MS: Long = 250L
