package net.kikin.nubecita.feature.mediaviewer.impl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PageIndicatorPlacementTest {
    @Test
    fun `the page indicator is in the middle when there is room`() {
        assertEquals(172, pageIndicatorX(width = 400, close = 48, indicator = 56, end = 140, gap = 8))
    }

    @Test
    fun `it moves toward the close button before it touches the other controls`() {
        assertEquals(76, pageIndicatorX(width = 304, close = 48, indicator = 56, end = 164, gap = 8))
    }

    /** "2 / 10" at twice the font size, in the narrowest window. */
    @Test
    fun `it has no place beside the buttons when it would lie over the close button`() {
        assertNull(pageIndicatorX(width = 304, close = 48, indicator = 90, end = 164, gap = 8))
    }
}
