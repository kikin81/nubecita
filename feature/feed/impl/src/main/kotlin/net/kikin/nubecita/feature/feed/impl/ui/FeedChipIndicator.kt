package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where the sliding selection pill sits along the chip row, in the row's
 * content coordinates: [start] from the leading edge, [width] wide.
 */
internal data class ChipIndicatorSpan(
    val start: Float,
    val width: Float,
)

/**
 * The pill's span for a pager [position] (`currentPage + currentPageOffsetFraction`).
 *
 * Pager page `i` and chip-row item `i` are the same feed: the pager's feeds are
 * the row's feed chips in order, plus the active pinned list last, and the row's
 * lists chip sits right after its feed chips. So between two pages the pill
 * interpolates the start and width of the two chips, and it tracks the finger
 * during a swipe.
 *
 * [items] are the row's visible items (offset and size along the row). When only
 * one of the two chips is visible the pill sits on it; when neither is, there is
 * nothing to draw.
 */
internal fun chipIndicatorSpan(
    position: Float,
    items: List<LazyListItemInfo>,
): ChipIndicatorSpan? {
    val fromIndex = floor(position).toInt()
    val toIndex = ceil(position).toInt()
    val from = items.firstOrNull { it.index == fromIndex }
    val to = items.firstOrNull { it.index == toIndex }
    val a = from ?: to ?: return null
    val b = to ?: a
    val fraction = if (from == null || to == null) 0f else position - fromIndex
    return ChipIndicatorSpan(
        start = lerp(a.offset.toFloat(), b.offset.toFloat(), fraction),
        width = lerp(a.size.toFloat(), b.size.toFloat(), fraction),
    )
}

/**
 * How strongly chip [index]'s outline shows for a pager [position]: 0 on the
 * page the pager rests on, rising linearly to 1 one page away. A swipe fades the
 * arriving chip's outline out as the pill slides under it and the leaving chip's
 * outline back in, instead of both flipping at the swipe's midpoint.
 */
internal fun chipOutlineAlpha(
    index: Int,
    position: Float,
): Float = abs(position - index).coerceIn(0f, 1f)

/**
 * The corner radius of a chip's outline for its [alpha] (see [chipOutlineAlpha]): [resting] one
 * page away, fully round (half of [height]) where the pager rests on the chip.
 */
internal fun chipOutlineRadius(
    alpha: Float,
    resting: Float,
    height: Float,
): Float = lerp(height / 2f, resting, alpha)

/**
 * Draws, behind the row's chips, each chip's outline faded by [chipOutlineAlpha]
 * and then the selection pill at [position]. Only items `0 until outlinedCount`
 * (the feed chips and the lists chip) get an outline; they draw none of their
 * own in this mode. The position and the row's layout are read here, in the draw
 * phase, so a swipe redraws the row each frame without recomposing it.
 *
 * The pill is fully round, as a selected chip is. An outline rests at [outlineCorner], the
 * corner of an unselected chip, and rounds off as the pill arrives, so the two shapes meet.
 */
internal fun Modifier.slidingChipIndicator(
    listState: LazyListState,
    position: () -> Float,
    color: Color,
    outlineCorner: CornerSize,
    chipHeight: Dp,
    outlinedCount: Int,
    outlineColor: Color,
    outlineWidth: Dp,
): Modifier =
    drawBehind {
        val layoutInfo = listState.layoutInfo
        val pos = position()
        val height = chipHeight.toPx()
        val top = (size.height - height) / 2f
        val rtl = layoutDirection == LayoutDirection.Rtl

        // Item offsets are measured from the start of the content, past the
        // leading content padding that viewportStartOffset reports (negated).
        fun x(
            start: Float,
            width: Float,
        ): Float {
            val fromStart = start - layoutInfo.viewportStartOffset
            return if (rtl) size.width - fromStart - width else fromStart
        }
        val stroke = outlineWidth.toPx()
        layoutInfo.visibleItemsInfo.forEach { item ->
            if (item.index >= outlinedCount) return@forEach
            val alpha = chipOutlineAlpha(item.index, pos)
            if (alpha <= 0f) return@forEach
            val outlineSize = Size(item.size - stroke, height - stroke)
            val radius = chipOutlineRadius(alpha, outlineCorner.toPx(outlineSize, this), outlineSize.height)
            drawRoundRect(
                color = outlineColor,
                topLeft = Offset(x(item.offset.toFloat(), item.size.toFloat()) + stroke / 2f, top + stroke / 2f),
                size = outlineSize,
                cornerRadius = CornerRadius(radius),
                style = Stroke(stroke),
                alpha = alpha,
            )
        }
        val span = chipIndicatorSpan(pos, layoutInfo.visibleItemsInfo) ?: return@drawBehind
        drawRoundRect(
            color = color,
            topLeft = Offset(x(span.start, span.width), top),
            size = Size(span.width, height),
            cornerRadius = CornerRadius(height / 2f),
        )
    }

/** How the row should scroll so the selected chip is fully on screen. */
internal sealed interface ChipReveal {
    /** Already fully visible: leave the row where it is. */
    data object None : ChipReveal

    /** Not laid out (far off screen): scroll it to the start. */
    data object ToItem : ChipReveal

    /** Partly clipped: scroll by [px] (negative toward the start). */
    data class By(
        val px: Float,
    ) : ChipReveal
}

/**
 * The smallest scroll that brings chip [index] fully into view, inside the
 * row's content padding. A chip that is already fully visible does not move the
 * row, so selecting Discover with Following beside it keeps both on screen.
 */
internal fun chipReveal(
    index: Int,
    items: List<LazyListItemInfo>,
    viewportEndOffset: Int,
    afterContentPadding: Int,
): ChipReveal {
    val item = items.firstOrNull { it.index == index } ?: return ChipReveal.ToItem
    val visibleEnd = viewportEndOffset - afterContentPadding
    return when {
        item.offset < 0 -> ChipReveal.By(item.offset.toFloat())
        item.offset + item.size > visibleEnd -> ChipReveal.By((item.offset + item.size - visibleEnd).toFloat())
        else -> ChipReveal.None
    }
}

private fun lerp(
    start: Float,
    stop: Float,
    fraction: Float,
): Float = start + (stop - start) * fraction
