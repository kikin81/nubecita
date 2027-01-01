package net.kikin.nubecita.designsystem.spatial

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.isPlainPress
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import net.kikin.nubecita.designsystem.input.listKeyboardAnchor
import net.kikin.nubecita.designsystem.input.savedListFocus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * One panel of the workspace with a stand-in for the other window: which of the two a key reaches,
 * and where focus goes when F6 switches between them.
 */
@OptIn(ExperimentalTestApi::class)
class WorkspacePanelKeysTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val state = SpatialWorkspaceState()
    private val forwarded = mutableListOf<Int>()
    private var likes = 0
    private var showPosts by mutableStateOf(false)
    private var showSecond by mutableStateOf(true)

    private val listWindow =
        object : WorkspacePanelWindow {
            override val hasSystemFocus = false

            override fun dispatch(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) forwarded += event.keyCode
                return true
            }

            override fun takeFocus(byKey: Boolean) = Unit

            override fun parkFocus() = Unit
        }

    @Before
    fun setUp() {
        // The request to leave touch mode is ignored until the window has focus.
        val window = composeTestRule.activity.window.decorView
        composeTestRule.waitUntil(5_000) { window.hasWindowFocus() }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        composeTestRule.waitUntil(5_000) { !window.isInTouchMode }
        val anchors = KeyboardFocusAnchors()
        composeTestRule.setContent {
            Column(
                Modifier
                    .workspacePanelKeys(state, WorkspacePanel.Main, anchors)
                    .keyboardFocusAnchor(enabled = true, anchors = anchors)
                    .onKeyEvent { event -> event.isPlainPress(Key.L).also { if (it) likes++ } },
            ) {
                if (showPosts) {
                    LazyColumn(Modifier.height(144.dp).testTag(LIST).listKeyboardAnchor(enabled = true, anchors = anchors)) {
                        // Clickable like a post: unlike a plain focusable, it takes no focus in touch mode.
                        items(count = 3, key = { it }) { Box(Modifier.size(48.dp).testTag("$ITEM$it").clickable {}) }
                    }
                }
                LazyColumn(Modifier.height(96.dp).savedListFocus(anchors)) {
                    items(count = 2, key = { it }) { Box(Modifier.size(48.dp).testTag("$ROW$it").clickable {}) }
                }
                if (showSecond) Box(Modifier.size(48.dp).testTag(SECOND).focusable())
            }
        }
        // Posts load after the shell is on screen, and Compose attaches children before their parent:
        // only then is the list the newest anchor.
        composeTestRule.runOnIdle { showPosts = true }
        composeTestRule.waitForIdle()
    }

    // setInTouchMode is device-wide: put it back so later tests (and the device) see touch mode.
    @After
    fun restoreTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @Test
    fun f6_sendsKeysToTheOtherPanel_andReturnsToTheSameElement() {
        openList()
        second().requestFocus()

        press(Key.F6)
        second().assertIsNotFocused()
        press(Key.L)
        assertEquals(listOf(KeyEvent.KEYCODE_L), forwarded)
        assertEquals(0, likes)

        press(Key.F6)
        second().assertIsFocused()
        press(Key.L)
        assertEquals(1, likes)
        assertEquals(1, forwarded.size)
    }

    @Test
    fun f6_returnsToTheSameItemOfAList() {
        openList()
        item().requestFocus()

        press(Key.F6)
        item().assertIsNotFocused()
        press(Key.F6)

        item().assertIsFocused()
    }

    // A list without j and k, such as the notifications.
    @Test
    fun f6_returnsToTheSameItemOfAnyListThatSavesIt() {
        openList()
        composeTestRule.onNodeWithTag("${ROW}1").requestFocus()

        press(Key.F6)
        press(Key.F6)

        composeTestRule.onNodeWithTag("${ROW}1").assertIsFocused()
    }

    // The composer, opened from the list with a pointer: whoever opens it wants to type in it.
    @Test
    fun aScreenThatAsksForTheKeys_getsThem() {
        openList()
        press(Key.F6)

        composeTestRule.runOnIdle { state.giveKeysToMainPanel() }
        press(Key.L)

        assertEquals(1, likes)
        assertEquals(emptyList<Int>(), forwarded)
    }

    @Test
    fun contentThatTakesFocus_getsTheKeysBack() {
        openList()
        press(Key.F6)

        second().requestFocus()
        press(Key.L)

        assertEquals(1, likes)
        assertEquals(emptyList<Int>(), forwarded)
    }

    @Test
    fun forwardedKey_leavesTouchMode() {
        openList()
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        val window = composeTestRule.activity.window.decorView
        composeTestRule.waitUntil { window.isInTouchMode }

        // Arrives in the list's window; only that one has left touch mode.
        composeTestRule.runOnIdle { state.keys.onKey(WorkspacePanel.List, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_J)) }

        composeTestRule.onNodeWithTag("${ITEM}0").assertIsFocused()
    }

    @Test
    fun focusedElementThatLeaves_handsFocusToTheAnchor() {
        openList()
        second().requestFocus()

        composeTestRule.runOnIdle { showSecond = false }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(LIST).assertIsFocused()
        assertEquals(WorkspacePanel.Main, state.keys.active)
    }

    @Test
    fun aSinglePanel_isLeftAlone() {
        second().requestFocus()

        press(Key.F6)
        press(Key.L)

        second().assertIsFocused()
        assertEquals(1, likes)
    }

    private fun openList() = composeTestRule.runOnIdle { state.keys.attach(WorkspacePanel.List, listWindow) }

    private fun press(key: Key) {
        composeTestRule.onRoot().performKeyInput { pressKey(key) }
        composeTestRule.waitForIdle()
    }

    private fun item() = composeTestRule.onNodeWithTag("${ITEM}1")

    private fun second() = composeTestRule.onNodeWithTag(SECOND)

    private companion object {
        const val SECOND = "second"
        const val LIST = "list"
        const val ITEM = "item"
        const val ROW = "row"
    }
}
