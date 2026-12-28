package net.kikin.nubecita.designsystem.spatial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * A full-screen route over the shell, such as the photo viewer: until it has gone, two roots are in the
 * main panel's window, each with a workspace of its own. If both took lost focus back, they would never
 * stop, and the app would hang.
 */
class WorkspaceTwoRootsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var isShellBack by mutableStateOf(false)
    private var isViewerThere by mutableStateOf(true)

    @Before
    fun setUp() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    @After
    fun restoreTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)

    @Test(timeout = 20_000)
    fun theNewestRoot_keepsTheFocus() {
        composeTestRule.setContent {
            Column {
                if (isShellBack) Root(SHELL)
                if (isViewerThere) Root(VIEWER)
            }
        }
        composeTestRule.onNodeWithTag(VIEWER).requestFocus()

        isShellBack = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(SHELL).requestFocus()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(SHELL).assertIsFocused()

        isViewerThere = false
        composeTestRule.onNodeWithTag(SHELL).assertIsFocused()
    }

    @Composable
    private fun Root(tag: String) {
        val anchors = remember { KeyboardFocusAnchors() }
        Box(
            Modifier
                .workspacePanelKeys(rememberSpatialWorkspaceState { false }, WorkspacePanel.Main, anchors)
                .keyboardFocusAnchor(enabled = true, anchors = anchors),
        ) {
            Box(Modifier.size(48.dp).testTag(tag).focusable())
        }
    }

    private companion object {
        const val SHELL = "shell"
        const val VIEWER = "viewer"
    }
}
