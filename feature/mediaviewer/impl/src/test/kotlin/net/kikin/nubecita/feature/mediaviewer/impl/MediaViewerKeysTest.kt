package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MediaViewerKeysTest {
    private fun page(
        key: Key,
        type: androidx.compose.ui.input.key.KeyEventType = KeyDown,
        isModifierPressed: Boolean = false,
        isAtMinZoom: Boolean = true,
        isRtl: Boolean = false,
        currentPage: Int = 1,
        pageCount: Int = 4,
    ) = arrowKeyPage(key, type, isModifierPressed, isAtMinZoom, isRtl, currentPage, pageCount)

    @Test fun `right goes to the next page`() = assertEquals(2, page(Key.DirectionRight))

    @Test fun `left goes to the previous page`() = assertEquals(0, page(Key.DirectionLeft))

    @Test fun `right to left layouts mirror the arrows`() {
        assertEquals(0, page(Key.DirectionRight, isRtl = true))
        assertEquals(2, page(Key.DirectionLeft, isRtl = true))
    }

    @Test fun `zoomed image leaves the arrows to panning`() {
        assertNull(page(Key.DirectionRight, isAtMinZoom = false))
        assertNull(page(Key.DirectionLeft, isAtMinZoom = false))
    }

    @Test fun `no page past either end`() {
        assertNull(page(Key.DirectionRight, currentPage = 3))
        assertNull(page(Key.DirectionLeft, currentPage = 0))
    }

    @Test fun `single image never pages`() = assertNull(page(Key.DirectionRight, currentPage = 0, pageCount = 1))

    @Test fun `key up does not page`() = assertNull(page(Key.DirectionRight, type = KeyUp))

    @Test fun `a held modifier leaves the arrow alone`() = assertNull(page(Key.DirectionRight, isModifierPressed = true))

    @Test fun `up and down do not page`() {
        assertNull(page(Key.DirectionUp))
        assertNull(page(Key.DirectionDown))
    }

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
