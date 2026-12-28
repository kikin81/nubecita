package net.kikin.nubecita.designsystem.spatial

import android.view.KeyEvent
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialCurvedRow
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.draw.scale
import androidx.xr.compose.subspace.layout.SpatialArrangement
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import androidx.xr.scenecore.scene
import net.kikin.nubecita.core.common.navigation.LocalSharedTransitionScope
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors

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
 */
@Composable
fun SpatialWorkspace(
    listPanel: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    mainPanel: @Composable () -> Unit,
) {
    val session = LocalSession.current
    if (session != null) {
        val dpPerMeter = session.scene.virtualPixelDensity.pixelsPerMeter / LocalDensity.current.density
        val metrics = remember(dpPerMeter) { spatialWorkspaceMetrics(dpPerMeter) }
        val mainView = LocalView.current
        // Subspace gives the main panel back when it leaves, but only if its lifecycle owner is not
        // destroyed: it takes the owner for the activity. In a navigation entry it is the entry,
        // destroyed on the way out, and the next full-screen route would have no window to show in.
        val contentLifecycleOwner = LocalLifecycleOwner.current
        val activityLifecycleOwner = LocalActivity.current as? LifecycleOwner ?: contentLifecycleOwner
        CompositionLocalProvider(LocalLifecycleOwner provides activityLifecycleOwner) {
            Subspace {
                SpatialCurvedRow(
                    modifier = SubspaceModifier.scale(metrics.scale),
                    curveRadius = metrics.curveRadius,
                    horizontalArrangement = SpatialArrangement.spacedBy(SpatialWorkspaceDefaults.PanelGap),
                ) {
                    SpatialPanel(
                        SubspaceModifier
                            .width(SpatialWorkspaceDefaults.ListPanelWidth)
                            .height(SpatialWorkspaceDefaults.PanelHeight),
                    ) {
                        CompositionLocalProvider(LocalLifecycleOwner provides contentLifecycleOwner) {
                            SidePanelContent(mainView = mainView, content = listPanel)
                        }
                    }
                    SpatialMainPanel(
                        SubspaceModifier
                            .width(SpatialWorkspaceDefaults.MainPanelWidth)
                            .height(SpatialWorkspaceDefaults.PanelHeight),
                    )
                }
            }
        }
    }
    Box(modifier = modifier.fillMaxSize()) { mainPanel() }
}

/** What a panel other than the main one needs around its content, being a separate window. */
@Composable
private fun SidePanelContent(
    mainView: View,
    content: @Composable () -> Unit,
) {
    UnhandledKeysGoToMainPanel(mainView)
    val hasKeyboardAnchors = LocalKeyboardFocusAnchors.current != null
    val panelAnchors = remember { KeyboardFocusAnchors() }
    CompositionLocalProvider(
        // Shared elements measure themselves against the main window's layout.
        LocalSharedTransitionScope provides null,
        // The shell restores lost focus to its newest anchor, which must be in its own window.
        LocalKeyboardFocusAnchors provides if (hasKeyboardAnchors) panelAnchors else null,
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface, content = content)
    }
}

/**
 * Keys go to the panel that was selected last. Back and the app's shortcuts are handled in the
 * main window, so without this they do nothing while another panel has the focus.
 */
@Composable
private fun UnhandledKeysGoToMainPanel(mainView: View) {
    val panelView = LocalView.current
    val backDispatcher by rememberUpdatedState(LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher)
    DisposableEffect(panelView, mainView) {
        val listener =
            ViewCompat.OnUnhandledKeyEventListenerCompat { _, event ->
                if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) backDispatcher?.onBackPressed()
                    true
                } else {
                    mainView.rootView.dispatchKeyEvent(event)
                }
            }
        ViewCompat.addOnUnhandledKeyEventListener(panelView, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(panelView, listener) }
    }
}
