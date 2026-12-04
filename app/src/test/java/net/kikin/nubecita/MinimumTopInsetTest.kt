package net.kikin.nubecita

import androidx.core.graphics.Insets
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The top-inset floor's rule (nubecita-3aa1.16), in pixels. */
class MinimumTopInsetTest {
    private val floor = 36

    @Test
    fun `no top inset is raised to the floor`() {
        assertEquals(floor, flooredStatusBarTop(currentTop = 0, floor = floor, isInPip = false))
    }

    @Test
    fun `a top inset below the floor is raised to it`() {
        assertEquals(floor, flooredStatusBarTop(currentTop = floor - 1, floor = floor, isInPip = false))
    }

    @Test
    fun `a top inset at the floor is left alone`() {
        assertNull(flooredStatusBarTop(currentTop = floor, floor = floor, isInPip = false))
    }

    @Test
    fun `a status bar or caption bar above the floor is left alone`() {
        assertNull(flooredStatusBarTop(currentTop = 72, floor = floor, isInPip = false))
    }

    @Test
    fun `picture-in-picture gets no floor`() {
        assertNull(flooredStatusBarTop(currentTop = 0, floor = floor, isInPip = true))
    }

    @Test
    fun `API 30 and later write the status-bar type`() {
        assertTrue(writesStatusBarType(30))
        assertTrue(writesStatusBarType(37))
    }

    @Test
    fun `API 28 and 29 write the legacy system-window insets`() {
        assertFalse(writesStatusBarType(28))
        assertFalse(writesStatusBarType(29))
    }

    @Test
    fun `below API 30 only the top changes, so the keyboard's bottom is kept`() {
        // A split-screen half with the IME up: no top inset, an 800px bottom (keyboard).
        val raised = withSystemWindowTop(Insets.of(0, 0, 0, 800), top = floor)
        assertEquals(Insets.of(0, floor, 0, 800), raised)
    }
}
