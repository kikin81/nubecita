package net.kikin.nubecita.designsystem.spatial

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialCurvedRow
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.draw.scale
import androidx.xr.compose.subspace.layout.ResizePolicy
import androidx.xr.compose.subspace.layout.SpatialArrangement
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.resizable
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.unit.DpVolumeSize
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack
import net.kikin.nubecita.core.common.navigation.LocalSharedTransitionScope
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor

/**
 * The Full Space workspace: [listPanel] in a panel of its own, on a gentle curve beside the app's
 * main panel, which keeps showing the app's window with [mainPanel] in it.
 *
 * Only for Full Space ([SpatialSessionEnvironment.isSpatialUiEnabled]). While this is composed the
 * main panel has the workspace's size; when it leaves, the panel gets its Home Space size back.
 *
 * [listPanel] is a different window from the rest of the app. `rememberSaveable` and ViewModels
 * follow content moved into it, plain `remember` does not. A dialog, sheet or expanded search
 * opened from it is drawn over the main panel: such windows belong to the activity.
 *
 * @param mainContentKey identifies what is open in the main panel, `null` for a placeholder. With a
 *   hardware keyboard, keys go to what was opened with it, and back to where it was opened from when
 *   it closes.
 * @param listContentKey identifies the list, so that keys go to a new list and not to the companion.
 * @param companionPanel a third panel on the other side of the main one and a little behind it, or
 *   `null` for none. Only where [canShowCompanionPanel] says so. A separate window like [listPanel].
 */
