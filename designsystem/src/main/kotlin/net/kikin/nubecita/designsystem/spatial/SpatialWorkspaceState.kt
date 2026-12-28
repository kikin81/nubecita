package net.kikin.nubecita.designsystem.spatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp

/**
 * What the Full Space workspace keeps while its panels come and go: the size the wearer gave the
 * list panel (the SDK does not store it) and which panel hardware keys are for.
 *
 * Hold it above the navigation display, so that it outlives a trip to Home Space.
 */
@Stable
class SpatialWorkspaceState internal constructor(
    listPanelSize: DpSize = SpatialWorkspaceDefaults.ListPanelSize,
) {
    internal var listPanelSize: DpSize by mutableStateOf(listPanelSize)
        private set

    internal val keys = WorkspaceKeyRouter()

    /** How many there are: when one screen replaces another, the new toolbar comes before the old one goes. */
    internal var toolbars: Int by mutableIntStateOf(0)

    /** Whether a [WorkspaceToolbar] is below the main panel, in the navigation bar's place. */
    val isToolbarShown: Boolean get() = toolbars > 0

    /** The app-wide shortcuts, for the panels other than the main one. See [rememberSpatialWorkspaceState]. */
    internal var onShortcut: (KeyEvent) -> Boolean = { false }

    /**
     * Hardware keys are for the main panel from now on. For a screen that opens to be typed in: a post
     * opened with a pointer leaves the keys with the list.
     */
    fun giveKeysToMainPanel() = keys.activate(WorkspacePanel.Main)

    internal fun resizeListPanel(
        requested: DpSize,
        maxWidth: Dp,
    ) {
        listPanelSize = resizedListPanel(requested, maxWidth)
    }

    internal companion object {
        val Saver =
            Saver<SpatialWorkspaceState, List<Float>>(
                save = { listOf(it.listPanelSize.width.value, it.listPanelSize.height.value) },
                restore = { (width, height) -> SpatialWorkspaceState(DpSize(width.dp, height.dp)) },
            )
    }
}

/**
 * The state for [SpatialWorkspace].
 *
 * @param onShortcut handles the app-wide shortcuts and returns true for the keys it used. The main
 *   panel's window has them already; every other panel is a window of its own and gets them here.
 */
@Composable
fun rememberSpatialWorkspaceState(onShortcut: (KeyEvent) -> Boolean): SpatialWorkspaceState {
    val currentOnShortcut by rememberUpdatedState(onShortcut)
    return rememberSaveable(saver = SpatialWorkspaceState.Saver) { SpatialWorkspaceState() }
        .apply { this.onShortcut = { currentOnShortcut(it) } }
}

/** [requested] kept between the smallest and the largest list panel that were comfortable. */
internal fun resizedListPanel(
    requested: DpSize,
    maxWidth: Dp = SpatialWorkspaceDefaults.ListPanelMaxSize.width,
): DpSize =
    DpSize(
        width = requested.width.coerceIn(SpatialWorkspaceDefaults.ListPanelMinSize.width, maxWidth),
        height = requested.height.coerceIn(SpatialWorkspaceDefaults.ListPanelMinSize.height, SpatialWorkspaceDefaults.ListPanelMaxSize.height),
    )
