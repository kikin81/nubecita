package net.kikin.nubecita.designsystem.adaptive

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.spatial.DefaultSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.LocalSpatialSessionEnvironment

private const val COMPACT_WIDTH_DP: Int = 360
private const val MEDIUM_WIDTH_DP: Int = 600
private const val XR_WIDTH_DP: Int = 1000
private const val HEIGHT_DP: Int = 640
private const val XR_MAIN_PANEL_WIDTH_DP: Int = 560
private const val XR_SHORT_HEIGHT_DP: Int = 320

@PreviewTest
@Preview(name = "spatial-scaffold-compact", widthDp = COMPACT_WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
private fun SpatialScaffoldCompactPreview() {
    NubecitaCanvasPreviewTheme {
        SpatialScaffold(
            navigationSuiteType = NavigationSuiteType.ShortNavigationBarCompact,
            navigationItems = {
                NavigationSuiteItem(
                    navigationSuiteType = NavigationSuiteType.ShortNavigationBarCompact,
                    selected = true,
                    onClick = {},
                    icon = { NubecitaIcon(name = NubecitaIconName.Home, contentDescription = "Home") },
                    label = null,
                )
                NavigationSuiteItem(
                    navigationSuiteType = NavigationSuiteType.ShortNavigationBarCompact,
                    selected = false,
                    onClick = {},
                    icon = { NubecitaIcon(name = NubecitaIconName.Search, contentDescription = "Search") },
                    label = null,
                )
            },
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "Spatial Scaffold Content")
            }
        }
    }
}

@PreviewTest
@Preview(name = "spatial-scaffold-medium-rail", widthDp = MEDIUM_WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
private fun SpatialScaffoldMediumRailPreview() {
    NubecitaCanvasPreviewTheme {
        SpatialScaffold(
            navigationSuiteType = NavigationSuiteType.NavigationRail,
            navigationItems = {
                NavigationSuiteItem(
                    navigationSuiteType = NavigationSuiteType.NavigationRail,
                    selected = true,
                    onClick = {},
                    icon = { NubecitaIcon(name = NubecitaIconName.Home, contentDescription = "Home") },
                    label = null,
                )
                NavigationSuiteItem(
                    navigationSuiteType = NavigationSuiteType.NavigationRail,
                    selected = false,
                    onClick = {},
                    icon = { NubecitaIcon(name = NubecitaIconName.Search, contentDescription = "Search") },
                    label = null,
                )
            },
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = "Spatial Scaffold Content")
            }
        }
    }
}

@PreviewTest
// Host rendering has no XR session, so Orbiter falls back to drawing inline: the
// Full Space orbiter can't be screenshot-tested here (verify it on the XR emulator).
// This fixture covers the Home Space layout (isXr, spatial UI off).
@Preview(name = "spatial-scaffold-xr-home-space", widthDp = XR_WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
private fun SpatialScaffoldXrHomeSpacePreview() {
    CompositionLocalProvider(
        LocalSpatialSessionEnvironment provides DefaultSpatialSessionEnvironment(isXr = true),
    ) {
        NubecitaCanvasPreviewTheme {
            SpatialScaffold(
                onToggleFullSpace = {},
                navigationSuiteType = NavigationSuiteType.NavigationRail,
                navigationItems = {
                    NavigationSuiteItem(
                        navigationSuiteType = NavigationSuiteType.NavigationRail,
                        selected = true,
                        onClick = {},
                        icon = { NubecitaIcon(name = NubecitaIconName.Home, contentDescription = "Home") },
                        label = null,
                    )
                    NavigationSuiteItem(
                        navigationSuiteType = NavigationSuiteType.NavigationRail,
                        selected = false,
                        onClick = {},
                        icon = { NubecitaIcon(name = NubecitaIconName.Search, contentDescription = "Search") },
                        label = null,
                    )
                },
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "Spatial Scaffold Content")
                }
            }
        }
    }
}

/** A panel too short for five destinations and the Full Space button: the capsule scrolls. */
@PreviewTest
@Preview(name = "spatial-scaffold-xr-home-space-short", widthDp = XR_WIDTH_DP, heightDp = XR_SHORT_HEIGHT_DP)
@Composable
private fun SpatialScaffoldXrHomeSpaceShortPreview() {
    CompositionLocalProvider(
        LocalSpatialSessionEnvironment provides DefaultSpatialSessionEnvironment(isXr = true),
    ) {
        NubecitaCanvasPreviewTheme {
            SpatialScaffold(
                onToggleFullSpace = {},
                navigationSuiteType = NavigationSuiteType.NavigationRail,
                navigationItems = {
                    listOf(
                        NubecitaIconName.Home,
                        NubecitaIconName.Search,
                        NubecitaIconName.Notifications,
                        NubecitaIconName.ChatBubble,
                        NubecitaIconName.Person,
                    ).forEachIndexed { index, icon ->
                        NavigationSuiteItem(
                            navigationSuiteType = NavigationSuiteType.NavigationRail,
                            selected = index == 0,
                            onClick = {},
                            icon = { NubecitaIcon(name = icon, contentDescription = null) },
                            label = null,
                        )
                    }
                },
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "Spatial Scaffold Content")
                }
            }
        }
    }
}

/**
 * Full Space: the bar at the width of the panel it hangs from, over the raised dark surfaces. Drawn
 * without the scaffold, whose Orbiter the host draws inline and then covers with the panel.
 */
@PreviewTest
@Preview(
    name = "full-space-navigation-bar",
    widthDp = XR_MAIN_PANEL_WIDTH_DP,
    heightDp = XR_SHORT_HEIGHT_DP,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun FullSpaceNavigationBarPreview() {
    CompositionLocalProvider(
        LocalSpatialSessionEnvironment provides
            DefaultSpatialSessionEnvironment(isXr = true, isSpatialUiEnabled = true),
    ) {
        NubecitaCanvasPreviewTheme {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column {
                    listOf(
                        "surface" to MaterialTheme.colorScheme.surface,
                        "surfaceContainerLow" to MaterialTheme.colorScheme.surfaceContainerLow,
                        "surfaceContainer" to MaterialTheme.colorScheme.surfaceContainer,
                        "surfaceContainerHigh" to MaterialTheme.colorScheme.surfaceContainerHigh,
                        "surfaceContainerHighest" to MaterialTheme.colorScheme.surfaceContainerHighest,
                    ).forEach { (role, color) ->
                        Text(text = role, modifier = Modifier.fillMaxWidth().background(color).padding(8.dp))
                    }
                }
                FullSpaceNavigationBar(
                    onExitFullSpace = {},
                    navigationItems = {
                        listOf(
                            NubecitaIconName.Home,
                            NubecitaIconName.Search,
                            NubecitaIconName.Notifications,
                            NubecitaIconName.ChatBubble,
                            NubecitaIconName.Person,
                        ).forEachIndexed { index, icon ->
                            NavigationSuiteItem(
                                navigationSuiteType = NavigationSuiteType.NavigationRail,
                                selected = index == 0,
                                onClick = {},
                                icon = { NubecitaIcon(name = icon, contentDescription = null) },
                                label = null,
                            )
                        }
                    },
                )
            }
        }
    }
}
