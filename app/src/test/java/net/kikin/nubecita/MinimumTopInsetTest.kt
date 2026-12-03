package net.kikin.nubecita

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
}
