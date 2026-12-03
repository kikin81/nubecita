package net.kikin.nubecita.core.common.input

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TabKeyTest {
    // Arguments: key, type, isShiftPressed, isOtherModifierPressed
    @Test fun `tab down moves focus forward`() = assertEquals(FocusDirection.Next, tabFocusDirection(Key.Tab, KeyDown, false, false))

    @Test fun `shift tab down moves focus back`() = assertEquals(FocusDirection.Previous, tabFocusDirection(Key.Tab, KeyDown, true, false))

    @Test fun `tab up is left alone`() = assertNull(tabFocusDirection(Key.Tab, KeyUp, false, false))

    @Test fun `ctrl or alt or meta tab is left alone`() = assertNull(tabFocusDirection(Key.Tab, KeyDown, false, true))

    @Test fun `ctrl shift tab is left alone`() = assertNull(tabFocusDirection(Key.Tab, KeyDown, true, true))

    @Test fun `enter is left alone`() = assertNull(tabFocusDirection(Key.Enter, KeyDown, false, false))

    @Test fun `arrow keys are left alone`() = assertNull(tabFocusDirection(Key.DirectionRight, KeyDown, false, false))

    @Test fun `printable keys are left alone`() = assertNull(tabFocusDirection(Key.A, KeyDown, false, false))
}
