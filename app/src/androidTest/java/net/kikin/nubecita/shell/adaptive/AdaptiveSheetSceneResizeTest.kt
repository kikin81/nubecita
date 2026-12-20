package net.kikin.nubecita.shell.adaptive

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An open `adaptiveSheet()` entry follows the window across the 840dp line (an
 * unfold, a fold, a desktop window resize): it turns from a sheet into a dialog
 * and back, keeps its saveable state, stays one route on the back stack and
 * still closes with a single Back.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveSheetSceneResizeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun openSheet_followsTheWindowAcrossTheDialogWidth_andKeepsItsState() {
        val harness = SheetHarness(startAsDialog = false)
        composeTestRule.setContent { SheetHarnessContent(harness) }
        composeTestRule.onNodeWithText(CARD_TEXT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertDoesNotExist()
        repeat(3) { composeTestRule.onNodeWithTag(COUNT_BUTTON_TAG).performClick() }
        composeTestRule.onNodeWithText("count 3").assertIsDisplayed()

        // Unfold.
        harness.asDialog = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithText("count 3").assertIsDisplayed()
        composeTestRule.onNodeWithTag(COUNT_BUTTON_TAG).performClick()
        composeTestRule.onNodeWithText("count 4").assertIsDisplayed()

        // Fold.
        harness.asDialog = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithText("count 4").assertIsDisplayed()

        // Still one route, the screen underneath was never recreated, and nothing
        // went back on its own.
        assertEquals(listOf(RootRoute, HomeRoute, CardRoute), composeTestRule.runOnUiThread<List<NavKey>> { harness.backStack.toList() })
        assertEquals(0, harness.backCalls)
        assertEquals(0, harness.homeDisposals)

        pressBackKey()
        composeTestRule.waitUntil(5_000L) { composeTestRule.runOnUiThread<Int> { harness.backStack.size } == 2 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(CARD_TEXT).assertDoesNotExist()
        assertEquals(1, harness.backCalls)
    }

    @Test
    fun openDialog_foldedToASheet_closesWithOneScrimTap() {
        val harness = SheetHarness(startAsDialog = true)
        composeTestRule.setContent { SheetHarnessContent(harness) }
        composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertIsDisplayed()

        harness.asDialog = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithText(CARD_TEXT).assertIsDisplayed()

        tapScrim()
        composeTestRule.waitUntil(5_000L) { composeTestRule.runOnUiThread<Int> { harness.backStack.size } == 2 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(CARD_TEXT).assertDoesNotExist()
        assertEquals(1, harness.backCalls)
    }
}
