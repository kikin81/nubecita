package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The full-window dialog cards in tabletop posture (nubecita-96l4.2.6): an
 * `adaptiveDialog()` or `adaptiveSheet()` card stays above the hinge, takes the
 * whole height again when the device is flattened, and does not shrink a second
 * time for a keyboard that lies on the flat half.
 *
 * The posture is faked through the scenes' `hingeInsets`: a phone emulator has no
 * hinge. How the insets follow from a hinge is `TabletopHingeTest`'s.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveOverlayHingeTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var belowHinge by mutableIntStateOf(0)

    @Test
    fun dialogCard_staysAboveTheHinge_andTakesTheWindowBackWhenFlat() {
        composeTestRule.setContent {
            NubecitaTheme {
                AdaptiveDialogScene(
                    key = CardRoute,
                    dialogRun = listOf(NavEntry<NavKey>(CardRoute) { Box(Modifier.fillMaxSize().testTag(CARD)) }),
                    previousEntries = emptyList(),
                    overlaidEntries = emptyList(),
                    onBack = {},
                    hingeInsets = { WindowInsets(bottom = belowHinge) },
                ).content()
            }
        }
        val flat = bottomOf(CARD)

        belowHinge = BELOW_HINGE_PX
        assertEquals(flat - BELOW_HINGE_PX, bottomOf(CARD), 1f)

        belowHinge = 0
        assertEquals(flat, bottomOf(CARD), 1f)
    }

    @Test
    fun dialogCard_isNotShrunkAgain_byAKeyboardOnTheFlatHalf() {
        belowHinge = BELOW_HINGE_PX
        composeTestRule.setContent {
            NubecitaTheme {
                AdaptiveDialogScene(
                    key = CardRoute,
                    dialogRun =
                        listOf(
                            NavEntry<NavKey>(CardRoute) {
                                Box(Modifier.fillMaxSize().testTag(CARD)) {
                                    // What `imePadding()` does with a keyboard this tall.
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .windowInsetsPadding(WindowInsets(bottom = BELOW_HINGE_PX - 50)),
                                    ) { Box(Modifier.fillMaxSize().testTag(FIELD)) }
                                }
                            },
                        ),
                    previousEntries = emptyList(),
                    overlaidEntries = emptyList(),
                    onBack = {},
                    hingeInsets = { WindowInsets(bottom = belowHinge) },
                ).content()
            }
        }
        assertEquals(bottomOf(CARD), bottomOf(FIELD), 1f)
    }

    @Test
    fun sheetCard_staysAboveTheHinge() {
        composeTestRule.setContent {
            NubecitaTheme {
                AdaptiveSheetScene(
                    key = CardRoute,
                    entry = NavEntry<NavKey>(CardRoute) { Box(Modifier.height(200.dp)) },
                    previousEntries = emptyList(),
                    overlaidEntries = emptyList(),
                    asDialog = { true },
                    onBack = {},
                    hingeInsets = { WindowInsets(bottom = belowHinge) },
                ).content()
            }
        }
        val card = composeTestRule.onNodeWithTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG).fetchSemanticsNode()
        val windowBottom =
            checkNotNull(card.root)
                .semanticsOwner.rootSemanticsNode.boundsInWindow.bottom

        belowHinge = (windowBottom / 2).toInt()
        val bottom = bottomOf(ADAPTIVE_SHEET_DIALOG_CARD_TAG)
        assertTrue("card bottom $bottom, hinge at ${windowBottom - belowHinge}", bottom <= windowBottom - belowHinge)
    }

    private fun bottomOf(tag: String): Float {
        composeTestRule.waitForIdle()
        return composeTestRule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .boundsInWindow.bottom
    }
}

private const val CARD = "card"
private const val FIELD = "field"
private const val BELOW_HINGE_PX = 400
