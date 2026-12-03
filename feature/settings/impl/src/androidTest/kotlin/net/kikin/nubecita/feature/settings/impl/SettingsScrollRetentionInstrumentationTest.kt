package net.kikin.nubecita.feature.settings.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The Settings page keeps its scroll position when the window changes size
 * (nubecita-3aa1.6).
 *
 * Two things recompose the page at a new size. Crossing 840dp moves the
 * `adaptiveDialog()` entry between `AdaptiveDialogScene`'s dialog window and
 * the main window; Navigation 3 composes it anew there (it does not move), and
 * the entry's `SaveableStateProvider` cannot restore `rememberSaveable` state
 * whose key is positional. Crossing 600dp switches the page between its
 * full-screen and modal wrappers. Each test stages one of them around the real
 * [SettingsScreen] and its Hilt ViewModel, which (like an entry's ViewModel)
 * outlives the move.
 */
@HiltAndroidTest
class SettingsScrollRetentionInstrumentationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun scrollPosition_survivesTheMoveBetweenTheDialogWindowAndTheMainWindow() {
        var inDialog by mutableStateOf(true)
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                // What NavDisplay does with an entry: one SaveableStateProvider
                // per entry, composed by whichever scene shows it.
                val holder = rememberSaveableStateHolder()
                val entry = @Composable {
                    holder.SaveableStateProvider("settings") { SettingsScreen(onBack = {}) }
                }
                if (inDialog) {
                    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) { entry() }
                } else {
                    entry()
                }
            }
        }
        val scrolled = scrollToTheBottom()

        composeTestRule.runOnIdle { inDialog = false }
        composeTestRule.waitForIdle()
        assertEquals("scroll after leaving the dialog window", scrolled, scrollValue(), 1f)

        composeTestRule.runOnIdle { inDialog = true }
        composeTestRule.waitForIdle()
        assertEquals("scroll after entering the dialog window again", scrolled, scrollValue(), 1f)
    }

    @Test
    fun scrollPosition_survivesTheMediumWidthBreakpoint() {
        var windowWidth by mutableStateOf(768.dp)
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                // SettingsScreen picks its wrapper from the window size class.
                CompositionLocalProvider(LocalWindowInfo provides fakeWindow(windowWidth)) {
                    SettingsScreen(onBack = {})
                }
            }
        }
        val scrolled = scrollToTheBottom()

        // The page reflows at each width, so the offset is kept and clamped to
        // the new maximum, never reset. The switch between the two wrappers
        // passes through a layout with a slightly smaller maximum, which takes
        // a few pixels off (2068 -> 2060 on the 4x3 foldable); a reset would
        // take all of them.
        val tolerance = with(composeTestRule.density) { 16.dp.toPx() }
        composeTestRule.runOnIdle { windowWidth = 480.dp }
        composeTestRule.waitForIdle()
        val narrow = scrollValue()
        assertEquals("scroll after narrowing below 600dp", minOf(scrolled, scrollMax()), narrow, tolerance)

        composeTestRule.runOnIdle { windowWidth = 768.dp }
        composeTestRule.waitForIdle()
        assertEquals("scroll after widening again", minOf(narrow, scrollMax()), scrollValue(), tolerance)
    }

    private fun scrollToTheBottom(): Float {
        val deleteAccount = composeTestRule.activity.getString(R.string.settings_delete_account_label)
        composeTestRule.onNodeWithText(deleteAccount).performScrollTo()
        composeTestRule.waitForIdle()
        val value = scrollValue()
        assertTrue("the page scrolled: $value", value > 0f)
        return value
    }

    private fun scrollValue(): Float = scrollRange().value()

    private fun scrollMax(): Float = scrollRange().maxValue()

    private fun scrollRange() =
        composeTestRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]

    @Composable
    private fun fakeWindow(width: Dp): WindowInfo {
        val density = LocalDensity.current
        val real = LocalWindowInfo.current
        val size = with(density) { IntSize(width.roundToPx(), real.containerSize.height) }
        return object : WindowInfo {
            override val isWindowFocused: Boolean get() = real.isWindowFocused
            override val containerSize: IntSize get() = size
        }
    }
}
