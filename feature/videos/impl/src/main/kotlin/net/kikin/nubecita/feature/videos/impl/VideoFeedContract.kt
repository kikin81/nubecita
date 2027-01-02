package net.kikin.nubecita.feature.videos.impl

import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.ImmutableList
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.video.playback.VideoSource
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostUi

/** One item in the vertical video feed: the [source] to play + its [post] for chrome. */
data class VideoFeedItem(
    val post: PostUi,
    val source: VideoSource,
) {
    /** Poster frame for this clip, if the embed declared one. */
    val posterUrl: String? get() = (post.embed as? EmbedUi.Video)?.posterUrl

    /** Declared frame ratio, available before any decode. Falls back to portrait. */
    val aspectRatio: Float get() = (post.embed as? EmbedUi.Video)?.aspectRatio ?: DEFAULT_VIDEO_ASPECT_RATIO
}

/**
 * Fallback frame ratio (portrait, the common case) used whenever a real ratio isn't
 * yet known — before decode, and before any [VideoFeedItem] is available at all.
 * Single source of truth so the feed's surface/poster never disagree mid-fallback.
 */
internal const val DEFAULT_VIDEO_ASPECT_RATIO = 9f / 16f

/** Mutually-exclusive load lifecycle of the vertical video feed. */
sealed interface VideoFeedStatus {
    data object Loading : VideoFeedStatus

    data class Content(
        val items: ImmutableList<VideoFeedItem>,
    ) : VideoFeedStatus

    data object Error : VideoFeedStatus

    /**
     * A guest opened the trending feed (`thevids`), which needs a viewer: the
     * public AppView answers 401 `AuthRequired`. No request is made; signing
     * in loads the feed.
     */
    data object SignInRequired : VideoFeedStatus
}

data class VideoFeedState(
    val status: VideoFeedStatus = VideoFeedStatus.Loading,
    val activeIndex: Int = 0,
    val isMuted: Boolean = false,
    val isPaused: Boolean = false,
    val isCommentsOpen: Boolean = false,
    val activeCommentsPost: PostUi? = null,
    val isAutoAdvanceSuspended: Boolean = false,
) : UiState

sealed interface VideoFeedEvent : UiEvent {
    /** The visible page settled on [index]. */
    data class ActiveIndexChanged(
        val index: Int,
    ) : VideoFeedEvent

    data object ToggleMute : VideoFeedEvent

    /** The page was single-tapped — toggle playback of the active clip. */
    data object TogglePlayPause : VideoFeedEvent

    /**
     * A hardware playback key (Space, K, J, L, the arrows, M, the media keys)
     * for the active clip: play / pause as a tap does, seek by the fullscreen
     * player's skip step, mute as the mute button does.
     */
    data class MediaKey(
        val action: MediaKeyAction,
    ) : VideoFeedEvent

    /**
     * The page was double-tapped. Always an affirmative like, never a toggle: a
     * mistimed second tap must not silently undo an existing like.
     */
    data class DoubleTapLike(
        val post: PostUi,
    ) : VideoFeedEvent

    data object Retry : VideoFeedEvent

    /** The author's avatar or display name was tapped — open their profile. */
    data class AuthorTapped(
        val post: PostUi,
    ) : VideoFeedEvent

    /** The post itself was tapped (e.g. the reply affordance) — open the thread. */
    data class PostTapped(
        val post: PostUi,
    ) : VideoFeedEvent

    /**
     * The comment action of [post] was tapped: open its comments, or close them
     * when they are the ones open. Closing by the button only happens beside the
     * video (600dp and wider); the bottom sheet covers the button.
     */
    data class ToggleComments(
        val post: PostUi,
    ) : VideoFeedEvent

    /** Dismiss the comments sheet. */
    data object DismissComments : VideoFeedEvent

    /**
     * Advance to the next video item in the feed when current video completes.
     * Suspended (no-op) when comments sheet is open or [isAutoAdvanceSuspended] is true.
     */
    data object AutoAdvance : VideoFeedEvent
}

/**
 * Screen-specific effects only.
 *
 * Interaction side-effects (share sheet, clipboard, error snackbars, and
 * composer / report / block navigation) are deliberately NOT routed here: the
 * shared `rememberPostInteractions` helper observes `handler.interactionEffects`
 * directly, per the sanctioned delegation contract in CLAUDE.md. Forwarding them
 * onto this channel would double-handle every effect.
 */
sealed interface VideoFeedEffect : UiEffect {
    /**
     * Push a sub-route onto the MainShell back stack. The *screen* performs the
     * push via `LocalMainShellNavState` — a ViewModel can't reach a
     * CompositionLocal, which is exactly why this is an effect.
     */
    data class NavigateTo(
        val target: NavKey,
    ) : VideoFeedEffect
}
