package net.kikin.nubecita.designsystem.spatial

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.listKeyboardAnchor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The companion is there beside whatever the user is doing: it gets the keys when asked to only. */
class WorkspaceCompanionPanelTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val state = SpatialWorkspaceState()
    private var showPosts by mutableStateOf(false)

    private val listWindow =
        object : WorkspacePanelWindow {
            override val hasSystemFocus = false

            override fun dispatch(event: KeyEvent) = true

            override fun takeFocus(byKey: Boolean) = Unit

            override fun parkFocus() = Unit
        }

    @Before
    fun setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        state.keys.attach(WorkspacePanel.List, listWindow)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalKeyboardFocusAnchors provides KeyboardFocusAnchors()) {
                WorkspaceSideWindow(state, WorkspacePanel.Companion) { keys ->
                    Column(Modifier.size(192.dp).then(keys)) {
                        Box(Modifier.size(48.dp).testTag(CHIP).clickable {})
                        if (showPosts) {
                            LazyColumn(
                                Modifier
                                    .height(144.dp)
                                    .testTag(LIST)
                                    .listKeyboardAnchor(enabled = true, anchors = LocalKeyboardFocusAnchors.current),
                            ) {
                                items(count = 3) { Box(Modifier.size(48.dp).clickable {}) }
                            }
                        }
                    }
                }
            }
        }
        composeTestRule.runOnIdle { state.keys.activate(WorkspacePanel.List) }
    }

    // setInTouchMode is device-wide: put it back so later tests (and the device) see touch mode.
    @After
    fun restoreTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @Test
    fun aListThatLoads_leavesTheKeysWhereTheyAre() {
        composeTestRule.runOnIdle { showPosts = true }
        composeTestRule.waitForIdle()

        assertEquals(WorkspacePanel.List, state.keys.active)
    }

    @Test
    fun aListThatLoaded_isFocusedWithThePanel() {
        composeTestRule.runOnIdle { showPosts = true }

        composeTestRule.runOnIdle { state.keys.activate(WorkspacePanel.Companion) }

        composeTestRule.onNodeWithTag(LIST).assertIsFocused()
    }

    // The key arrives in the list's window, and only that one leaves touch mode by itself.
    @Test
    fun f6_afterAClick_focusesTheFirstElement() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val window = composeTestRule.activity.window.decorView
        composeTestRule.waitUntil { window.isInTouchMode }

        composeTestRule.runOnIdle { state.keys.onKey(WorkspacePanel.List, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F6)) }

        composeTestRule.onNodeWithTag(CHIP).assertIsFocused()
    }

    private companion object {
        const val CHIP = "chip"
        const val LIST = "list"
    }
}
