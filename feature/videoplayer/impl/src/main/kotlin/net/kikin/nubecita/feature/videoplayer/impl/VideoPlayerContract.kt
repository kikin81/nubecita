package net.kikin.nubecita.feature.videoplayer.impl

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.sharing.PostShareIntent
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi

/**
 * MVI state for the fullscreen video player.
 *
 * Flat fields ([isMuted], [chromeVisible], [positionMs], [durationMs])
 * are independent and can change orthogonally. [loadStatus] is the
 * mutually-exclusive lifecycle sum per CLAUDE.md's MVI carve-out:
 * Idle / Resolving / Ready / Error.
 *
 * [posterUrl] carries the resolved post's video poster image so the
 * Content composable can render `NubecitaAsyncImage(posterUrl)` UNDER
 * the PlayerSurface — per the design's "surface composition rule"
 * that says PlayerSurface must layer over the poster so detach
 * transitions reveal the poster image, not a black flash.
 *
 * [altText] is the author-provided video description (parity with the
 * feed's PostCardVideoEmbed contentDescription). Forwarded to the
 * poster image's `contentDescription` so TalkBack announces the same
 * text when the screen first enters Ready before the surface attaches.
 */
@Immutable
internal data class VideoPlayerState(
    /** The post being watched: the one the route opened, until another is picked in the cinema layout. */
    val postUri: String = "",
    val loadStatus: VideoPlayerLoadStatus = VideoPlayerLoadStatus.Idle,
    val posterUrl: String? = null,
    val altText: String? = null,
    /**
     * `width / height` for the active video embed. Null while resolving;
     * populated when the resolver succeeds. The Content composable wraps
     * the poster + PlayerSurface in a `Modifier.aspectRatio(it)` Box so
     * a portrait clip on a portrait screen with mismatched ratio is
     * letterboxed instead of stretched.
     */
    val aspectRatio: Float? = null,
    /**
     * This video has a picture on the surface. Until then the surface may still hold the last one of the
     * video before, which has a shape of its own.
     */
    val hasPicture: Boolean = false,
    /**
     * False once another window of the app plays a video: the app has one player. The screen
     * shows the cover, and Play takes the player back.
     */
    val hasPlayer: Boolean = true,
    val isMuted: Boolean = false,
    val isPlaying: Boolean = false,
    /**
     * The clip has played to its end and stopped (the fullscreen player plays
     * once). The screen covers the frozen last frame with the poster and the
     * play / pause button becomes Replay (nubecita-96l4.2.7).
     */
    val hasEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val chromeVisible: Boolean = true,
    val isCommentsOpen: Boolean = false,
    /**
     * The resolved post's social metadata (nubecita-6rdb.2). Null until
     * the post resolves; populated together when [loadStatus] reaches
     * [VideoPlayerLoadStatus.Ready]. These come from the same `PostUi`
     * the feed/post-detail render, so the author chip + action group
     * (later tasks) read identical data and the optimistic interaction
     * cache stays consistent across surfaces.
     */
    val author: AuthorUi? = null,
    val stats: PostStatsUi? = null,
    val viewer: ViewerStateUi? = null,
    val text: String = "",
    /**
     * The cinema layout's other videos (Android XR Full Space), without the one being watched. With a
     * queue ([hasQueue]) those that come after it, in order.
     */
    val moreVideos: ImmutableList<PostUi> = persistentListOf(),
    /** Whether the video was opened from a feed of videos, which the cinema layout goes on with. */
    val hasQueue: Boolean = false,
    val hasPreviousVideo: Boolean = false,
    /** Whether the cinema layout's screen is curved. Remembered. */
    val isScreenCurved: Boolean = false,
) : UiState

