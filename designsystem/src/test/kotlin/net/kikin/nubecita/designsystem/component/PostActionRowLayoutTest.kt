package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.unit.Constraints
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The width each post action cell is offered. Widths are in pixels at a 1.5x
 * density (an icon-only cell is 30dp = 45px). The six cells are reply, repost,
 * like (with counts), bookmark, share and overflow (icon-only).
 */
internal class PostActionRowLayoutTest {
    private val iconOnly = 45
    private val counted = listOf(72, 63, 72, 45, 45, 45)

    /**
     * Replays the measure loop. A cell offered at least its natural width takes
     * it; one offered less drops its count (and then padding), as PostStat does.
     */
    private fun offered(
        rowWidth: Int,
        natural: List<Int>,
    ): List<Int> {
        val reserve = postActionCellReserve(iconOnly, Constraints(maxWidth = rowWidth), natural.size)
        var remaining = rowWidth
        return natural.mapIndexed { index, width ->
            val max = postActionCellMaxWidth(remaining, cellsAfter = natural.size - 1 - index, reserve = reserve)
            remaining -= if (width <= max) width else minOf(iconOnly, max)
            max
        }
    }

    private fun assertEveryCellGetsItsNaturalWidth(rowWidth: Int) {
        offered(rowWidth, counted).zip(counted).forEach { (max, width) ->
            assertTrue(max >= width, "row $rowWidth: offered $max < natural $width")
        }
    }

    @Test
    fun `a phone-width row offers every cell at least its natural width`() {
        // 360dp card: a 268dp (402px) row, counts 12 / 4 / 86.
        assertEveryCellGetsItsNaturalWidth(rowWidth = 402)
    }

    @Test
    fun `a row that only just fits still offers every cell its natural width`() {
        assertEveryCellGetsItsNaturalWidth(rowWidth = counted.sum())
    }

    @Test
    fun `a 250dp card keeps room for the overflow cell`() {
        // 250dp card: a 158dp (237px) row, less than six icon-only cells (270px).
        val reserve = postActionCellReserve(iconOnly, Constraints(maxWidth = 237), 6)
        assertEquals(237 / 6, reserve)
        offered(rowWidth = 237, natural = counted).forEach { assertTrue(it >= reserve, "offered $it") }
    }

    @Test
    fun `counts give way from the first cell that no longer fits`() {
        // A 200dp (300px) row: reply keeps its count, repost and like drop theirs,
        // and the icon-only cells all get their full 45px.
        assertEquals(listOf(75, 48, 48, 48, 48, 48), offered(rowWidth = 300, natural = counted))
    }

    @Test
    fun `an unbounded row offers unbounded cells`() {
        val reserve = postActionCellReserve(iconOnly, Constraints(), 6)
        assertEquals(iconOnly, reserve)
        assertEquals(Constraints.Infinity, postActionCellMaxWidth(Constraints.Infinity, cellsAfter = 5, reserve = reserve))
    }
}
