package net.kikin.nubecita.core.common.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChromeActivityKeyTest {
    private fun activity(
        key: Key,
        type: androidx.compose.ui.input.key.KeyEventType = KeyDown,
        isRepeat: Boolean = false,
        isChromeVisible: Boolean = true,
    ) = isChromeActivityKey(key, type, isRepeat, isChromeVisible)

    @Test fun `a key press is chrome activity`() {
        assertTrue(activity(Key.Tab))
        assertTrue(activity(Key.DirectionRight))
        assertTrue(activity(Key.A))
    }

    @Test fun `key up is not chrome activity`() = assertFalse(activity(Key.Tab, type = KeyUp))

    @Test fun `esc and back close the viewer instead of showing the chrome`() {
        assertFalse(activity(Key.Escape))
        assertFalse(activity(Key.Back))
        assertFalse(activity(Key.Escape, isChromeVisible = false))
    }

    @Test fun `auto repeat with the chrome up is not activity`() = assertFalse(activity(Key.DirectionRight, isRepeat = true))

    @Test fun `auto repeat with the chrome hidden still shows it`() = assertTrue(activity(Key.DirectionRight, isRepeat = true, isChromeVisible = false))

    @Test fun `a modifier key on its own is not chrome activity`() {
        assertFalse(activity(Key.CtrlLeft))
        assertFalse(activity(Key.CtrlRight, isChromeVisible = false))
        assertFalse(activity(Key.ShiftLeft))
        assertFalse(activity(Key.AltRight))
        assertFalse(activity(Key.MetaLeft))
    }
}
