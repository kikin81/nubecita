package net.kikin.nubecita.shell.adaptive

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.input.InputMode
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the rule for moving focus into a newly shown pane (nubecita-5j0u): only a
 * keyboard / D-pad user gets the focus move, so touch keeps the nubecita-uapw fix
 * (no focus move, no IME on fold / unfold); and only entries tagged `detailPane()`
 * get the wrapper, never a list, a dialog or an untagged route.
 */
class PaneFocusTest {
    @Test
    fun `keyboard mode and a newly shown pane moves focus`() {
        assertTrue(shouldMoveFocusIntoNewPane(inputMode = InputMode.Keyboard, paneWasJustShown = true))
    }

    @Test
    fun `touch mode never moves focus`() {
        assertFalse(shouldMoveFocusIntoNewPane(inputMode = InputMode.Touch, paneWasJustShown = true))
    }

    @Test
    fun `keyboard mode without a newly shown pane does not move focus`() {
        assertFalse(shouldMoveFocusIntoNewPane(inputMode = InputMode.Keyboard, paneWasJustShown = false))
    }

    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Test
    fun `only detail-pane metadata counts as a detail-pane entry`() {
        assertTrue(isDetailPaneEntry(ListDetailSceneStrategy.detailPane()))
        assertTrue(isDetailPaneEntry(ListDetailSceneStrategy.detailPane(sceneKey = "chats")))
        assertFalse(isDetailPaneEntry(ListDetailSceneStrategy.listPane()))
        assertFalse(isDetailPaneEntry(ListDetailSceneStrategy.extraPane()))
        assertFalse(isDetailPaneEntry(adaptiveDialog()))
        assertFalse(isDetailPaneEntry(emptyMap()))
    }
}
