package net.kikin.nubecita.designsystem.spatial

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.isCtrlPress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A side panel of the workspace is a window of its own: app-wide shortcuts and Esc have to work there too. */
class WorkspaceSideWindowTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var composed = 0
    private var backs = 0

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        composeTestRule.setContent {
            BackHandler { backs++ }
            CompositionLocalProvider(LocalKeyboardFocusAnchors provides KeyboardFocusAnchors()) {
                val state = rememberSpatialWorkspaceState { event -> event.isCtrlPress(Key.N).also { if (it) composed++ } }
                WorkspaceSideWindow(state, WorkspacePanel.List) { keys -> Box(Modifier.size(48.dp).testTag(PANEL).then(keys)) }
            }
        }
        composeTestRule.waitForIdle()
    }

    // setInTouchMode is device-wide: put it back so later tests (and the device) see touch mode.
    @After
    fun restoreTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @Test
    fun appWideShortcut_worksInThePanel() {
        composeTestRule.onNodeWithTag(PANEL).assertIsFocused()

        send("KEYCODE_CTRL_LEFT KEYCODE_N", combination = true)

        composeTestRule.waitUntil(INPUT_TIMEOUT_MS) { composed == 1 }
    }

    @Test
    fun escape_goesBackOnce() {
        send("KEYCODE_ESCAPE")

        composeTestRule.waitUntil(INPUT_TIMEOUT_MS) { backs > 0 }
        composeTestRule.waitForIdle()
        assertEquals(1, backs)
    }

    // Through the system, not performKeyInput: Esc is handled by the window, after the view hierarchy.
    private fun send(
        keys: String,
        combination: Boolean = false,
    ) {
        val command = if (combination) "keycombination" else "keyevent"
        InstrumentationRegistry
            .getInstrumentation()
            .uiAutomation
            .executeShellCommand("input $command $keys")
            .close()
    }

    private companion object {
        const val PANEL = "panel"

        // The shell command that sends the keys can take over a second on a busy emulator.
        const val INPUT_TIMEOUT_MS = 10_000L
    }
}
