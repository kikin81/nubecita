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
    fun `a row with room for it gives every cell a 48dp touch target`() {
        // The tablet Search result (nubecita-96l4.1.5), at 2x: a 302dp (604px) row.
        // Even gaps of 17dp left the three 30dp icon-only pills 47dp apart, so their
        // touch areas met at 47dp. Each gap now leaves the pills either side room to
        // reach 48dp (96px), and the rest is shared out evenly.
        val widths = intArrayOf(90, 90, 100, 60, 60, 60)
        val gaps = postActionRowGaps(widths, rowWidth = 604, touchTarget = 96)
        assertEquals(listOf(15, 12, 27, 45, 45), gaps?.toList())
        assertEquals(604, widths.sum() + requireNotNull(gaps).sum())
    }

    @Test
    fun `a row whose even gaps already clear the touch target keeps them`() {
        // A 412dp phone: even gaps of 19dp already give the icon-only pills 49dp.
        assertEquals(null, postActionRowGaps(intArrayOf(96, 84, 96, 60, 60, 60), rowWidth = 646, touchTarget = 96))
    }

    @Test
    fun `a row too narrow for six touch targets keeps even gaps`() {
        // A 360dp phone's 268dp row cannot give every cell 48dp, whatever the gaps.
        assertEquals(null, postActionRowGaps(intArrayOf(96, 84, 96, 60, 60, 60), rowWidth = 536, touchTarget = 96))
    }

    @Test
    fun `no touch target keeps even gaps`() {
        assertEquals(null, postActionRowGaps(intArrayOf(90, 90, 100, 60, 60, 60), rowWidth = 604, touchTarget = 0))
    }

    @Test
    fun `an unbounded row offers unbounded cells`() {
        val reserve = postActionCellReserve(iconOnly, Constraints(), 6)
        assertEquals(iconOnly, reserve)
        assertEquals(Constraints.Infinity, postActionCellMaxWidth(Constraints.Infinity, cellsAfter = 5, reserve = reserve))
    }
}