/**
 * Mutually-exclusive load lifecycle for the fullscreen surface.
 *
 * - [Idle]: VM constructed but no resolution attempted yet (rarely
 *   observed; the VM immediately moves to Resolving on init).
 * - [Resolving]: resolving the post URI to a playlist URL (cached
 *   EmbedUi.Video preferred, getPosts fallback) and binding the holder.
 * - [Ready]: holder is bound to the right URL + setMode(Fullscreen)
 *   succeeded. PlayerSurface renders against `holder.player`.
 * - [Error]: resolution failed OR playback error surfaced via the
 *   holder's playbackError flow. The screen shows a centered error
 *   layout with a Retry button.
 */
internal sealed interface VideoPlayerLoadStatus {
    @Immutable data object Idle : VideoPlayerLoadStatus

    @Immutable data object Resolving : VideoPlayerLoadStatus

    @Immutable data object Ready : VideoPlayerLoadStatus

    @Immutable
    data class Error(
        val error: VideoPlayerError,
    ) : VideoPlayerLoadStatus
}

internal sealed interface VideoPlayerEvent : UiEvent {
    data object PlayPauseClicked : VideoPlayerEvent

    /** Seek back 10s, clamped to the start of the clip. */
    data object SkipBack : VideoPlayerEvent

    /** Seek forward 10s, clamped to the clip duration. */
    data object SkipForward : VideoPlayerEvent

    data object MuteClicked : VideoPlayerEvent

    data class SeekTo(
        val positionMs: Long,
    ) : VideoPlayerEvent

    data object ToggleChrome : VideoPlayerEvent

    /**
     * A hardware playback key (Space, K, J, L, the arrows, M, the media keys).
     * Drives the same code as the matching on-screen button and shows the
     * controls, as a tap does.
     */
    data class MediaKey(
        val action: MediaKeyAction,
    ) : VideoPlayerEvent

    /**
     * Any other hardware key press (isChromeActivityKey): the keyboard's tap.
     * Shows the controls and restarts their fade.
     */
    data object KeyboardActivity : VideoPlayerEvent

    /**
     * Whether one of the controls holds keyboard focus. While it does, the
     * controls do not fade: fading would take the focused control away.
     */
    data class ChromeKeyboardFocusChanged(
        val hasFocus: Boolean,
    ) : VideoPlayerEvent

    data object BackClicked : VideoPlayerEvent

    data object RetryClicked : VideoPlayerEvent

    /**
     * The comment action was tapped: open the comments, or close them when they
     * are open. Closing by the button only happens beside the video (600dp and
     * wider); the bottom sheet covers the button.
     */
    data object CommentsClicked : VideoPlayerEvent

    data object DismissComments : VideoPlayerEvent

    data object LikeClicked : VideoPlayerEvent

    data object RepostClicked : VideoPlayerEvent

    /**
     * The cinema layout (Android XR Full Space) was opened or closed. The controls don't fade in it:
     * the panes come and go with them, and one of them is being read. A tap on the video hides them.
     */
    data class CinemaShown(
        val isShown: Boolean,
    ) : VideoPlayerEvent

    /** Watch [post], one of [VideoPlayerState.moreVideos], in place of the current video. */
    data class MoreVideoClicked(
        val post: PostUi,
    ) : VideoPlayerEvent

    /** The next and the previous video of the queue. Without one, or at its end, nothing happens. */
    data object NextVideoClicked : VideoPlayerEvent

    data object PreviousVideoClicked : VideoPlayerEvent

    /** The end of [VideoPlayerState.moreVideos] is in sight. */
    data object MoreVideosEndReached : VideoPlayerEvent

    data object BookmarkClicked : VideoPlayerEvent

    data object ShareClicked : VideoPlayerEvent

    data object CurvedScreenClicked : VideoPlayerEvent
}

internal sealed interface VideoPlayerEffect : UiEffect {
    /** Pop the fullscreen route off the back stack. */
    data object NavigateBack : VideoPlayerEffect

    /** Open the system share sheet. */
    data class SharePost(
        val intent: PostShareIntent,
    ) : VideoPlayerEffect

    /** A guest tapped like, repost or bookmark: ask for sign-in instead of writing. */
    data class RequireSignIn(
        val action: PendingAction,
        val trigger: SignInTrigger,
    ) : VideoPlayerEffect
}
