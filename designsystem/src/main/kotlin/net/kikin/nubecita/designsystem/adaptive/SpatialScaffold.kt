package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.spatial.FullSpaceButton
import net.kikin.nubecita.designsystem.spatial.NubecitaOrbiter
import net.kikin.nubecita.designsystem.spatial.OrbiterEdge
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.WorkspacePanel
import net.kikin.nubecita.designsystem.spatial.WorkspaceSideWindow
import net.kikin.nubecita.designsystem.spatial.rememberFullSpaceToggle
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment

/**
 * Adaptive scaffold that bridges standard Material 3 [NavigationSuiteScaffold] with
 * Android XR spatial capabilities.
 *
 * When executing in an Android XR session:
 * - If spatial UI is enabled (Full Space Mode), anchors top-level navigation into
 *   a 3D [NubecitaOrbiter] floating below the panel.
 * - In Home Space Mode (2D spatial multitasking panel), orbiters are unavailable, so the
 *   same pill capsule sits at the start edge inside the panel.
 *
 * The panel itself is opaque and fills the window: the XR system already rounds and
 * elevates it, and Home Space does not honour a transparent window, so an inset
 * "floating" content card would render as a black frame.
 *
 * Either way the capsule ends with a button, set apart from the destinations, that switches
 * between the two spaces. [onToggleFullSpace] replaces what it does; by default it asks the XR
 * session, and without a session (previews) there is no button.
 *
 * [workspace] lets the Full Space capsule, a window of its own, hand hardware keys to the panels.
 *
 * On standard devices (phones, foldables, tablets), renders standard [NavigationSuiteScaffold]
 * (NavigationBar on compact widths, NavigationRail on medium/expanded widths).
 */
@Composable
fun SpatialScaffold(
    navigationSuiteType: NavigationSuiteType,
    navigationItems: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onToggleFullSpace: (() -> Unit)? = null,
    workspace: SpatialWorkspaceState? = null,
    content: @Composable () -> Unit,
) {
    val spatialEnvironment = rememberSpatialSessionEnvironment()

    // On XR the content moves between branches at runtime: Compact sub-routes flip
    // the nav type to None, and Home Space <-> Full Space flips isSpatialUiEnabled.
    // Without movableContentOf each flip would dispose and recompose the whole inner
    // NavDisplay. Phones and tablets only ever take the NavigationSuiteScaffold branch.
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent() } }

    when {
        !spatialEnvironment.isXr -> {
            NavigationSuiteScaffold(
                modifier = modifier,
                navigationSuiteType = navigationSuiteType,
                containerColor = containerColor,
                contentColor = contentColor,
                navigationItems = navigationItems,
                content = movableContent,
            )
        }
        navigationSuiteType == NavigationSuiteType.None -> {
            Surface(
                modifier = modifier.fillMaxSize(),
                color = containerColor,
                contentColor = contentColor,
                content = movableContent,
            )
        }
        else -> {
            SpatialXrScaffold(
                isSpatialUiEnabled = spatialEnvironment.isSpatialUiEnabled,
                onToggleFullSpace =
                    onToggleFullSpace ?: rememberFullSpaceToggle(spatialEnvironment.isSpatialUiEnabled),
                workspace = workspace,
                navigationItems = navigationItems,
                containerColor = containerColor,
                contentColor = contentColor,
                modifier = modifier,
                content = movableContent,
            )
        }
    }
}

// `content` is the movableContentOf instance built in SpatialScaffold, so invoking it
// from both branches moves its state across a Home Space <-> Full Space switch.
@Suppress("ktlint:compose:content-slot-reused")
@Composable
private fun SpatialXrScaffold(
    isSpatialUiEnabled: Boolean,
    onToggleFullSpace: (() -> Unit)?,
    workspace: SpatialWorkspaceState?,
    navigationItems: @Composable () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (isSpatialUiEnabled) {
        // Below the panel, not beside it: the workspace's list panel covers the start edge.
        // A screen's own toolbar takes its place, see WorkspaceToolbar.
        if (workspace?.isToolbarShown != true) {
            NubecitaOrbiter(edge = OrbiterEdge.Bottom, cornerRadius = CapsuleCornerRadius) {
                if (workspace == null) {
                    FullSpaceNavigationBar(onExitFullSpace = onToggleFullSpace, navigationItems = navigationItems)
                } else {
                    WorkspaceSideWindow(workspace, WorkspacePanel.BottomBar) { keys ->
                        FullSpaceNavigationBar(
                            onExitFullSpace = onToggleFullSpace,
                            navigationItems = navigationItems,
                            modifier = keys,
                        )
                    }
                }
            }
        }
        Surface(
            modifier = modifier.fillMaxSize(),
            color = containerColor,
            contentColor = contentColor,
        ) {
            content()
        }
    } else {
        // Home Space: no orbiters, so the capsule sits at the panel's start edge.
        Surface(
            modifier = modifier.fillMaxSize(),
            color = containerColor,
            contentColor = contentColor,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                    NavigationCapsule {
                        Column(
                            modifier =
                                Modifier
                                    // A short panel cannot fit every item, so the capsule scrolls inside it.
                                    .verticalScroll(rememberScrollState())
                                    .width(CapsuleThickness)
                                    .padding(vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                modifier = Modifier.selectableGroup(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                navigationItems()
                            }
                            if (onToggleFullSpace != null) {
                                HorizontalDivider(
                                    modifier = Modifier.width(32.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                FullSpaceButton(isFullSpace = false, onClick = onToggleFullSpace)
                            }
                        }
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                ) {
                    content()
                }
            }
        }
    }
}

/** The Full Space capsule: a horizontal bar, no wider than the workspace's main panel it hangs from. */
@Composable
internal fun FullSpaceNavigationBar(
    onExitFullSpace: (() -> Unit)?,
    navigationItems: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationCapsule(modifier = modifier) {
        Row(
            modifier = Modifier.height(CapsuleThickness).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navigationItems()
            }
            if (onExitFullSpace != null) {
                VerticalDivider(
                    modifier = Modifier.height(32.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                FullSpaceButton(isFullSpace = true, onClick = onExitFullSpace)
            }
        }
    }
}

/** The pill that holds the destinations on XR. */
@Composable
private fun NavigationCapsule(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CapsuleCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        border =
            BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
        content = content,
    )
}

private val CapsuleCornerRadius = 32.dp

/** The capsule's width when vertical, its height when horizontal. */
private val CapsuleThickness = 80.dp
