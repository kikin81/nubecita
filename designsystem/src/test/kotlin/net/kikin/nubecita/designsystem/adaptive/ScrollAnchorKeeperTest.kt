package net.kikin.nubecita.designsystem.adaptive

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The bookkeeping that keeps a list on the reader's row across size changes
 * (nubecita-3aa1.6). Each test walks the measure passes the modifier drives:
 * `onResize` with the layout before the change, then `afterMeasure` for every
 * pass until it stops asking for a position.
 */
internal class ScrollAnchorKeeperTest {
    @Test
    fun `a row that got shorter than the offset is brought back and kept at the same fraction`() {
        // Thread pane, 1380dp -> 560dp: row 1 was 1200px tall and the reader was
        // 900px into it. At 560dp it is 600px, so the list slid to row 2.
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 1, offset = 900, rowSize = 1200, itemCount = 9)

        val bringBack = keeper.afterMeasure(index = 2, offset = 300, itemCount = 9, scrolling = false) { if (it == 2) 500 else null }
        assertEquals(ScrollRequest(1, 0), bringBack)

        val apply = keeper.afterMeasure(index = 1, offset = 0, itemCount = 9, scrolling = false) { if (it == 1) 600 else null }
        assertEquals(ScrollRequest(1, 450), apply)
        assertFalse(keeper.isRestoring)

        // Back to 1380dp: the fraction comes back too.
        keeper.onResize(index = 1, offset = 450, rowSize = 600, itemCount = 9)
        assertEquals(
            ScrollRequest(1, 900),
            keeper.afterMeasure(index = 1, offset = 450, itemCount = 9, scrolling = false) { 1200 },
        )
    }

    @Test
    fun `a list fitted to its end gets the reader's own position back when the size returns`() {
        // Notifications at the end in landscape: row 4, 177px into a 400px row.
        // Portrait is taller, so the list can only start at row 2.
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 4, offset = 177, rowSize = 400, itemCount = 10)
        assertEquals(
            ScrollRequest(4, 177),
            keeper.afterMeasure(index = 2, offset = 158, itemCount = 10, scrolling = false) { 400 },
        )

        // The list fits the request to its end again. Back to landscape: the
        // reader's position, not the fitted one, is asked for.
        keeper.onResize(index = 2, offset = 158, rowSize = 400, itemCount = 10)
        assertEquals(
            ScrollRequest(4, 177),
            keeper.afterMeasure(index = 2, offset = 158, itemCount = 10, scrolling = false) { 400 },
        )
    }

    @Test
    fun `several passes with different sizes keep the first position`() {
        // A rotation under a lookahead scope measures the list at the old and
        // the new width alternately within one frame.
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 4, offset = 177, rowSize = 400, itemCount = 10)
        keeper.afterMeasure(index = 2, offset = 158, itemCount = 10, scrolling = false) { 400 }
        keeper.onResize(index = 4, offset = 177, rowSize = 400, itemCount = 10)
        keeper.afterMeasure(index = 2, offset = 317, itemCount = 10, scrolling = false) { 400 }
        keeper.onResize(index = 2, offset = 317, rowSize = 400, itemCount = 10)
        assertEquals(
            ScrollRequest(4, 177),
            keeper.afterMeasure(index = 2, offset = 317, itemCount = 10, scrolling = false) { 400 },
        )
    }

    @Test
    fun `once the reader scrolls, the position they leave is the one kept`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 4, offset = 177, rowSize = 400, itemCount = 10)
        keeper.afterMeasure(index = 2, offset = 158, itemCount = 10, scrolling = false) { 400 }

        keeper.forget()
        // The reader scrolled to row 1, 100px in, then the size changed again.
        keeper.onResize(index = 1, offset = 100, rowSize = 400, itemCount = 10)
        assertEquals(
            ScrollRequest(1, 100),
            keeper.afterMeasure(index = 2, offset = 0, itemCount = 10, scrolling = false) { 400 },
        )
    }

    @Test
    fun `rows added above the anchor while the count stays the same are followed by key`() {
        // A refresh replaced a row above the anchor: same count, the anchor row
        // is now one index lower and still on screen.
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 4, offset = 177, rowSize = 400, itemCount = 10, key = "diego") { null }
        keeper.afterMeasure(index = 2, offset = 158, itemCount = 10, scrolling = false) { 400 }

        keeper.onResize(index = 3, offset = 0, rowSize = 400, itemCount = 10) { if (it == "diego") 5 else null }
        assertEquals(
            ScrollRequest(5, 177),
            keeper.afterMeasure(index = 3, offset = 0, itemCount = 10, scrolling = false) { 400 },
        )
    }

    @Test
    fun `a position that still fits asks for nothing`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 3, offset = 0, rowSize = 400, itemCount = 10)
        assertNull(keeper.afterMeasure(index = 3, offset = 0, itemCount = 10, scrolling = false) { 300 })
        assertFalse(keeper.isRestoring)
    }

    @Test
    fun `the reader scrolling mid-restore wins`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 1, offset = 900, rowSize = 1200, itemCount = 9)
        assertNull(keeper.afterMeasure(index = 2, offset = 300, itemCount = 9, scrolling = true) { 500 })
        assertFalse(keeper.isRestoring)
    }

    @Test
    fun `rows that changed under the anchor leave the list alone and start a new anchor`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 8, offset = 10, rowSize = 100, itemCount = 10)
        assertNull(keeper.afterMeasure(index = 0, offset = 0, itemCount = 3, scrolling = false) { 100 })
        assertFalse(keeper.isRestoring)

        keeper.onResize(index = 0, offset = 50, rowSize = 100, itemCount = 3)
        assertEquals(
            ScrollRequest(0, 25),
            keeper.afterMeasure(index = 0, offset = 10, itemCount = 3, scrolling = false) { 50 },
        )
    }

    @Test
    fun `an empty list has nothing to keep`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 0, offset = 0, rowSize = null, itemCount = 0)
        assertFalse(keeper.isRestoring)
    }

    @Test
    fun `a pass that still reports the old layout is waited out`() {
        // Seen on the desktop under the shell's lookahead: the pass after the
        // request reports the requested position but the old visible rows.
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 1, offset = 1067, rowSize = 1810, itemCount = 9)
        assertEquals(ScrollRequest(1, 0), keeper.afterMeasure(index = 2, offset = 271, itemCount = 9, scrolling = false) { null })
        keeper.onResize(index = 1, offset = 0, rowSize = null, itemCount = 9)
        assertNull(keeper.afterMeasure(index = 1, offset = 0, itemCount = 9, scrolling = false) { null })
        assertTrue(keeper.isRestoring)
        assertEquals(
            ScrollRequest(1, 707),
            keeper.afterMeasure(index = 1, offset = 0, itemCount = 9, scrolling = false) { 1200 },
        )
    }

    @Test
    fun `an anchor row that never lays out is given up instead of asked for forever`() {
        val keeper = ScrollAnchorKeeper()
        keeper.onResize(index = 1, offset = 900, rowSize = 1200, itemCount = 9)
        assertEquals(ScrollRequest(1, 0), keeper.afterMeasure(index = 2, offset = 300, itemCount = 9, scrolling = false) { null })
        repeat(3) { assertNull(keeper.afterMeasure(index = 1, offset = 0, itemCount = 9, scrolling = false) { null }) }
        assertTrue(keeper.isRestoring)
        assertNull(keeper.afterMeasure(index = 1, offset = 0, itemCount = 9, scrolling = false) { null })
        assertFalse(keeper.isRestoring)
    }
}
