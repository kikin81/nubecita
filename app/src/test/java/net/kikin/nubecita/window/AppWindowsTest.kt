package net.kikin.nubecita.window

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppWindowsTest {
    @Test
    fun `an ordinary phone is not offered windows`() = assertFalse(offers(displaySmallestWidthDp = 448))

    @Test
    fun `a tablet or desktop display is`() = assertTrue(offers(displaySmallestWidthDp = 600))

    @Test
    fun `a foldable is, folded too`() = assertTrue(offers(displaySmallestWidthDp = 384, hasHinge = true))

    @Test
    fun `Android XR is in Home Space`() = assertTrue(offers(displaySmallestWidthDp = 400, isXr = true))

    @Test
    fun `Full Space is not, one app has the room to itself`() = assertFalse(offers(displaySmallestWidthDp = 1024, isXr = true, isFullSpace = true))

    private fun offers(
        displaySmallestWidthDp: Int,
        hasHinge: Boolean = false,
        isXr: Boolean = false,
        isFullSpace: Boolean = false,
    ) = offersNewWindows(displaySmallestWidthDp, hasHinge, isXr, isFullSpace)
}
