package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class FeedChipIndicatorTest {
    // Three chips: 0 at 0..100, 1 at 108..188, 2 at 196..316.
    private val items = listOf(item(0, 0, 100), item(1, 108, 80), item(2, 196, 120))

    @Test
    fun settledPageCoversItsChip() {
        assertEquals(ChipIndicatorSpan(start = 108f, width = 80f), chipIndicatorSpan(1f, items))
    }

    @Test
    fun midSwipeInterpolatesStartAndWidth() {
        assertEquals(ChipIndicatorSpan(start = 54f, width = 90f), chipIndicatorSpan(0.5f, items))
        assertEquals(ChipIndicatorSpan(start = 174f, width = 110f), chipIndicatorSpan(1.75f, items))
    }

    @Test
    fun sitsOnTheVisibleChipWhenItsNeighbourIsOffScreen() {
        val onlyFirst = listOf(item(0, 0, 100))
        assertEquals(ChipIndicatorSpan(start = 0f, width = 100f), chipIndicatorSpan(0.4f, onlyFirst))
        val onlySecond = listOf(item(1, 108, 80))
        assertEquals(ChipIndicatorSpan(start = 108f, width = 80f), chipIndicatorSpan(0.4f, onlySecond))
    }

    @Test
    fun drawsNothingWhenNeitherChipIsVisible() {
        assertNull(chipIndicatorSpan(5.5f, items))
    }

    @Test
    fun overscrollBeforeTheFirstPageStaysOnTheFirstChip() {
        assertEquals(ChipIndicatorSpan(start = 0f, width = 100f), chipIndicatorSpan(-0.2f, items))
    }

    @Test
    fun outlineIsHiddenOnTheRestingPageAndFullOnePageAway() {
        assertEquals(0f, chipOutlineAlpha(index = 1, position = 1f))
        assertEquals(1f, chipOutlineAlpha(index = 0, position = 1f))
        assertEquals(1f, chipOutlineAlpha(index = 3, position = 1f))
    }

    @Test
    fun outlineFadesContinuouslyAcrossTheSwipeMidpoint() {
        // Leaving chip 0 for chip 1: chip 0's outline fades in, chip 1's fades out,
        // with no jump either side of the halfway point.
        assertEquals(0.25f, chipOutlineAlpha(index = 0, position = 0.25f))
        assertEquals(0.75f, chipOutlineAlpha(index = 1, position = 0.25f))
        assertEquals(0.49f, chipOutlineAlpha(index = 0, position = 0.49f), 1e-6f)
        assertEquals(0.51f, chipOutlineAlpha(index = 0, position = 0.51f), 1e-6f)
    }

    @Test
    fun outlineRoundsOffAsThePillArrives() {
        // A 32px tall chip: resting corners of 12px, fully round at 16px.
        assertEquals(12f, chipOutlineRadius(alpha = 1f, resting = 12f, height = 32f), 1e-6f)
        assertEquals(14f, chipOutlineRadius(alpha = 0.5f, resting = 12f, height = 32f), 1e-6f)
        assertEquals(16f, chipOutlineRadius(alpha = 0f, resting = 12f, height = 32f), 1e-6f)
    }

    @Test
    fun fullyVisibleChipDoesNotScrollTheRow() {
        // Viewport content end 400, trailing padding 16: chips 0..316 all fit.
        assertEquals(ChipReveal.None, chipReveal(1, items, viewportEndOffset = 400, afterContentPadding = 16))
        assertEquals(ChipReveal.None, chipReveal(2, items, viewportEndOffset = 400, afterContentPadding = 16))
    }

    @Test
    fun chipClippedAtTheEndScrollsOnlyFarEnoughToReveal() {
        // Chip 2 ends at 316; visible end is 300 - 16 = 284, so scroll 32px.
        assertEquals(ChipReveal.By(32f), chipReveal(2, items, viewportEndOffset = 300, afterContentPadding = 16))
    }

    @Test
    fun chipClippedAtTheStartScrollsBackByItsOverhang() {
        val scrolled = listOf(item(0, -40, 100), item(1, 68, 80))
        assertEquals(ChipReveal.By(-40f), chipReveal(0, scrolled, viewportEndOffset = 400, afterContentPadding = 16))
    }

    @Test
    fun chipNotLaidOutScrollsToIt() {
        assertEquals(ChipReveal.ToItem, chipReveal(7, items, viewportEndOffset = 400, afterContentPadding = 16))
    }

    private fun item(
        index: Int,
        offset: Int,
        size: Int,
    ): LazyListItemInfo =
        object : LazyListItemInfo {
            override val index = index
            override val key: Any = index
            override val offset = offset
            override val size = size
        }
}
