package net.kikin.nubecita.feature.search.impl.ui

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * When the Search and hashtag result tabs stay a fixed row and when they turn
 * scrollable (nubecita-3aa1.7). Pixels at a 1.5x density: 32dp of tab text
 * padding is 48px; "People" in titleSmall is about 45dp (68px).
 */
class FittingSecondaryTabRowTest {
    private val padding = 48
    private val english = listOf(55, 68, 56, 56)

    @Test
    fun `four English tabs fit a phone-width row`() {
        // 360dp = 540px: 135px a tab.
        assertTrue(tabLabelsFitOneLine(rowWidthPx = 540, labelWidthsPx = english, tabTextPaddingPx = padding))
    }

    @Test
    fun `four English tabs do not fit a 280dp row`() {
        // 280dp = 420px: 105px a tab, People needs 116.
        assertFalse(tabLabelsFitOneLine(rowWidthPx = 420, labelWidthsPx = english, tabTextPaddingPx = padding))
    }

    @Test
    fun `one long label is enough to make the row scroll`() {
        // "Publicaciones" (about 95dp) in a 412dp row.
        assertFalse(tabLabelsFitOneLine(rowWidthPx = 618, labelWidthsPx = listOf(143, 84, 56, 87), tabTextPaddingPx = padding))
    }

    @Test
    fun `a label exactly filling its tab fits`() {
        // 200px tabs, 56 + 144 = 200.
        assertTrue(tabLabelsFitOneLine(rowWidthPx = 400, labelWidthsPx = listOf(56, 56), tabTextPaddingPx = padding * 3))
        assertFalse(tabLabelsFitOneLine(rowWidthPx = 400, labelWidthsPx = listOf(57, 56), tabTextPaddingPx = padding * 3))
    }

    @Test
    fun `an unmeasured row keeps the fixed tabs`() {
        assertTrue(tabLabelsFitOneLine(rowWidthPx = 0, labelWidthsPx = english, tabTextPaddingPx = padding))
        assertTrue(tabLabelsFitOneLine(rowWidthPx = 420, labelWidthsPx = emptyList(), tabTextPaddingPx = padding))
    }
}
