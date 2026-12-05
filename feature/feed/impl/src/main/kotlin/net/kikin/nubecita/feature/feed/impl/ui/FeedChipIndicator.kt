package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
 * Draws the selection pill behind the row's chips at [position]. Both the
 * position and the row's layout are read here, in the draw phase, so a swipe
 * redraws the row each frame without recomposing it.
 */
internal fun Modifier.slidingChipIndicator(
    listState: LazyListState,
    position: () -> Float,
    color: Color,
    shape: Shape,
    chipHeight: Dp,
): Modifier =
    drawBehind {
        val layoutInfo = listState.layoutInfo
        val span = chipIndicatorSpan(position(), layoutInfo.visibleItemsInfo) ?: return@drawBehind
        // Item offsets are measured from the start of the content, past the
        // leading content padding that viewportStartOffset reports (negated).
        val start = span.start - layoutInfo.viewportStartOffset
        val height = chipHeight.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - start - span.width else start
        val outline = shape.createOutline(Size(span.width, height), layoutDirection, this)
        translate(left = x, top = (size.height - height) / 2f) { drawOutline(outline, color) }
    }

private fun lerp(
    start: Float,
    stop: Float,
    fraction: Float,
): Float = start + (stop - start) * fraction
