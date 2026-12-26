package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import net.kikin.nubecita.core.feedcache.CachedFeedRow

/**
 * A feed list's scroll state, saved with the key of the row it rests on.
 *
 * `LazyListState.Saver` keeps only an index and an offset. That is enough while
 * the list stays composed, because the live state follows its first row's key
 * into each new Paging generation. A feed that leaves composition comes back
 * with the index alone: a post detail pushed over it on a phone, or process
 * death. And it comes back to a different window. Opening a post writes the
 * thread into the cache, which invalidates the feed's `PagingSource`, and the
 * reload starts somewhere other than where the old window did. The same index
 * then points at another post, usually further down the feed.
 *
 * So the saved state also carries the key, and [restoreOnto] puts the list back
 * on that row once, on the first loaded window it is shown.
 */
@Stable
internal class FeedListState private constructor(
    val lazyListState: LazyListState,
    pendingKey: String?,
    private val pendingOffset: Int,
) {
    // Snapshot state so the restoring scope can stop reading the paged
    // snapshot once the one attempt is spent: a generation arrives on every
    // like tap, and nothing needs to recompose for it after that.
    private var pendingKey by mutableStateOf(pendingKey)

    /** What a refresh put above the reader; see [RefreshArrivals]. */
    val refreshArrivals = RefreshArrivals()

    /** Whether a restore is still waiting for rows. */
    val isRestorePending: Boolean get() = pendingKey != null

    /**
     * Scrolls to the saved row, the first time [rows] holds anything.
     *
     * One attempt only: the first window after a restore is the one the saved
     * index was going to be applied to, and a row that turns up later would
     * pull the reader away from wherever they have scrolled since. A row that
     * is not in that window (or a saved key that is not a paged row, such as
     * the header) leaves the index restore as it was.
     *
     * Call it from a `SideEffect`: that runs after the composition that
     * brought the rows, before the measure that would apply the bare index.
     */
    fun restoreOnto(
        rows: List<CachedFeedRow>,
        leadingItems: Int,
    ) {
        val key = pendingKey ?: return
        if (rows.isEmpty()) return
        pendingKey = null
        val index = rows.indexOfFirst { it.key == key }
        if (index >= 0) lazyListState.requestScrollToItem(index + leadingItems, pendingOffset)
    }

    companion object {
        val Saver: Saver<FeedListState, Any> =
            listSaver(
                save = { state ->
                    val list = state.lazyListState
                    val index = list.firstVisibleItemIndex
                    // Saved again before the restore ran (nothing loaded yet):
                    // keep the key it was restored with, there is no layout to
                    // read a new one from.
                    val key =
                        state.pendingKey
                            ?: list.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == index }
                                ?.key as? String
                    listOf(index, list.firstVisibleItemScrollOffset, key)
                },
                restore = { saved ->
                    val index = saved[0] as Int
                    val offset = saved[1] as Int
                    FeedListState(feedLazyListState(index, offset), pendingKey = saved[2] as String?, pendingOffset = offset)
                },
            )
    }

    internal constructor() : this(feedLazyListState(), pendingKey = null, pendingOffset = 0)
}

/**
 * A list state that prefetches one row ahead, the way lists did before Compose
 * Foundation 1.13.
 *
 * The default there is a cache window: a range of row indices the list keeps
 * composed around the viewport. Its start is only moved by a scroll. When a
 * page is loaded ABOVE a reader who is not scrolling, the viewport moves down
 * with its rows but the start of the window stays at 0, so the list composes
 * every row that was just inserted. That costs a long frame, and each of those
 * rows reads its item, which tells Paging the reader is at the top. The next
 * reload is then placed around the top, without the rows on screen, and the
 * feed jumps to other posts by itself (nubecita-u39v).
 *
 * Passing any `LazyLayoutCacheWindow` instead uses the same window, so it has
 * the same fault. Remove this once the window follows the rows it was built on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Suppress("DEPRECATION")
private fun feedLazyListState(
    index: Int = 0,
    offset: Int = 0,
): LazyListState = LazyListState(index, offset, LazyListPrefetchStrategy())

/** A [FeedListState] that survives the feed leaving composition, restored by row key. */
@Composable
internal fun rememberFeedListState(): FeedListState = rememberSaveable(saver = FeedListState.Saver) { FeedListState() }
