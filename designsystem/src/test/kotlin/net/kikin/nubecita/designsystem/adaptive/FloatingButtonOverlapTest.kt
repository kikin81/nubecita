package net.kikin.nubecita.designsystem.adaptive

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Whether a row sits under the floating button (nubecita-96l4.1.5). The button's
 * strip, in a 1000px list with 40px of bottom padding, 16px edge spacing and a 56px
 * button, runs from 888px to 944px.
 */
internal class FloatingButtonOverlapTest {
    private fun covers(
        top: Int,
        bottom: Int,
    ) = floatingButtonCovers(
        rowTop = top,
        rowBottom = bottom,
        containerHeight = 1000,
        bottomPadding = 40,
        edgeSpacing = 16,
        buttonHeight = 56,
    )

    @Test
    fun `a row across the button's strip is covered`() {
        assertTrue(covers(top = 850, bottom = 950))
        assertTrue(covers(top = 900, bottom = 930))
    }

    @Test
    fun `a row reaching into the strip from either side is covered`() {
        assertTrue(covers(top = 800, bottom = 889))
        assertTrue(covers(top = 943, bottom = 1000))
    }

    @Test
    fun `a row above or below the strip is not covered`() {
        assertFalse(covers(top = 700, bottom = 888))
        assertFalse(covers(top = 944, bottom = 1000))
    }
}
