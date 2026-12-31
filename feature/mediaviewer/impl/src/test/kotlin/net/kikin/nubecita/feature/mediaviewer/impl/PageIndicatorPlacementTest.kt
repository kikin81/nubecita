package net.kikin.nubecita.feature.mediaviewer.impl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PageIndicatorPlacementTest {
    @Test
    fun `the page indicator is in the middle when there is room`() {
        assertEquals(172, pageIndicatorX(width = 400, indicator = 56, end = 140, gap = 8))
    }

    @Test
    fun `it moves toward the close button before it touches the other controls`() {
        assertEquals(76, pageIndicatorX(width = 304, indicator = 56, end = 164, gap = 8))
    }
}
