package net.kikin.nubecita.shell.adaptive

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.core.common.navigation.adaptiveSheet
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class OnePageEntryTest {
    @Test
    fun `a route without a pane fills the window`() {
        assertTrue(fillsTheWindow(emptyMap(), isExpanded = true))
        assertTrue(fillsTheWindow(emptyMap(), isExpanded = false))
    }

    @Test
    fun `a route in a pane does not`() {
        assertFalse(fillsTheWindow(ListDetailSceneStrategy.listPane(), isExpanded = true))
        assertFalse(fillsTheWindow(ListDetailSceneStrategy.detailPane(), isExpanded = true))
    }

    @Test
    fun `a dialog route fills the window only while it is too narrow for a card`() {
        assertFalse(fillsTheWindow(adaptiveDialog(), isExpanded = true))
        assertTrue(fillsTheWindow(adaptiveDialog(), isExpanded = false))
    }

    @Test
    fun `a sheet route never does`() {
        assertFalse(fillsTheWindow(adaptiveSheet(), isExpanded = true))
        assertFalse(fillsTheWindow(adaptiveSheet(), isExpanded = false))
    }
}
