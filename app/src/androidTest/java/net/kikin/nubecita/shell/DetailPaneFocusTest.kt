package net.kikin.nubecita.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.launch
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import net.kikin.nubecita.designsystem.input.listKeyboardAnchor
import net.kikin.nubecita.shell.adaptive.DetailPaneFocus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The detail pane keeps keyboard focus when the element it focused leaves composition
 * (nubecita-5j0u). Mirrors the device failure: a feed card in the list pane opens a
 * thread in the detail pane, focus moves to the thread's Back button, the thread loads
 * and its toolbar is rebuilt (a new Back button), Compose clears focus, and the shell's
 * `KeyboardFocusAnchors.restore()` runs. Without the pane's own anchor, restore picked
 * the feed list (an older anchor in the list pane).
 *
 * The host reproduces `MainShell`'s keyboard wiring: a shell anchor that restores on focus
 * loss, a `listKeyboardAnchor` list in the first pane, and [DetailPaneFocus] around the
 * detail entry in the second.
 */
@RunWith(AndroidJUnit4::class)
class DetailPaneFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private var showDetail by mutableStateOf(false)
    private var threadLoaded by mutableStateOf(false)
    private val cardFocus = FocusRequester()
    private lateinit var inputModeManager: InputModeManager

    @Test
    fun keyboardFocusStaysInTheDetailPaneWhenItsFocusedElementIsRebuilt() {
        setUpPanes()
        rule.runOnIdle { assertTrue(inputModeManager.requestInputMode(InputMode.Keyboard)) }
        rule.runOnIdle { cardFocus.requestFocus() }
        rule.onNodeWithTag(CARD).assertIsFocused()

        rule.runOnIdle { showDetail = true }
        rule.onNodeWithTag(BACK_LOADING).assertIsFocused()

        rule.runOnIdle { threadLoaded = true }
        rule.onNodeWithTag(BACK_LOADED).assertIsFocused()
    }

    @Test
    fun touchModeLeavesFocusWhereItWas() {
        setUpPanes()
        rule.runOnIdle { assertTrue(inputModeManager.requestInputMode(InputMode.Touch)) }
        rule.runOnIdle { cardFocus.requestFocus() }
        rule.onNodeWithTag(CARD).assertIsFocused()

        rule.runOnIdle { showDetail = true }
        rule.onNodeWithTag(CARD).assertIsFocused()
    }

    private fun setUpPanes() {
        rule.setContent {
            inputModeManager = LocalInputModeManager.current
            val anchors = remember { KeyboardFocusAnchors() }
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalKeyboardFocusAnchors provides anchors) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .onFocusChanged { if (!it.hasFocus) scope.launch { anchors.restore() } }
                            .keyboardFocusAnchor(enabled = true, anchors = anchors),
                ) {
                    Column(modifier = Modifier.weight(1f).listKeyboardAnchor(enabled = true, anchors = anchors)) {
                        Box(
                            modifier =
                                Modifier
                                    .size(48.dp)
                                    .testTag(CARD)
                                    .focusRequester(cardFocus)
                                    .focusable(),
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        if (showDetail) {
                            DetailPaneFocus(contentKey = "thread") {
                                // Two call sites, like PostDetailTopBar's loading and loaded
                                // branches: loading the thread replaces the Back button node.
                                if (threadLoaded) {
                                    Box(modifier = Modifier.size(48.dp).testTag(BACK_LOADED).focusable())
                                } else {
                                    Box(modifier = Modifier.size(48.dp).testTag(BACK_LOADING).focusable())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val CARD = "card"
        const val BACK_LOADING = "back-loading"
        const val BACK_LOADED = "back-loaded"
    }
}
