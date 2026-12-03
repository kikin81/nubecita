package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Keeps a lazy list on the row the reader was looking at when the list changes
 * size: a rotation, a fold or unfold, a desktop window resize, a pane appearing
 * or going away.
 *
 * A [LazyListState] remembers its position as a row index plus a pixel offset
 * into that row, and fits that pair to every new layout. Two fittings lose the
 * row for good, because the fitted pair becomes the new position:
 *
 * - **The row gets shorter.** A post with images is shorter when the list is
 *   narrower. If the reader had scrolled most of the way through it, the old
 *   offset runs past its new bottom and the list starts on a later row. Widening
 *   again keeps the later row.
 * - **The list is at its end and gets taller.** The list cannot show blank space
 *   under its last row, so it starts on an earlier row. Going back to the old
 *   size keeps the earlier row, so the reader is no longer at the end.
 *
 * This modifier remembers where the reader left the list, as a row and a
 * fraction of that row, and asks the list for it again after every size change
 * until the reader scrolls. Where a size cannot show it (the taller list at its
 * end), the list fits it as before; when the size comes back, the reader's own
 * position is restored, not the fitted one. A size change can arrive as several
 * measure passes with different constraints (the shell's shared-transition
 * lookahead, an animating pane), which is why the position is kept until the
 * reader moves the list rather than until the first pass is done.
 *
 * Apply it to the `LazyColumn` / `LazyRow` that [state] drives. It does no work
 * per scroll frame: its measure compares the constraints with the last ones and
 * otherwise only passes the measurement through, like a size modifier; the list
 * state is read only when the constraints change, and never observed there. The
 * one subscription is to [LazyListState.isScrollInProgress], which changes when
 * a scroll starts and when it stops, not on each frame of it.
 */
fun Modifier.keepScrollAnchorOnResize(state: LazyListState): Modifier = this then KeepScrollAnchorElement(state)

private data class KeepScrollAnchorElement(
    val state: LazyListState,
) : ModifierNodeElement<KeepScrollAnchorNode>() {
    override fun create(): KeepScrollAnchorNode = KeepScrollAnchorNode(state)

    override fun update(node: KeepScrollAnchorNode) {
        node.update(state)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keepScrollAnchorOnResize"
        properties["state"] = state
    }
}

