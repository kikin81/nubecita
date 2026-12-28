package net.kikin.nubecita.feature.settings.impl

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme

private val FEEDS =
    persistentListOf(
        CompanionFeedOption(uri = "at://discover", displayName = "Discover"),
        CompanionFeedOption(uri = "at://art", displayName = "Art I follow"),
    )

@Composable
private fun CompanionPanel(selected: CompanionPanelSelection) {
    NubecitaCanvasPreviewTheme {
        CompanionPanelSettingsContent(
            state = CompanionPanelSettingsState(selected = selected, feeds = FEEDS),
            onEvent = {},
            onBack = {},
        )
    }
}

// Default: off.
@PreviewTest
@Preview(name = "companion-off-light", showBackground = true, heightDp = 700)
@Composable
private fun CompanionPanelOffScreenshot() = CompanionPanel(CompanionPanelSelection.Off)

@PreviewTest
@Preview(name = "companion-feed-dark", showBackground = true, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CompanionPanelFeedDarkScreenshot() = CompanionPanel(CompanionPanelSelection.Feed("at://art"))
