package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.paneKeyboardAnchor
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.WorkspacePanel
import net.kikin.nubecita.designsystem.spatial.WorkspaceToolbar
import net.kikin.nubecita.designsystem.spatial.rememberSpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.workspacePanelKeys

/** Where the post behind the photo is described. */
internal enum class PostDetailsPlacement {
    /** Over the photo, coming and going with the other controls. */
    OverPhoto,

    /** Below the panel, in Android XR Full Space. */
    BelowPanel,

    Hidden,
}

/**
 * Below the panel is also where the shell has its navigation bar. The shell is on screen until the
 * viewer has opened, and again as soon as it starts to close, so the details wait for it to go.
 */
internal fun postDetailsPlacement(
    floatsBelow: Boolean,
    isTransitionRunning: Boolean,
): PostDetailsPlacement =
    when {
        !floatsBelow -> PostDetailsPlacement.OverPhoto
        isTransitionRunning -> PostDetailsPlacement.Hidden
        else -> PostDetailsPlacement.BelowPanel
    }

/**
 * The window below the photo's panel. With a hardware keyboard, keys that arrive in it still turn the
 * page and close the viewer, and F6 moves them to the details and back.
 */
@Stable
internal class DetailsWindow(
    private val panels: SpatialWorkspaceState,
    hasHardwareKeyboard: Boolean,
) {
    private val anchors = if (hasHardwareKeyboard) KeyboardFocusAnchors() else null

    /** For the root of the photo's panel, before its own key handlers. */
    val photoKeys: Modifier = if (anchors == null) Modifier else Modifier.workspacePanelKeys(panels, WorkspacePanel.Main, anchors)

    /**
     * For the same root, after its own key handlers: focus is parked here while the details have the keys.
     * Not one of the [anchors]: it attaches after the pages when the content moves, and would win from them.
     */
    val photoFocusParking: Modifier = if (anchors == null) Modifier else Modifier.focusable()

    /**
     * For each page. Lost focus comes back to the photo on screen, not to the root, where the arrows do
     * nothing. It is lost each time the viewer opens: the panel grows past the compact width, and the
     * comments scaffold moves its content to another layout.
     */
    fun pageFocusAnchor(isOnScreen: () -> Boolean): Modifier = Modifier.paneKeyboardAnchor(anchors, isOnScreen)

    @Composable
    fun Below(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalKeyboardFocusAnchors provides anchors) {
            WorkspaceToolbar(panels, cornerRadius = PostDetailsCardCornerRadius, content = content)
        }
    }
}

@Composable
internal fun rememberDetailsWindow(hasHardwareKeyboard: Boolean): DetailsWindow {
    val panels = rememberSpatialWorkspaceState(onShortcut = { false })
    return remember(panels, hasHardwareKeyboard) { DetailsWindow(panels, hasHardwareKeyboard) }
}
