package net.kikin.nubecita.shell.adaptive

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every way of closing an `adaptiveSheet()` entry pops its route once and only
 * once, as a sheet and as a dialog, and nothing is popped when the route was
 * already taken off the back stack by someone else.
 *
 * Input is real (key events and touches through the window), because the sheet
 * and the dialog are separate windows with their own back handling.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveSheetSceneDismissTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private fun open(asDialog: Boolean): SheetHarness {
        val harness = SheetHarness(startAsDialog = asDialog)
        composeTestRule.setContent { SheetHarnessContent(harness) }
        composeTestRule.onNodeWithText(CARD_TEXT).assertIsDisplayed()
        if (asDialog) {
            composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertIsDisplayed()
        } else {
            composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).assertDoesNotExist()
        }
        return harness
    }

    private fun SheetHarness.stack(): List<NavKey> = composeTestRule.runOnUiThread<List<NavKey>> { backStack.toList() }

    /** Waits for the route to leave the stack and the card to leave the screen. */
    private fun SheetHarness.assertClosedOnce(expectedBackCalls: Int = 1) {
        composeTestRule.waitUntil(TIMEOUT_MS) { stack().size == 2 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(CARD_TEXT).assertDoesNotExist()
        composeTestRule.onNodeWithText(HOME_TEXT).assertIsDisplayed()
        assertEquals(listOf(RootRoute, HomeRoute), stack())
        assertEquals(expectedBackCalls, backCalls)
    }

    // --- one dismissal, one pop ----------------------------------------------

    @Test
    fun sheet_back_popsTheRouteOnce() {
        val harness = open(asDialog = false)
        pressBackKey()
        harness.assertClosedOnce()
    }

    @Test
    fun dialog_back_popsTheRouteOnce() {
        val harness = open(asDialog = true)
        pressBackKey()
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_scrimTap_popsTheRouteOnce() {
        val harness = open(asDialog = false)
        tapScrim()
        harness.assertClosedOnce()
    }

    @Test
    fun dialog_scrimTap_popsTheRouteOnce() {
        val harness = open(asDialog = true)
        tapScrim()
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_swipeDown_popsTheRouteOnce() {
        val harness = open(asDialog = false)
        composeTestRule.onNodeWithTag(CARD_BODY_TAG).performTouchInput { swipeDown() }
        harness.assertClosedOnce()
    }

    @Test
    fun dialog_escape_popsTheRouteOnce() {
        val harness = open(asDialog = true)
        pressKey(KeyEvent.KEYCODE_ESCAPE)
        harness.assertClosedOnce()
    }

    @Test
    fun dialog_tapOnTheCard_doesNotClose() {
        val harness = open(asDialog = true)
        composeTestRule.onNodeWithTag(CARD_BODY_TAG).performTouchInput { click(Offset(8f, 8f)) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(CARD_TEXT).assertIsDisplayed()
        assertEquals(0, harness.backCalls)
    }

    // --- two overlapping dismissals, still one pop ---------------------------
    //
    // For the dialog this is the once-only guard at work: a Compose Dialog reports
    // every Back it gets until it is recomposed away. Material's sheet (1.5.0)
    // already folds overlapping requests into one report; the sheet cases pin
    // that the route still pops once if that ever changes.

    @Test
    fun sheet_backTwiceBeforeItCloses_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        // With the clock stopped the first Back's slide-out cannot finish, so the
        // second Back reaches the same sheet.
        composeTestRule.mainClock.autoAdvance = false
        pressBackKey()
        pressBackKey()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    @Test
    fun dialog_backTwiceBeforeItCloses_popsOnlyTheDialog() {
        val harness = open(asDialog = true)
        // With the clock stopped there is no recomposition between the two key
        // presses, so the second one reaches the dialog the first already closed.
        composeTestRule.mainClock.autoAdvance = false
        pressBackKey()
        pressBackKey()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_scrimTapTwiceBeforeItCloses_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        composeTestRule.mainClock.autoAdvance = false
        tapScrim()
        tapScrim()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_backWhileASwipeIsInFlight_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag(CARD_BODY_TAG).performTouchInput {
            down(center)
            moveBy(Offset(0f, 120f))
            moveBy(Offset(0f, 120f))
        }
        pressBackKey()
        composeTestRule.onNodeWithTag(CARD_BODY_TAG).performTouchInput { up() }
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    // --- a second dismissal after the sheet has finished hiding ---------------
    //
    // The sheet reports its dismissal when its slide-out ends, and stays composed
    // (hidden, its window still taking input) until the pop is recomposed a frame
    // or two later. A scrim tap in that gap is reported again at once, and only
    // the once-only guard keeps it from popping the screen underneath. A Back in
    // that gap is not reported again by Material 1.5.0; those cases pin that the
    // route pops once either way. All three stop the clock on that gap.

    /** Starts a dismissal with [dismiss] and runs frames until it has been reported, no further. */
    private fun SheetHarness.stopRightAfterTheSheetReported(dismiss: () -> Unit) {
        composeTestRule.mainClock.autoAdvance = false
        dismiss()
        var frames = 0
        while (backCalls == 0 && frames++ < MAX_FRAMES) composeTestRule.mainClock.advanceTimeByFrame()
        assertEquals("the sheet never reported its dismissal", 1, backCalls)
    }

    @Test
    fun sheet_backRightAfterItFinishedHiding_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        harness.stopRightAfterTheSheetReported { pressBackKey() }
        pressBackKey()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_scrimTapRightAfterItFinishedHiding_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        harness.stopRightAfterTheSheetReported { tapScrim() }
        tapScrim()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    @Test
    fun sheet_backRightAfterASwipeClosedIt_popsOnlyTheSheet() {
        val harness = open(asDialog = false)
        harness.stopRightAfterTheSheetReported {
            composeTestRule.onNodeWithTag(CARD_BODY_TAG).performTouchInput { swipeDown() }
        }
        pressBackKey()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce()
    }

    // --- the route is removed by someone else --------------------------------

    @Test
    fun sheet_routeRemovedFromOutside_closesWithoutGoingBack() {
        removedFromOutside(asDialog = false)
    }

    @Test
    fun dialog_routeRemovedFromOutside_closesWithoutGoingBack() {
        removedFromOutside(asDialog = true)
    }

    private fun removedFromOutside(asDialog: Boolean) {
        val harness = open(asDialog)
        // What a button in the card does when it navigates away.
        composeTestRule.runOnUiThread { harness.backStack.remove(CardRoute) }
        harness.assertClosedOnce(expectedBackCalls = 0)

        // The next Back is an ordinary one: it pops Home, once.
        pressBackKey()
        composeTestRule.waitUntil(TIMEOUT_MS) { harness.stack().size == 1 }
        composeTestRule.waitForIdle()
        assertEquals(listOf<NavKey>(RootRoute), harness.stack())
        assertEquals(1, harness.backCalls)
        composeTestRule.onNodeWithText(ROOT_TEXT).assertIsDisplayed()
    }

    @Test
    fun sheet_scrimTapWhileItSlidesOutAfterARemoval_popsNothing() {
        val harness = open(asDialog = false)
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.runOnUiThread { harness.backStack.remove(CardRoute) }
        // Let the removal reach the scene and the slide-out start, no further.
        repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
        composeTestRule.onNodeWithText(CARD_TEXT).assertExists()
        tapScrim()
        composeTestRule.mainClock.autoAdvance = true
        harness.assertClosedOnce(expectedBackCalls = 0)
    }

    // --- what is underneath, and opening again -------------------------------

    @Test
    fun sheet_screenUnderneathStaysComposed() {
        underneathStaysComposed(asDialog = false)
    }

    @Test
    fun dialog_screenUnderneathStaysComposed() {
        underneathStaysComposed(asDialog = true)
    }

    private fun underneathStaysComposed(asDialog: Boolean) {
        val harness = open(asDialog)
        composeTestRule.onNodeWithText(HOME_TEXT).assertExists()
        assertEquals(0, harness.homeDisposals)
        pressBackKey()
        harness.assertClosedOnce()
        assertEquals("Home was recreated when the overlay closed", 0, harness.homeDisposals)
    }

    @Test
    fun sheet_opensAgainAfterBeingClosed_andClosesOnceAgain() {
        opensAgain(asDialog = false)
    }

    @Test
    fun dialog_opensAgainAfterBeingClosed_andClosesOnceAgain() {
        opensAgain(asDialog = true)
    }

    private fun opensAgain(asDialog: Boolean) {
        val harness = open(asDialog)
        tapScrim()
        harness.assertClosedOnce()

        composeTestRule.runOnUiThread { harness.backStack.add(CardRoute) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(CARD_TEXT).assertIsDisplayed()
        assertEquals(listOf(RootRoute, HomeRoute, CardRoute), harness.stack())

        pressBackKey()
        harness.assertClosedOnce(expectedBackCalls = 2)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val MAX_FRAMES = 240
    }
}
