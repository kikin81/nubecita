package net.kikin.nubecita.feature.feed.impl.ui

import net.kikin.nubecita.core.feedcache.CachedFeedRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class FeedListStateTest {
    /** Rows whose keys are known without fixtures: a seam's key is its position. */
    private fun rows(vararg positions: Int): List<CachedFeedRow> = positions.map { CachedFeedRow.Seam(position = it, exhausted = false) }

    /** A state as rememberSaveable hands it back: saved at [index] / [offset], resting on [key]. */
    private fun restored(
        index: Int,
        offset: Int,
        key: String?,
    ): FeedListState = checkNotNull(FeedListState.Saver.restore(listOf(index, offset, key)))

    @Test
    fun `a restored list goes back to its saved row in a window that starts elsewhere`() {
        // Saved resting on the row at index 10 of the old window. The window it
        // comes back to starts lower, so index 10 would be another row.
        val state = restored(index = 10, offset = 42, key = "seam:30")

        state.restoreOnto(rows(25, 26, 27, 28, 29, 30, 31), leadingItems = 1)

        // Row 30 is the sixth paged row, behind one header.
        assertEquals(6, state.lazyListState.firstVisibleItemIndex)
        assertEquals(42, state.lazyListState.firstVisibleItemScrollOffset)
        assertFalse(state.isRestorePending)
    }

    @Test
    fun `nothing loaded yet keeps the restore waiting`() {
        val state = restored(index = 10, offset = 0, key = "seam:30")

        state.restoreOnto(emptyList(), leadingItems = 0)

        assertTrue(state.isRestorePending)
        assertEquals(10, state.lazyListState.firstVisibleItemIndex)
    }

    @Test
    fun `a row missing from the first window leaves the index alone, and is not chased later`() {
        val state = restored(index = 3, offset = 0, key = "seam:30")

        state.restoreOnto(rows(0, 1, 2, 3, 4), leadingItems = 0)
        assertFalse(state.isRestorePending)
        assertEquals(3, state.lazyListState.firstVisibleItemIndex)

        // The row arriving later must not pull the reader away from where they are now.
        state.restoreOnto(rows(0, 1, 2, 30), leadingItems = 0)
        assertEquals(3, state.lazyListState.firstVisibleItemIndex)
    }

    @Test
    fun `a fresh list has nothing to restore`() {
        assertFalse(FeedListState().isRestorePending)
    }
}
