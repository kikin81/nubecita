package net.kikin.nubecita.designsystem.spatial

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * The Full Space workspace whose main panel this content fills, or `null` anywhere else: outside Full
 * Space, in the other panels, and in a dialog or sheet over the workspace.
 *
 * A screen that finds one may float its toolbar below the panel with [WorkspaceToolbar]. This is the
 * check to make, and not [SpatialSessionEnvironment.isSpatialUiEnabled]: in Full Space the same screen
 * can also be in a plain Compose `Dialog`, where an Orbiter crashes.
 */
val LocalSpatialWorkspace = staticCompositionLocalOf<SpatialWorkspaceState?> { null }

/**
 * Floats [content], the toolbar of the screen in the main panel, just below that panel. It takes the
 * navigation bar's place while it is shown, as a full-screen route's own controls do on a phone, so
 * the two never overlap.
 *
 * It is a window of its own. Hardware keys reach the screen while the pointer was last used here, and
 * F6 moves them to the toolbar and back.
 *
 * The content brings its own background. For a see-through display that is one of the lighter surfaces:
 * `surfaceContainerHigh` or above.
 *
 * @param visible false keeps the place empty, without the navigation bar: for while the on-screen
 *   keyboard is up, which opens in the same place and would cover the toolbar.
 * @param workspace from [LocalSpatialWorkspace], or the screen's own if it fills the space by itself.
 */
@Composable
fun WorkspaceToolbar(
    workspace: SpatialWorkspaceState,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    content: @Composable () -> Unit,
) {
    DisposableEffect(workspace) {
        workspace.toolbars++
        onDispose { workspace.toolbars-- }
    }
    if (!visible) return
    NubecitaOrbiter(edge = OrbiterEdge.Bottom, cornerRadius = cornerRadius) {
        WorkspaceSideWindow(workspace, WorkspacePanel.BottomBar) { keys ->
            Box(modifier = modifier.then(keys)) { content() }
        }
    }
}
