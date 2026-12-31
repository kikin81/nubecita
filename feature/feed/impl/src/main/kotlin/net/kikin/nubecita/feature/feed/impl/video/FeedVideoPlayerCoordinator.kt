@file:androidx.annotation.OptIn(UnstableApi::class)

package net.kikin.nubecita.feature.feed.impl.video

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.kikin.nubecita.core.video.PlaybackMode
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.WindowPlayback

/**
 * Owns one `ExoPlayer` instance and binds it to the most-visible video
 * card in the feed. Phase C of the openspec change
 * `add-feature-feed-video-embeds`. Lifecycle scoped to `FeedScreen`'s
 * composition: created via `remember { FeedVideoPlayerCoordinator(...) }`
 * and released via `DisposableEffect(Unit) { onDispose { coordinator.release() } }`.
 *
 * **Single-player invariant.** At most one `ExoPlayer` is materialized
 * at any time. Re-binding to a different post is a `setMediaItem` +
 * `prepare` + `play` sequence — never `ExoPlayer.Builder(...).build()`
 * a second time. Verified at runtime via `dumpsys media.player`.
 *
 * **Autoplay-muted by default; audio focus is sacred.** The bound
 * player runs at `volume = 0` and never claims audio focus. Opening
 * the app to read the feed while listening to music does NOT
 * interrupt the user's audio. Audio focus is requested ONLY when the
 * user explicitly taps the unmute icon ([toggleMute]); released on
 * mute toggle, scroll-away from the unmuted card, focus loss, or
 * [release].
 *
 * **Race-safety.** Player-state mutations are serialized via a coroutine
 * `Mutex` so audio-focus and visibility-driven bind callbacks don't
 * interleave (e.g. a focus-loss callback firing mid-rebind).
 *
 * **HLS bitrate floor.** Initial track selection forces the lowest
 * variant via the holder's factory. After
 * [SUSTAINED_PLAYBACK_BITRATE_UNLOCK_MS] of continuous playback on a
 * single bound video, the bitrate-floor logic is reworked in Task 3.
 *
 * @param context an Android `Context` retained for the broadcast
 *   receiver registration. The application context is used so the
 *   coordinator never retains the `Activity`.
 * @param audioManager the system [AudioManager]; passed in so unit
 *   tests can supply a mock.
 * @param sharedVideoPlayer the process-scoped video player holder that
 *   owns the underlying ExoPlayer lifecycle.
 * @param windowPlayback whether this window may play previews now.
 */
