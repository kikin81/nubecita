package net.kikin.nubecita.designsystem.input

import android.view.WindowManager.LayoutParams
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TextEntryPopupPropertiesTest {
    @Test
    fun `a key press on the XR keyboard is not reported to the popup as an outside touch`() {
        listOf(true, false).forEach { clippingEnabled ->
            assertEquals(0, textEntryPopupFlags(clippingEnabled) and LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        }
    }

    @Test
    fun `the popup takes keyboard focus and the touches around it in the app's window`() {
        val blocking = LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL
        listOf(true, false).forEach { clippingEnabled ->
            assertEquals(0, textEntryPopupFlags(clippingEnabled) and blocking)
        }
    }

    @Test
    fun `only an unclipped popup may leave the window bounds`() {
        assertEquals(0, textEntryPopupFlags(clippingEnabled = true))
        assertEquals(LayoutParams.FLAG_LAYOUT_NO_LIMITS, textEntryPopupFlags(clippingEnabled = false))
    }

    @Test
    fun `Back and a tap elsewhere in the app still dismiss`() {
        val properties = textEntryPopupProperties()
        assertTrue(properties.dismissOnBackPress)
        assertTrue(properties.dismissOnClickOutside)
    }
}
