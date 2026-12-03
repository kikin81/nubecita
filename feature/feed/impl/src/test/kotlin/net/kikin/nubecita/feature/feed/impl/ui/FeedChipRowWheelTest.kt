package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.ui.geometry.Offset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * [sidewaysWheelDelta]: a mouse's vertical wheel scrolls the feed chip row
 * sideways, so a narrow pane's hidden chips and [+] stay reachable without a
 * horizontal wheel (nubecita-3aa1.7).
 */
class FeedChipRowWheelTest {
    @Test
    fun `wheel down moves toward the end of the row`() = assertEquals(64f, sidewaysWheelDelta(Offset(0f, 1f), pxPerTick = 64f))

    @Test
    fun `wheel up moves back toward the start`() = assertEquals(-128f, sidewaysWheelDelta(Offset(0f, -2f), pxPerTick = 64f))

    @Test
    fun `a horizontal wheel is left to the row's own scrolling`() {
        assertNull(sidewaysWheelDelta(Offset(1f, 0f), pxPerTick = 64f))
        assertNull(sidewaysWheelDelta(Offset(1f, 1f), pxPerTick = 64f))
    }

    @Test
    fun `no or broken scroll does nothing`() {
        assertNull(sidewaysWheelDelta(Offset.Zero, pxPerTick = 64f))
        assertNull(sidewaysWheelDelta(Offset(0f, Float.NaN), pxPerTick = 64f))
    }
}
