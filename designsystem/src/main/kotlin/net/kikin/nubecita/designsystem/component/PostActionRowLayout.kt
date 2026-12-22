package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.isSpecified

/**
 * The post action row's container: a `Row(horizontalArrangement = SpaceBetween)`
 * that never pushes a cell out of view.
 *
 * A Row measures its children in order, each against whatever width is left, so
 * in a ~250dp post card the reply, repost and like counts used up the row and
 * the trailing overflow ("…") cell got no width at all. This layout measures the
 * cells in the same order but keeps back, for every cell not measured yet, the
 * width of an icon-only cell ([postStatIconOnlyWidthPx]). A [PostStat] given less
 * than its natural width drops its count (and then its side padding), so the
 * counts give way first and every button stays on screen.
 *
 * When every cell fits — any phone-width card — no cell is offered less than its
 * natural width (each one is at least as wide as what is kept back for it), so
 * the cells measure and land exactly where the Row put them. A static layout:
 * one measure per child, no intrinsics, no subcomposition, no state.
 *
 * Gaps: a cell narrower than the 48dp touch target (an icon-only one is 30dp) has
 * its touch area grown into the space beside it, and two such areas that meet are
 * cut where they meet. Even gaps left a tablet's 302dp row 17dp between icon-only
 * cells, so bookmark and share measured 47dp (nubecita-96l4.1.5). Where even gaps
 * leave a neighbour short and the row has room, each gap first takes what its two
 * cells need ([postActionRowGaps]); otherwise the row keeps even gaps, so phone
 * rows land where they always have.
 */
@Composable
internal fun PostActionRowLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val touchTarget = LocalMinimumInteractiveComponentSize.current
    val measurePolicy = remember(touchTarget) { PostActionRowMeasurePolicy(touchTarget) }
    Layout(content = content, modifier = modifier, measurePolicy = measurePolicy)
}

private class PostActionRowMeasurePolicy(
    private val touchTarget: Dp,
) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val count = measurables.size
        if (count == 0) return layout(constraints.minWidth, constraints.minHeight) {}
        val placeables = arrayOfNulls<Placeable>(count)
        var remaining = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val reserve = postActionCellReserve(postStatIconOnlyWidthPx(), constraints, count)
        var used = 0
        var height = 0
        for (index in 0 until count) {
            val maxWidth = postActionCellMaxWidth(remaining, cellsAfter = count - 1 - index, reserve = reserve)
            val placeable = measurables[index].measure(Constraints(maxWidth = maxWidth, maxHeight = constraints.maxHeight))
            placeables[index] = placeable
            used += placeable.width
            if (remaining != Constraints.Infinity) remaining = (remaining - placeable.width).coerceAtLeast(0)
            height = maxOf(height, placeable.height)
        }
        val width = maxOf(used, constraints.minWidth).coerceAtMost(constraints.maxWidth)
        val rowHeight = maxOf(height, constraints.minHeight).coerceAtMost(constraints.maxHeight)
        val sizes = IntArray(count) { placeables[it]?.width ?: 0 }
        val positions = IntArray(count)
        val touchTargetPx = if (touchTarget.isSpecified) touchTarget.roundToPx() else 0
        val gaps = postActionRowGaps(sizes, width, touchTargetPx)
        if (gaps == null) {
            with(Arrangement.SpaceBetween) { arrange(width, sizes, layoutDirection, positions) }
        } else {
            var x = 0
            for (index in 0 until count) {
                positions[index] = if (layoutDirection == LayoutDirection.Ltr) x else width - x - sizes[index]
                x += sizes[index] + gaps.getOrElse(index) { 0 }
            }
        }
        return layout(width, rowHeight) {
            placeables.forEachIndexed { index, placeable -> placeable?.place(positions[index], 0) }
        }
    }
}

/**
 * The gaps between the action cells, in pixels, or null to keep even gaps.
 *
 * Each gap must leave room for the cells either side to grow to [touchTarget]: half
 * of each one's shortfall. Null when even gaps already allow that (nothing moves),
 * when the row cannot allow it at any spacing (too narrow), or with no touch target.
 * Otherwise every gap gets what it needs plus an even share of what is left, the
 * remainder pixels going to the last gaps, so the cells still span [rowWidth].
 */
internal fun postActionRowGaps(
    widths: IntArray,
    rowWidth: Int,
    touchTarget: Int,
): IntArray? {
    val gapCount = widths.size - 1
    if (touchTarget <= 0 || gapCount <= 0) return null
    val slack = rowWidth - widths.sum()
    if (slack <= 0) return null
    val shortfall = IntArray(widths.size) { ((touchTarget - widths[it]).coerceAtLeast(0) + 1) / 2 }
    val needed = IntArray(gapCount) { shortfall[it] + shortfall[it + 1] }
    if (needed.all { it <= slack / gapCount }) return null
    val spare = slack - needed.sum()
    if (spare < 0) return null
    val share = spare / gapCount
    val remainder = spare % gapCount
    return IntArray(gapCount) { needed[it] + share + if (it >= gapCount - remainder) 1 else 0 }
}

/**
 * Width kept back for each action cell not measured yet: an icon-only cell, or an
 * even share of the row when even six icon-only cells do not fit.
 */
internal fun postActionCellReserve(
    iconOnlyWidth: Int,
    constraints: Constraints,
    cellCount: Int,
): Int =
    if (constraints.hasBoundedWidth) {
        minOf(iconOnlyWidth, constraints.maxWidth / cellCount)
    } else {
        iconOnlyWidth
    }

/** The widest a cell may be, leaving [reserve] for each of the [cellsAfter] cells after it. */
internal fun postActionCellMaxWidth(
    remaining: Int,
    cellsAfter: Int,
    reserve: Int,
): Int =
    if (remaining == Constraints.Infinity) {
        Constraints.Infinity
    } else {
        (remaining - cellsAfter * reserve).coerceAtLeast(0)
    }