@Composable
fun SpatialWorkspace(
    state: SpatialWorkspaceState,
    mainContentKey: Any?,
    listContentKey: Any,
    listPanel: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    companionPanel: (@Composable () -> Unit)? = null,
    mainPanel: @Composable () -> Unit,
) {
    KeysFollowMainContent(state, mainContentKey, listContentKey)
    val session = LocalSession.current
    if (session != null) {
        val dpPerMeter = session.dpPerMeter()
        val metrics = remember(dpPerMeter) { spatialWorkspaceMetrics(dpPerMeter) }
        val listPanelMaxWidth = maxListPanelWidth(dpPerMeter, hasCompanion = companionPanel != null)
        // Subspace gives the main panel back when it leaves, but only if its lifecycle owner is not
        // destroyed: it takes the owner for the activity. In a navigation entry it is the entry,
        // destroyed on the way out, and the next full-screen route would have no window to show in.
        val contentLifecycleOwner = LocalLifecycleOwner.current
        val activityLifecycleOwner = LocalActivity.current as? LifecycleOwner ?: contentLifecycleOwner
        val density = LocalDensity.current
        val resizePolicy =
            remember(state, density, listPanelMaxWidth) {
                // Not the system's own policy: it resizes the panel without telling the row, which
                // would leave the main panel where it is, under the list.
                ResizePolicy.custom { event ->
                    val requested = with(density) { DpSize(event.size.width.toDp(), event.size.height.toDp()) }
                    state.resizeListPanel(requested, listPanelMaxWidth)
                }
            }
        CompositionLocalProvider(LocalLifecycleOwner provides activityLifecycleOwner) {
            Subspace {
                SpatialCurvedRow(
                    modifier = SubspaceModifier.scale(metrics.scale),
                    curveRadius = metrics.curveRadius,
                    horizontalArrangement = SpatialArrangement.spacedBy(SpatialWorkspaceDefaults.PanelGap),
                ) {
                    SidePanel(
                        state,
                        WorkspacePanel.List,
                        contentLifecycleOwner,
                        SubspaceModifier
                            .width(state.listPanelSize.width.coerceAtMost(listPanelMaxWidth))
                            .height(state.listPanelSize.height)
                            .resizable(
                                minimumSize = SpatialWorkspaceDefaults.ListPanelMinSize.toVolume(),
                                maximumSize = SpatialWorkspaceDefaults.ListPanelMaxSize.copy(width = listPanelMaxWidth).toVolume(),
                                resizePolicy = resizePolicy,
                            ),
                        listPanel,
                    )
                    SpatialMainPanel(
                        SubspaceModifier
                            .width(SpatialWorkspaceDefaults.MainPanelSize.width)
                            .height(SpatialWorkspaceDefaults.MainPanelSize.height),
                    )
                    if (companionPanel != null) {
                        SidePanel(
                            state,
                            WorkspacePanel.Companion,
                            contentLifecycleOwner,
                            SubspaceModifier
                                .offset(z = -metrics.companionSetback)
                                .width(SpatialWorkspaceDefaults.CompanionPanelSize.width)
                                .height(SpatialWorkspaceDefaults.CompanionPanelSize.height),
                            companionPanel,
                        )
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalSpatialWorkspace provides state.takeIf { session != null }) {
        Box(modifier = modifier.fillMaxSize()) { mainPanel() }
    }
}

@Composable
@SubspaceComposable
private fun SidePanel(
    state: SpatialWorkspaceState,
    panel: WorkspacePanel,
    contentLifecycleOwner: LifecycleOwner,
    modifier: SubspaceModifier,
    content: @Composable () -> Unit,
) {
    // A SpatialPanel that leaves disposes its content while its window still exists. The window's
    // next layout composes the content again, and it stays: a second copy of a navigation entry,
    // which crashes when the panel comes back.
    var isInWorkspace by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { isInWorkspace = false } }
    SpatialPanel(modifier) {
        if (!isInWorkspace) return@SpatialPanel
        CompositionLocalProvider(LocalLifecycleOwner provides contentLifecycleOwner) {
            WorkspaceSideWindow(state, panel) { keys ->
                Surface(
                    modifier = Modifier.fillMaxSize().then(keys),
                    color = MaterialTheme.colorScheme.surface,
                    content = content,
                )
            }
        }
    }
}

private fun DpSize.toVolume() = DpVolumeSize(width = width, height = height, depth = 0.dp)

@Composable
private fun KeysFollowMainContent(
    state: SpatialWorkspaceState,
    mainContentKey: Any?,
    listContentKey: Any,
) {
    val shownList = remember { ShownList(listContentKey) }
    if (LocalKeyboardFocusAnchors.current == null) return
    val inputModeManager = LocalInputModeManager.current
    LaunchedEffect(state, mainContentKey) {
        if (mainContentKey == null) {
            if (listContentKey == shownList.key) state.keys.activateOpener() else state.keys.activate(WorkspacePanel.List)
        } else if (inputModeManager.inputMode == InputMode.Keyboard) {
            state.keys.activate(WorkspacePanel.Main)
        }
        shownList.key = listContentKey
    }
}

/** The list that was shown when the main panel's content last changed. Read in an effect only. */
private class ShownList(
    var key: Any,
)

/**
 * What a panel other than the main one needs around its content, being a separate window: Back and
 * Esc, the app-wide shortcuts, and keyboard focus of its own. [content] puts the modifier it gets
 * on its root.
 */
@Composable
internal fun WorkspaceSideWindow(
    state: SpatialWorkspaceState,
    panel: WorkspacePanel,
    content: @Composable (Modifier) -> Unit,
) {
    EscapeKeyGoesBack()
    val hasKeyboardAnchors = LocalKeyboardFocusAnchors.current != null
    // The companion is beside whatever the user is doing: a feed that loads there may not take the keys.
    val panelAnchors =
        remember(state, panel) {
            KeyboardFocusAnchors(listsMayTakeFocus = { panel != WorkspacePanel.Companion || state.keys.mayFocusContent(panel) })
        }
    CompositionLocalProvider(
        // Shared elements measure themselves against the main window's layout.
        LocalSharedTransitionScope provides null,
        // Lost focus goes to the newest anchor, which must be in this window.
        LocalKeyboardFocusAnchors provides if (hasKeyboardAnchors) panelAnchors else null,
        LocalWindowInfo provides rememberWorkspacePanelWindowInfo(state, panel),
    ) {
        content(
            if (hasKeyboardAnchors) {
                Modifier
                    .workspacePanelKeys(state, panel, panelAnchors)
                    .keyboardFocusAnchor(enabled = true, anchors = panelAnchors)
                    .onKeyEvent { state.onShortcut(it) }
            } else {
                Modifier
            },
        )
    }
}
