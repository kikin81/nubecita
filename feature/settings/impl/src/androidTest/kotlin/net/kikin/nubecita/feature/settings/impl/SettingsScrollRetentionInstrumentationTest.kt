package net.kikin.nubecita.feature.settings.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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
 * Two things lose it without help. Crossing 840dp moves the
 * `adaptiveDialog()` entry between `AdaptiveDialogScene`'s dialog window and
 * the main window; Navigation 3 composes it anew there (it does not move), and
 * the entry's `SaveableStateProvider` cannot restore `rememberSaveable` state
 * whose key is positional. And a layout with a smaller maximum, which a fold
 * or rotation passes through, clamps the scroll state for good. Each test
 * stages one of them around the real [SettingsScreen] and its Hilt ViewModel,
 * which (like an entry's ViewModel) outlives the move.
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

    /**
     * A fold or rotation lays the page out at sizes in between, and any layout
     * with a smaller maximum clamps a `ScrollState` for good. Here the page
     * gets so tall it cannot scroll at all, then its old height back: the
     * reader's position must come back with it.
     */
    @Test
    fun scrollPosition_comesBackAfterALayoutThatClampedIt() {
        var pageHeight by mutableStateOf(500.dp)
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(600.dp, 4000.dp))) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                        Box(Modifier.fillMaxWidth().height(pageHeight)) { SettingsScreen(onBack = {}) }
                    }
                }
            }
        }
        val scrolled = scrollToTheBottom()

        composeTestRule.runOnIdle { pageHeight = 4000.dp }
        composeTestRule.waitForIdle()
        assertTrue("the tall layout clamped the page: max ${scrollMax()}", scrollMax() < scrolled)

        composeTestRule.runOnIdle { pageHeight = 500.dp }
        composeTestRule.waitForIdle()
        assertEquals("scroll after the old height is back", scrolled, scrollValue(), 1f)
    }

    /**
     * After process death `rememberSaveable` hands back the saved scroll value
     * but the ViewModel is new and holds no position until a scroll ends. A
     * fold or resize in that window clamps the page, and with nothing in the
     * ViewModel to re-apply, the position is lost. The screen hands the
     * restored value to the ViewModel when it starts. The "death" here is a
     * [StateRestorationTester] restore plus a ViewModel under a new key: it
     * recreates the composition and its saved state, like a restarted process,
     * with a ViewModel that has seen no scroll.
     */
    @Test
    fun restoredScrollPosition_isHandedToAFreshViewModel_andComesBackAfterAClamp() {
        var generation by mutableIntStateOf(0)
        var pageHeight by mutableStateOf(500.dp)
        val restorationTester = StateRestorationTester(composeTestRule)
        restorationTester.setContent {
            NubecitaTheme(dynamicColor = false) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(600.dp, 4000.dp))) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                        Box(Modifier.fillMaxWidth().height(pageHeight)) {
                            SettingsScreen(onBack = {}, viewModel = hiltViewModel(key = "settings-vm-$generation"))
                        }
                    }
                }
            }
        }
        val scrolled = scrollToTheBottom()

        composeTestRule.runOnIdle { generation = 1 }
        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()
        assertEquals("scroll restored from saved state", scrolled, scrollValue(), 1f)

        composeTestRule.runOnIdle { pageHeight = 4000.dp }
        composeTestRule.waitForIdle()
        assertTrue("the tall layout clamped the page: max ${scrollMax()}", scrollMax() < scrolled)

        composeTestRule.runOnIdle { pageHeight = 500.dp }
        composeTestRule.waitForIdle()
        assertEquals("scroll after the old height is back", scrolled, scrollValue(), 1f)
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
}