class FeedVideoPlayerCoordinator(
    context: Context,
    private val audioManager: AudioManager,
    private val sharedVideoPlayer: SharedVideoPlayer,
    private val windowPlayback: WindowPlayback,
) {
    /**
     * Reactive accessor for the underlying ExoPlayer, proxied from
     * [sharedVideoPlayer]. PostCardVideoEmbed reads this via
     * `coordinator.player.collectAsStateWithLifecycle()` to render
     * `PlayerSurface(player = …)` against the currently-bound player.
     * Null until the first bind triggers lazy construction, and null
     * again after the holder's idle-release timer fires.
     *
     * Exposed on the coordinator (not the holder directly) so the
     * existing PostCardVideoEmbed call site doesn't need to know about
     * `:core:video`; only the feed module's wiring is aware of the
     * delegation.
     */
    val player: StateFlow<androidx.media3.common.Player?> = sharedVideoPlayer.player

    private val appContext: Context = context.applicationContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()

    private val _boundPostId = MutableStateFlow<String?>(null)
    val boundPostId: StateFlow<String?> = _boundPostId.asStateFlow()

    private val _isUnmuted = MutableStateFlow(false)
    val isUnmuted: StateFlow<Boolean> = _isUnmuted.asStateFlow()

    private val _playbackHint = MutableStateFlow(PlaybackHint.None)
    val playbackHint: StateFlow<PlaybackHint> = _playbackHint.asStateFlow()

    /**
     * Active focus request handle; non-null while we hold focus. Kept
     * so `abandonAudioFocus` can release the same instance the
     * `requestAudioFocus` claim returned.
     */
    private var activeFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered: Boolean = false
    private var bitrateUnlockJob: Job? = null
    private var released: Boolean = false

    private val playbackStartedListener: Player.Listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val p = sharedVideoPlayer.player.value ?: return
                if (playbackState == Player.STATE_READY && p.playWhenReady) {
                    notifyPlaybackStarted()
                }
            }
        }

    /**
     * Re-attached every time [sharedVideoPlayer.player] emits a fresh
     * ExoPlayer (first bind, or post-idle-release rebind). Triggers
     * [notifyPlaybackStarted] when the player reaches STATE_READY +
     * playWhenReady. The holder's lazy reconstruction means the
     * listener registration can't live in a one-shot factory — it
     * must follow the player instance through release-and-recreate
     * cycles. The job is cancelled in [release].
     *
     * MUST be declared AFTER [playbackStartedListener] — [scope] uses
     * `Dispatchers.Main.immediate`, so when FeedScreen recomposes on
     * the main thread while the holder already has a non-null player
     * (e.g. coming back from post detail before the 30 s idle-release
     * fires), `scope.launch { ... }` runs the body synchronously inside
     * the coordinator's `<init>`. The StateFlow.collect's first emission
     * is also synchronous and reads [playbackStartedListener] via its
     * accessor — if that field's initializer hasn't run yet,
     * `current.addListener(null)` NPEs. Declaring the listener first
     * makes its backing field available before this collect can fire.
     */
    private val playerListenerAttachJob: Job =
        scope.launch {
            sharedVideoPlayer.player.collect { current ->
                current?.addListener(playbackStartedListener)
                // Note: we don't removeListener on the prior player — the
                // holder's release() already detached all listeners by
                // releasing the ExoPlayer. The flow emits null between
                // release and the next bind, and we no-op on null.
            }
        }

    /** The card at rest in the list, kept while this window may not play it. */
    private var restingTarget: VideoBindingTarget? = null
    private var mayPreview = false

    // Declared after everything bindInternal touches, for the reason above.
    private val mayPreviewJob: Job =
        scope.launch {
            windowPlayback.mayPreview.collect { may ->
                mayPreview = may
                bindInternal(restingTarget.takeIf { may })
            }
        }

    private val systemAudioAttributes: AudioAttributes =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()

    private val noisyReceiver: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    notifyBecomingNoisy()
                }
            }
        }

    /**
     * Hook called by [noisyReceiver] when the system delivers
     * `ACTION_AUDIO_BECOMING_NOISY` (headphones unplug, etc.).
     * Visibility-promoted to `internal` so unit tests can fire the
     * broadcast effect directly without standing up a real
     * BroadcastReceiver registration on a mocked Context.
     */
    fun notifyBecomingNoisy() {
        scope.launch { handleFocusLostInternal() }
    }

    private val focusChangeListener =
        AudioManager.OnAudioFocusChangeListener { focusChange ->
            handleSystemFocusChange(focusChange)
        }

    /**
     * Routes a system audio-focus-change event into the coordinator.
     * Visibility-promoted to `internal` so unit tests can fire focus
     * losses without reflecting into [AudioFocusRequest] (the
     * `getOnAudioFocusChangeListener()` accessor isn't exposed on
     * unit-test Android stubs). Production wiring goes through the
     * private [focusChangeListener] above.
     */
    fun handleSystemFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> scope.launch { handleFocusLostInternal() }
            // AUDIOFOCUS_GAIN re-emerges only when *we* already
            // requested focus and the system grants it after a
            // transient loss — Media3's internal handling is off
            // (handleAudioFocus = false), so the coordinator does
            // NOT auto-resume on gain. The user resumes via the
            // explicit "tap to resume" overlay → resume().
        }
    }

    /**
     * Bind the coordinator to a video card or unbind. Driven by
     * `FeedScreen`'s scroll-gated `LaunchedEffect` — `null` while
     * scrolling, the resting target the instant scroll settles. A
     * change of bound post id is treated as "rebind": auto-mute (if
     * the prior card was unmuted), reset the bitrate floor timer,
     * issue a fresh `setMediaItem`, and play muted.
     *
     * While another window of the app is the one to play, [target] waits here and
     * is bound when this window's turn comes.
     */
    fun bindMostVisibleVideo(target: VideoBindingTarget?) {
        scope.launch {
            restingTarget = target
            bindInternal(target.takeIf { mayPreview })
        }
    }

    /**
     * Toggle the mute / unmute state of the currently-bound card.
     * Called by the bound card's mute icon overlay. Idempotent if
     * the coordinator has no bound post (the icon should not be
     * visible in that case, but the action is a no-op for safety).
     *
     * Unmute path:
     * - Request `AUDIOFOCUS_GAIN_TRANSIENT`.
     * - If granted: register BECOMING_NOISY, set `volume = 1`,
     *   transition `isUnmuted = true`.
     * - If denied: leave state untouched.
     *
     * Mute path:
     * - Abandon focus, unregister BECOMING_NOISY, set `volume = 0`,
     *   transition `isUnmuted = false`.
     */
    fun toggleMute() {
        scope.launch { toggleMuteInternal() }
    }

    /**
     * Reacquire audio focus + resume the player after a `FocusLost`
     * interruption. Called by the bound card's "tap to resume"
     * overlay. No-op when `playbackHint != FocusLost`.
     */
    fun resume() {
        scope.launch { resumeInternal() }
    }

    /**
     * Tear down the coordinator. Called from
     * `DisposableEffect(Unit) { onDispose { ... } }` in `FeedScreen`.
     * Abandons focus (if held), unregisters the BECOMING_NOISY receiver
     * (if registered), cancels the bitrate unlock timer, detaches the
     * surface from the holder, and cancels the coordinator's coroutine
     * scope so no stray `bindMostVisibleVideo` from a recomposition
     * mid-exit can resurrect state. After release, all coordinator
     * entry points are no-ops.
     */
    fun release() {
        if (released) return
        released = true
        bitrateUnlockJob?.cancel()
        playerListenerAttachJob.cancel()
        mayPreviewJob.cancel()
        // Cancel coordinator's scope BEFORE the synchronous teardown
        // below so no queued bindInternal / toggleMuteInternal can race
        // with abandon / unregister.
        scope.cancel("FeedVideoPlayerCoordinator released")
        if (activeFocusRequest != null) {
            audioManager.abandonAudioFocusRequest(activeFocusRequest!!)
            activeFocusRequest = null
        }
        if (noisyReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        // NOTE: do NOT call sharedVideoPlayer.release() here. The
        // holder is process-scoped — feed exiting MainShell is not a
        // signal to tear down playback. The holder's idle-release
        // timer + the auth-state-cleared broadcaster (out of scope for
        // zak.2) own the holder's lifecycle. Feed just stops driving.
        // Only a coordinator with a bound card attached a surface; detaching
        // for one that never did would release another page's.
        if (_boundPostId.value != null) sharedVideoPlayer.detachSurface()
        windowPlayback.stopPreview(this)
        _boundPostId.value = null
        _isUnmuted.value = false
        _playbackHint.value = PlaybackHint.None
    }

    // ---------- internal serialized handlers --------------------------------

    private suspend fun bindInternal(target: VideoBindingTarget?) =
        mutex.withLock {
            if (released) return@withLock
            val current = _boundPostId.value
            if (target?.postId == current && target != null) {
                return@withLock
            }
            // Nothing bound here, so nothing to unbind (nubecita-m9eu). Each
            // feed page has its own coordinator over the one shared player: an
            // inactive page that composes beside a playing one (a resize into
            // or out of split screen) must not pause that page's video or drop
            // a surface it never attached.
            if (target == null && current == null) return@withLock
            // Cross-card transition (or unbind): drop the unmute state +
            // audio focus + NOISY receiver first per the "scroll-away
            // from an unmuted card auto-mutes" contract.
            //
            // The fullscreen player may have taken the player over by now: in
            // Android XR's Full Space the feed's panel empties once the video
            // is open. It plays on, with its sound. Or another feed, here or in
            // another window, has started its own preview.
            val isPreviewOurs = target != null || windowPlayback.stopPreview(this)
            val isPlayerOurs = isPreviewOurs && sharedVideoPlayer.mode.value == PlaybackMode.FeedPreview
            if (_isUnmuted.value) {
                releaseFocusAndUnregisterNoisy()
                if (isPlayerOurs) sharedVideoPlayer.player.value?.volume = 0f
                _isUnmuted.value = false
            }
            _playbackHint.value = PlaybackHint.None
            bitrateUnlockJob?.cancel()
            bitrateUnlockJob = null

            if (target == null) {
                // Unbind: pause + detach surface but DO NOT clear the
                // holder's bound URL. The same playlist stays prepared
                // so a future fullscreen tap (zak.4 / zak.5) can pick
                // up mid-playback via the instance-transfer payoff.
                if (isPlayerOurs) sharedVideoPlayer.player.value?.pause()
                sharedVideoPlayer.detachSurface()
                _boundPostId.value = null
                return@withLock
            }

            // Bind: ensure the holder is in FeedPreview mode (the
            // holder also pins volume=0 + handleAudioFocus=false; the
            // coordinator may later flip volume=1 for unmute via
            // direct player.volume mutation, leaving the holder's
            // mode at FeedPreview — see toggleMuteInternal).
            windowPlayback.startPreview(this)
            sharedVideoPlayer.setMode(PlaybackMode.FeedPreview)
            sharedVideoPlayer.bind(playlistUrl = target.playlistUrl, posterUrl = null)
            sharedVideoPlayer.attachSurface()
            _boundPostId.value = target.postId
            sharedVideoPlayer.play()
        }

    private suspend fun toggleMuteInternal() =
        mutex.withLock {
            if (released) return@withLock
            if (_boundPostId.value == null) return@withLock
            if (_isUnmuted.value) {
                releaseFocusAndUnregisterNoisy()
                sharedVideoPlayer.player.value?.volume = 0f
                _isUnmuted.value = false
            } else {
                val granted = requestAudioFocus()
                if (granted) {
                    registerNoisyReceiver()
                    sharedVideoPlayer.player.value?.volume = 1f
                    _isUnmuted.value = true
                    _playbackHint.value = PlaybackHint.None
                }
            }
        }

    private suspend fun resumeInternal() =
        mutex.withLock {
            if (released) return@withLock
            if (_playbackHint.value != PlaybackHint.FocusLost) return@withLock
            if (_boundPostId.value == null) {
                _playbackHint.value = PlaybackHint.None
                return@withLock
            }
            val granted = requestAudioFocus()
            if (granted) {
                registerNoisyReceiver()
                val p = sharedVideoPlayer.player.value
                if (p != null) {
                    p.volume = 1f
                    p.play()
                }
                _playbackHint.value = PlaybackHint.None
            }
        }

    private suspend fun handleFocusLostInternal() =
        mutex.withLock {
            if (released) return@withLock
            if (!_isUnmuted.value) return@withLock
            val p = sharedVideoPlayer.player.value
            if (p != null) {
                p.pause()
                p.volume = 0f
            }
            releaseFocusAndUnregisterNoisy()
            _playbackHint.value = PlaybackHint.FocusLost
        }

    /**
     * Hook called by [playbackStartedListener] when the bound video
     * actually begins rendering. Visibility-promoted to `internal`
     * so unit tests can call back here directly.
     */
    internal fun notifyPlaybackStarted() {
        scope.launch { onPlaybackStarted() }
    }

    private suspend fun onPlaybackStarted() =
        mutex.withLock {
            if (released) return@withLock
            val bindAtScheduling = _boundPostId.value ?: return@withLock
            if (bitrateUnlockJob?.isActive == true) return@withLock
            bitrateUnlockJob =
                scope.launch {
                    delay(SUSTAINED_PLAYBACK_BITRATE_UNLOCK_MS)
                    mutex.withLock {
                        if (released) return@withLock
                        if (_boundPostId.value != bindAtScheduling) return@withLock
                        val ts = sharedVideoPlayer.trackSelector ?: return@withLock
                        ts.setParameters(
                            ts.buildUponParameters().setForceLowestBitrate(false),
                        )
                        bitrateUnlockJob = null
                    }
                }
        }

    // ---------- audio-focus helpers (always called inside mutex) ------------

    private fun requestAudioFocus(): Boolean {
        if (activeFocusRequest != null) return true
        val request =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(systemAudioAttributes)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
        val result = audioManager.requestAudioFocus(request)
        return if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = request
            true
        } else {
            false
        }
    }

    private fun releaseFocusAndUnregisterNoisy() {
        activeFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        activeFocusRequest = null
        if (noisyReceiverRegistered) {
            runCatching { appContext.unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        // ContextCompat handles the API 33+ explicit-export-flag
        // requirement transparently. ACTION_AUDIO_BECOMING_NOISY is a
        // system protected broadcast and the receiver is process-local,
        // so RECEIVER_NOT_EXPORTED is the correct flag.
        ContextCompat.registerReceiver(
            appContext,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyReceiverRegistered = true
    }

    private fun CoroutineScope.cancel(message: String) {
        coroutineContext[Job]?.cancel(kotlinx.coroutines.CancellationException(message))
    }

    internal companion object {
        /**
         * Sustained-playback time before the HLS bitrate floor lifts.
         * Spec calls out 10 seconds (Decision 4 in design.md):
         * upgrades fire only for videos the user is genuinely
         * engaging with, not ones glanced-at-and-scrolled-past.
         */
        internal const val SUSTAINED_PLAYBACK_BITRATE_UNLOCK_MS: Long = 10_000L
    }
}

/**
 * Production factory that constructs a [FeedVideoPlayerCoordinator]
 * wired to the process-scoped [SharedVideoPlayer]. Kept out of the
 * coordinator's primary constructor so unit tests can inject relaxed
 * mocks.
 *
 * The [sharedVideoPlayer] is a Hilt-provided `@Singleton` — callers
 * obtain it from [FeedViewModel] and pass it in so this factory stays
 * a thin facade with no DI knowledge of its own.
 */
fun createFeedVideoPlayerCoordinator(
    context: Context,
    audioManager: AudioManager,
    sharedVideoPlayer: SharedVideoPlayer,
    windowPlayback: WindowPlayback,
): FeedVideoPlayerCoordinator =
    FeedVideoPlayerCoordinator(
        context = context,
        audioManager = audioManager,
        sharedVideoPlayer = sharedVideoPlayer,
        windowPlayback = windowPlayback,
    )
