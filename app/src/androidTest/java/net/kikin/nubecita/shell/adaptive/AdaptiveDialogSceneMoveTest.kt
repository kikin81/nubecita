package net.kikin.nubecita.shell.adaptive

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.NubecitaListGroup
import net.kikin.nubecita.designsystem.component.NubecitaListItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for nubecita-3aa1.5: unfolding with Settings › Content
 * filters open killed the app.
 *
 * Below the Expanded breakpoint an `adaptiveDialog()` entry renders full-screen,
 * inside the app's `SharedTransitionLayout` (a lookahead scope). At Expanded the
 * same entry moves (Navigation 3's `movableContentOf`) into
 * [AdaptiveDialogScene]'s `Dialog`, a separate window with no lookahead scope of
 * its own unless the scene provides one. The entry here is the Content filters
 * gate row: a toggleable [NubecitaListItem] with supporting text, whose measure
 * policy reads the supporting text's baselines, the read that crashed.
 *
 * The move is staged by hand rather than through `NavDisplay`: the crash needs
 * the entry's layout nodes to MOVE, and a test `NavDisplay` flipping its window
 * size class recreated the entry inside the dialog instead (its remembered state
 * was lost), which passes with or without the fix.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveDialogSceneMoveTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Serializable
    private data object DialogRoute : NavKey

    @Test
    fun entryWithListItem_survivesMoveFromFullScreenIntoDialog() {
        var dialogShown by mutableStateOf(false)
        var entryInDialog by mutableStateOf(false)
        composeTestRule.setContent {
            NubecitaTheme {
                // Navigation 3 renders each entry through one movableContentOf
                // and composes it in whichever scene claims it. On an unfold the
                // overlay scene appears first with the entry still claimed by the
                // outgoing full-screen scene, then takes it over: a move into a
                // dialog that already exists. This reproduces that order without
                // NavDisplay's scene bookkeeping.
                val entryContent = remember { movableContentOf { GateScreen() } }
                val dialogScene =
                    remember {
                        AdaptiveDialogScene(
                            key = DialogRoute,
                            dialogRun = listOf(NavEntry<NavKey>(DialogRoute) { if (entryInDialog) entryContent() }),
                            previousEntries = emptyList(),
                            overlaidEntries = emptyList(),
                            onBack = {},
                        )
                    }
                // The app's SharedTransitionLayout: the full-screen scene is in a
                // lookahead scope.
                SharedTransitionLayout {
                    if (!entryInDialog) entryContent()
                }
                if (dialogShown) dialogScene.content()
            }
        }
        composeTestRule.onNodeWithText(GATE_HEADLINE).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText(GATE_HEADLINE).assertIsOn()

        // The unfold: the dialog scene appears, then the entry moves into it.
        dialogShown = true
        composeTestRule.waitForIdle()
        entryInDialog = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(GATE_HEADLINE).assertIsDisplayed()
        composeTestRule.onNodeWithText(GATE_SUPPORTING).assertIsDisplayed()
        // Moved, not recreated: the row's remembered state came along.
        composeTestRule.onNodeWithText(GATE_HEADLINE).assertIsOn()

        // And back: the fold moves it out of the dialog again.
        entryInDialog = false
        composeTestRule.waitForIdle()
        dialogShown = false
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(GATE_HEADLINE).assertIsDisplayed().assertIsOn()
    }
}

private const val GATE_HEADLINE = "Enable adult content"
private const val GATE_SUPPORTING = "Show adult content in feeds"

/** The Content filters shape: a `Scaffold` body with a scrolling `Column`. */
@Composable
private fun GateScreen() {
    Scaffold(containerColor = MaterialTheme.colorScheme.surface) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
        ) {
            GateRow()
        }
    }
}

@Composable
private fun GateRow() {
    var checked by remember { mutableStateOf(false) }
    NubecitaListGroup(items = persistentListOf(checked)) { isChecked, shapes ->
        NubecitaListItem(
            shapes = shapes,
            headlineContent = { Text(GATE_HEADLINE) },
            checked = isChecked,
            onCheckedChange = { checked = it },
            supportingContent = { Text(GATE_SUPPORTING) },
            trailingContent = { Switch(checked = isChecked, onCheckedChange = null) },
        )
    }
}