private class KeepScrollAnchorNode(
    private var state: LazyListState,
) : Modifier.Node(),
    LayoutModifierNode {
    private var lastConstraints: Constraints? = null
    private val keeper = ScrollAnchorKeeper()
    private var scrollWatch: Job? = null

    override fun onAttach() {
        watchScrolls()
    }

    override fun onDetach() {
        scrollWatch = null
    }

    fun update(newState: LazyListState) {
        if (newState !== state) {
            state = newState
            keeper.forget()
            scrollWatch?.cancel()
            watchScrolls()
        }
    }

    // A scroll by the reader (or by the app, like a tab re-tap) makes the
    // position it ends at the one to keep.
    private fun watchScrolls() {
        val watched = state
        scrollWatch =
            coroutineScope.launch {
                snapshotFlow { watched.isScrollInProgress }
                    .filter { it }
                    .collect { keeper.forget() }
            }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val previous = lastConstraints
        lastConstraints = constraints
        if (previous != null && previous != constraints) {
            // The list has not been measured at the new size yet, so its state
            // and layout info still describe the previous layout. Read without
            // observing: this node must not be invalidated by the list's own
            // per-frame layout info.
            Snapshot.withoutReadObservation {
                val index = state.firstVisibleItemIndex
                val visible = state.layoutInfo.visibleItemsInfo
                keeper.onResize(
                    index = index,
                    offset = state.firstVisibleItemScrollOffset,
                    rowSize = state.rowSize(index),
                    itemCount = state.layoutInfo.totalItemsCount,
                    key = visible.firstOrNull { it.index == index }?.key,
                    visibleKeyIndex = { key -> visible.firstOrNull { it.key == key }?.index },
                )
            }
        }
        val placeable = measurable.measure(constraints)
        if (keeper.isRestoring) {
            Snapshot.withoutReadObservation {
                keeper
                    .afterMeasure(
                        index = state.firstVisibleItemIndex,
                        offset = state.firstVisibleItemScrollOffset,
                        itemCount = state.layoutInfo.totalItemsCount,
                        scrolling = state.isScrollInProgress,
                        rowSize = { state.rowSize(it) },
                    )?.let { (index, offset) -> state.requestScrollToItem(index, offset) }
            }
        }
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

/** How many passes after a size change may report the anchor row as not laid out before it is given up. */
private const val MAX_UNLAID_PASSES = 4

/** The laid-out main-axis size of row [index], or null when it is not on screen. */
private fun LazyListState.rowSize(index: Int): Int? = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size

/**
 * Where the reader left a list: a row (its index and key), how far into it as a
 * fraction of its size, and how many rows the list had then (a different count
 * means rows were added or removed and the index may name another row).
 */
internal data class ScrollAnchor(
    val index: Int,
    val fraction: Float,
    val itemCount: Int,
    val key: Any? = null,
)

/** A position to ask the list for: a row and a pixel offset into it. */
internal data class ScrollRequest(
    val index: Int,
    val offset: Int,
)

/**
 * The bookkeeping behind [keepScrollAnchorOnResize], free of Compose so it can
 * be unit-tested. Only touched from the main thread (measure and the scroll
 * watcher).
 */
internal class ScrollAnchorKeeper {
    private var anchor: ScrollAnchor? = null

    /** True between a size change and the pass that has put the list back on the anchor. */
    var isRestoring: Boolean = false
        private set

    /** Passes since the size change in which the anchor row was not laid out. */
    private var unlaidPasses = 0

    /** The reader moved the list: the next size change keeps wherever it is then. */
    fun forget() {
        anchor = null
        isRestoring = false
    }

    /**
     * The list is about to be measured at a new size. [index], [offset],
     * [rowSize] (of row [index], null when unknown), [itemCount] and
     * [visibleKeyIndex] (the index of a row key among the rows on screen, null
     * when it is not on screen) describe the layout before the change.
     */
    fun onResize(
        index: Int,
        offset: Int,
        rowSize: Int?,
        itemCount: Int,
        key: Any? = null,
        visibleKeyIndex: (Any) -> Int? = { null },
    ) {
        anchor = keptAnchor(itemCount, visibleKeyIndex)
            ?: if (rowSize != null && rowSize > 0) {
                ScrollAnchor(index, (offset.toFloat() / rowSize).coerceIn(0f, 1f), itemCount, key)
            } else {
                null
            }
        isRestoring = anchor != null
        unlaidPasses = 0
    }

    /**
     * The kept anchor, following its row if rows were added or removed above it
     * since; null when there is none or it can no longer be trusted.
     */
    private fun keptAnchor(
        itemCount: Int,
        visibleKeyIndex: (Any) -> Int?,
    ): ScrollAnchor? {
        val kept = anchor ?: return null
        if (kept.itemCount != itemCount) return null
        val key = kept.key ?: return kept
        // Off screen (the list slid past it): trust the index, nothing moved it.
        val now = visibleKeyIndex(key) ?: return kept
        return kept.copy(index = now)
    }

    /**
     * The list has been measured. Returns the position to request next, or null
     * when there is nothing (more) to do.
     */
    fun afterMeasure(
        index: Int,
        offset: Int,
        itemCount: Int,
        scrolling: Boolean,
        rowSize: (Int) -> Int?,
    ): ScrollRequest? {
        val target = anchor
        if (scrolling || target == null || target.itemCount != itemCount) {
            // The reader took over, or the rows changed under the anchor:
            // leave the list where it is.
            forget()
            return null
        }
        val size = rowSize(target.index)
        if (size == null) {
            // The anchor row slid off the top (it got shorter than the offset).
            // Bring it to the top; a later pass knows its new size. Under a
            // lookahead scope the pass right after the request can still
            // report the old layout, so keep looking for a few passes before
            // giving up.
            unlaidPasses++
            if (unlaidPasses > MAX_UNLAID_PASSES) {
                isRestoring = false
                return null
            }
            return if (index == target.index && offset == 0) null else ScrollRequest(target.index, 0)
        }
        isRestoring = false
        val wanted = (target.fraction * size).roundToInt()
        return if (index == target.index && offset == wanted) null else ScrollRequest(target.index, wanted)
    }
}
