package net.kikin.nubecita.core.video

import dagger.hilt.android.scopes.ActivityRetainedScoped
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which app window plays a video. The app can run in several windows but plays one video at a
 * time: previews in the window used last, or the video someone opened, in whichever window.
 * Reached through each window's [WindowPlayback]. Main thread only.
 */
@Singleton
public class VideoWindows
    @Inject
    constructor() {
        internal data class State(
            /** Visible windows, the one used last at the end. */
            val visible: List<WindowPlayback> = emptyList(),
            /** The window whose opened video has the player. Null while only previews play. */
            val owner: WindowPlayback? = null,
        )

        internal val state = MutableStateFlow(State())

        /** The feed whose preview was started last. */
        internal var preview: Any? = null
    }

/** A screen that plays a video someone opened, as opposed to a feed's preview. */
public interface OpenedVideo {
    /** Its window is no longer visible. */
    public fun pause()

    /** Plays on, for a control outside the screen. Takes the player back if it is gone. */
    public fun resume()
}

/** One app window's part in [VideoWindows]. The window reports itself; its video screens ask. */
@ActivityRetainedScoped
public class WindowPlayback
    @Inject
    constructor(
        private val windows: VideoWindows,
    ) {
        /** The screens of this window with a video someone opened, the newest last. */
        private val screens = mutableListOf<OpenedVideo>()

        /**
         * Whether feeds here may play their previews: in the window used last, unless a visible
         * window plays a video someone opened. True for a host that reports no window.
         *
         * A video opened in this window leaves the answer as it was: a feed that plays goes on
         * until the video's screen covers it, and one that was held back stays so, or it would
         * take the picture from that screen.
         */
        public val mayPreview: Flow<Boolean> =
            windows.state
                .runningFold(true) { mayPreview, (visible, owner) ->
                    val isUsedLast = visible.isEmpty() || visible.last() === this
                    val isPlayerFree = if (owner === this) mayPreview else owner == null || owner !in visible
                    isUsedLast && isPlayerFree
                }
                // The value the fold starts from.
                .drop(1)
                .distinctUntilChanged()

        /** Whether the player is this window's to drive, for the video opened here. */
        public val hasPlayer: Flow<Boolean> = windows.state.map { it.owner === this }.distinctUntilChanged()

        public val hasPlayerNow: Boolean get() = windows.state.value.owner === this

        /** The window became visible. */
        public fun onStart() {
            windows.state.update { if (this in it.visible) it else it.copy(visible = listOf(this) + it.visible) }
        }

        /** The person is using this window now. */
        public fun onActive() {
            windows.state.update { it.copy(visible = it.visible - this + this) }
        }

        /** The window is no longer visible. A video opened in it pauses. */
        public fun onStop() {
            if (hasPlayerNow) screens.lastOrNull()?.pause()
            windows.state.update { it.copy(visible = it.visible - this) }
        }

        /**
         * [screen] plays its video: the player is this window's until [release], or until
         * another window plays something.
         */
        public fun take(screen: OpenedVideo) {
            screens -= screen
            screens += screen
            windows.state.update { it.copy(owner = this) }
        }

        /** [screen] is closed. */
        public fun release(screen: OpenedVideo) {
            screens -= screen
            if (screens.isEmpty()) windows.state.update { if (it.owner === this) it.copy(owner = null) else it }
        }

        /** Plays the video opened in this window, for a control outside its screen. */
        public fun resume() {
            screens.lastOrNull()?.resume()
        }

        /** [feed] starts a preview. A hidden window's opened video gives up the player for it. */
        public fun startPreview(feed: Any) {
            windows.preview = feed
            windows.state.update { if (it.owner === this) it else it.copy(owner = null) }
        }

        /** [feed] stops its preview. False when another feed has started one since, whose player this now is. */
        public fun stopPreview(feed: Any): Boolean {
            if (windows.preview !== feed) return false
            windows.preview = null
            return true
        }
    }
