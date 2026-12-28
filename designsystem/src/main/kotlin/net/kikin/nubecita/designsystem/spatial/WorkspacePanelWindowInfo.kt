package net.kikin.nubecita.designsystem.spatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo

/**
 * The [WindowInfo] for the content of [panel]. The panel with the keys counts as focused even when
 * the system has focused another window of the workspace. Content that waits for its window, such as
 * the composer before it focuses its text field, would otherwise wait for good: code can't move the
 * system's focus from one panel to another.
 */
@Composable
fun rememberWorkspacePanelWindowInfo(
    state: SpatialWorkspaceState,
    panel: WorkspacePanel,
): WindowInfo {
    val window = LocalWindowInfo.current
    return remember(window, state, panel) { WorkspacePanelWindowInfo(window, state.keys, panel) }
}

@Stable
internal class WorkspacePanelWindowInfo(
    val window: WindowInfo,
    private val router: WorkspaceKeyRouter,
    private val panel: WorkspacePanel,
) : WindowInfo by window {
    override val isWindowFocused: Boolean
        get() = window.isWindowFocused || router.isFocused(panel)
}
