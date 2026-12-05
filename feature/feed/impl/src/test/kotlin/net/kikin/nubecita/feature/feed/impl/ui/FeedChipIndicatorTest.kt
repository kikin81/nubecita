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
