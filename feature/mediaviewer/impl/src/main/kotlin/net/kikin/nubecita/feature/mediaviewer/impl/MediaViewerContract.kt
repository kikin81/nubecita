package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.ImmutableList
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute

/**
 * One frame's worth of UI state for the fullscreen image viewer.
 *
 * `loadStatus` is a sealed sum (`Loading` / `Loaded` / `Error`) per the
 * "mutually-exclusive view modes" carve-out in CLAUDE.md — these phases
 * cannot coexist, and the per-`Loaded` fields (`currentIndex`,
 * `isChromeVisible`, `isAltSheetOpen`) only make sense once images are
 * resolved.
 */
@Immutable
internal data class MediaViewerState(
    val loadStatus: MediaViewerLoadStatus = MediaViewerLoadStatus.Loading,
) : UiState

internal sealed interface MediaViewerLoadStatus {
    /** Initial post fetch in flight. */
    @Immutable
    data object Loading : MediaViewerLoadStatus

    /**
     * Post resolved with a non-empty image set. All viewer-active state
     * lives in this variant.
     *
     * - [currentIndex] tracks the active page (driven by
     *   `HorizontalPager.currentPage` via [MediaViewerEvent.OnPageChanged]).
     * - [isChromeVisible] toggles via [MediaViewerEvent.OnTapImage] and
     *   the auto-fade timer; resets to `true` on every page change.
     * - [isAltSheetOpen] is the alt-text bottom-sheet visibility flag,
     *   gated by the current image's alt text being non-null.
     * - [canSave] mirrors `ImageSaver.isSupported`. It is constant for the
     *   life of the process, but lives here so no composable performs its own
     *   `Build.VERSION` check — the save affordance is omitted entirely when
     *   this is false, rather than shown disabled.
     * - [post] is the post the images belong to, kept current with the app's
     *   like, repost and bookmark state.
     * - [isCommentsOpen] is the comments sheet's visibility. The controls stay
     *   up under it: the auto-fade and tap-to-toggle are suspended.
     * - [isRepostSheetOpen] lives here rather than in the overlay because the
     *   overlay fades: a sheet inside it would be torn down by the auto-fade,
     *   losing the choice the reader was making.
     * - [chromeInteractions] counts actions taken in the overlay. The screen
     *   keys its auto-fade timer on it, so acting restarts the wait.
     * - [isLeavingForRoute] means the viewer is closing to open another route,
     *   so the image must not fly back to a card that is about to be covered.
     * - [isSaving] guards a double-tap from starting a second write and
     *   drives the in-flight indicator. While it is true the chrome auto-fade
     *   is suspended: the indicator lives in the chrome, so fading on
     *   schedule would hide the very progress the user is waiting on.
     */
    @Immutable
    data class Loaded(
        val post: PostUi,
        val images: ImmutableList<ImageUi>,
        val currentIndex: Int,
        val isChromeVisible: Boolean,
        val isAltSheetOpen: Boolean,
        val canSave: Boolean = false,
        val isSaving: Boolean = false,
        val isCommentsOpen: Boolean = false,
        val isRepostSheetOpen: Boolean = false,
        val chromeInteractions: Int = 0,
        val isLeavingForRoute: Boolean = false,
    ) : MediaViewerLoadStatus

    /**
     * Sticky failure. The screen renders an error layout with a retry
     * button — dismiss is still available via close button or back press.
     */
    @Immutable
    data class Error(
        val error: MediaViewerError,
    ) : MediaViewerLoadStatus
}

/**
 * UI-resolvable error categories. Mirrors `:feature:postdetail:impl`'s
 * `PostDetailError` shape — the screen maps each variant to a
 * `stringResource` so the VM stays Android-resource-free.
 */
internal sealed interface MediaViewerError {
    /** Underlying network or transport failure. */
    @Immutable
    data object Network : MediaViewerError

    /** No authenticated session. */
    @Immutable
    data object Unauthenticated : MediaViewerError

    /** Post is gone or returned an empty `posts` list from `getPosts`. */
    @Immutable
    data object NotFound : MediaViewerError

    /**
     * Post resolved but its embed is not an `EmbedUi.ImageContainerEmbed`
     * (Images or Gallery; defensive — viewer was opened on a video /
     * external / record post via some out-of-band path). Renders
     * "This post has no images".
     */
    @Immutable
    data object NoImages : MediaViewerError

    /** Anything else (5xx, decode failure, unexpected throwable). */
    @Immutable
    data class Unknown(
        val cause: String?,
    ) : MediaViewerError
}

internal sealed interface MediaViewerEvent : UiEvent {
    /** First page-fetch attempt. Idempotent — repeated `Load` is a no-op. */
    data object Load : MediaViewerEvent

