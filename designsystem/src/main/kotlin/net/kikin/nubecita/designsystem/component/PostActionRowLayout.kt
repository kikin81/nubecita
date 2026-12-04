package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints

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
 */
@Composable
internal fun PostActionRowLayout(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier, measurePolicy = PostActionRowMeasurePolicy)
}

private object PostActionRowMeasurePolicy : MeasurePolicy {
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
        with(Arrangement.SpaceBetween) { arrange(width, sizes, layoutDirection, positions) }
        return layout(width, rowHeight) {
            placeables.forEachIndexed { index, placeable -> placeable?.place(positions[index], 0) }
        }
    }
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