    /** Re-run the fetch after a [MediaViewerLoadStatus.Error]. */
    data object Retry : MediaViewerEvent

    /** Pager moved to a new page; updates state.currentIndex and resets chrome timer. */
    data class OnPageChanged(
        val index: Int,
    ) : MediaViewerEvent

    /** Single-tap on the image; toggles chrome visibility. */
    data object OnTapImage : MediaViewerEvent

    /** Tap on the `ALT` badge; opens the alt-text bottom sheet. */
    data object OnAltBadgeClick : MediaViewerEvent

    /** Bottom-sheet dismiss (tap-outside / scrim / back press while sheet is open). */
    data object OnAltSheetDismiss : MediaViewerEvent

    /** Auto-fade timer fired; chrome should hide. No-op if already hidden. */
    data object OnChromeAutoFadeTimeout : MediaViewerEvent

    /** Close button, swipe-down past threshold, or back press; dispatches [MediaViewerEffect.Dismiss]. */
    data object OnDismissRequest : MediaViewerEvent

    /**
     * Save the image on the current page to the device gallery. A no-op while
     * a save is already in flight, so a double-tap writes one file.
     */
    data object OnSaveClick : MediaViewerEvent

    /**
     * Tap on the reply action; opens the comments, or closes them when they are
     * open. Closing by the action only happens beside the photo (600dp and
     * wider); the bottom sheet covers the action.
     */
    data object OnCommentsClick : MediaViewerEvent

    /** The comments sheet was dragged or tapped away. */
    data object OnCommentsDismiss : MediaViewerEvent

    /** Tap on the repost action; opens the repost sheet. */
    data object OnRepostClick : MediaViewerEvent

    /** The repost sheet closed. */
    data object OnRepostDismiss : MediaViewerEvent

    /** An action in the overlay was used; restarts the auto-fade wait. */
    data object OnChromeInteraction : MediaViewerEvent

    /**
     * A hardware key was pressed in the viewer: the keyboard's tap. Shows the
     * controls if they had faded and restarts the auto-fade wait.
     */
    data object OnKeyboardActivity : MediaViewerEvent

    /** A row in the comments sheet asked for a route inside `MainShell`. */
    data class OnOpenInMainShell(
        val route: NavKey,
    ) : MediaViewerEvent

    /** The photo moves to a window of its own, and the viewer in this one closes. */
    data object OnOpenInNewWindowClick : MediaViewerEvent

    /** Tap on the author in the post details overlay. */
    data object OnAuthorClick : MediaViewerEvent

    /** Tap on the caption in the post details overlay. */
    data object OnCaptionClick : MediaViewerEvent
}

/**
 * Result of a save attempt, as a type rather than a message.
 *
 * The VM stays free of Android resources (see [MediaViewerError]'s note), so
 * the screen maps each variant to a `stringResource`. The two failure
 * variants are kept apart because they call for different user action:
 * [RetrievalFailed] is worth retrying, [StorageFailed] usually is not.
 */
internal sealed interface MediaViewerSaveOutcome {
    /** The image is in the device gallery. */
    data object Saved : MediaViewerSaveOutcome

    /** The image bytes could not be obtained — cache miss plus a failed fetch. */
    data object RetrievalFailed : MediaViewerSaveOutcome

    /** The bytes were obtained but the gallery write failed. */
    data object StorageFailed : MediaViewerSaveOutcome
}

internal sealed interface MediaViewerEffect : UiEffect {
    /**
     * Pop the viewer. The screen's effect collector translates this to
     * `LocalAppNavigator.current.goBack()` on the outer `Navigator` —
     * the viewer is hosted on the outer `NavDisplay` (`@OuterShell`-qualified
     * entry in `MediaViewerNavigationModule`) so popping returns to `Main`,
     * which preserves `MainShell`'s inner back stack including the
     * post-detail screen the user opened the viewer from.
     */
    @Immutable
    data object Dismiss : MediaViewerEffect

    /**
     * Close the viewer and open [route] in `MainShell`. Its routes aren't on
     * the outer stack the viewer lives on, so a plain push can't reach them.
     */
    @Immutable
    data class OpenInMainShell(
        val route: NavKey,
    ) : MediaViewerEffect

    /** Open [route] in a new window and close the viewer in this one. */
    @Immutable
    data class MoveToNewWindow(
        val route: MediaViewerRoute,
    ) : MediaViewerEffect

    /**
     * A save attempt finished. Carries the outcome as a type; the screen
     * chooses the wording and shows the snackbar.
     */
    @Immutable
    data class ShowSaveOutcome(
        val outcome: MediaViewerSaveOutcome,
    ) : MediaViewerEffect
}
