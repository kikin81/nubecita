package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.paging.compose.LazyPagingItems
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.first
import net.kikin.nubecita.core.feedcache.CachedFeedRow
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.FeedItemUi

/**
 * What a refresh put above the rows the reader already had.
 *
 * A refresh replaces the feed while its old rows are on screen: a generator
 * feed shows its cached rows and refreshes on open, and any feed can be pulled.
 * `LazyListState` follows the key of its first visible row into the new rows,
 * so posts that arrived above it are laid out above the viewport, there but
 * unseen (nubecita-mj5w). A list resting at the top should stay at the top, and
 * a reader further down should be told.
 *
 * A catch-up also puts posts above the reader, and must do neither: it never
 * moves them, and the ViewModel announces it. The two are told apart by the
 * top row's stored position. A refresh numbers its rows from 0, a catch-up only
 * ever writes negative positions.
 */
@Stable
internal class RefreshArrivals {
    // Neither is snapshot state: written and read from a SideEffect only.
    private var rowsBefore: List<CachedFeedRow> = emptyList()

    /** Whether the rows last taken started at the top of the feed, so that resting at their top is resting at its top. */
    private var startedAtTop = false

    /**
     * Who posted what a refresh put above the reader: one entry per author, and
     * no more than the pill has faces for. Empty when there is nothing to tell.
     */
    var authors: ImmutableList<AuthorUi> by mutableStateOf(persistentListOf())
        private set

    /**
     * Takes the loaded [rows] and says whether the list has to be put back at
     * the top, which is when a refresh changed the top row of a list that
     * [restsAtTop].
     */
    fun onRows(
        rows: List<CachedFeedRow>,
        restsAtTop: Boolean,
    ): Boolean {
        val top = rows.firstOrNull() ?: return false
        val position = top.position ?: return false
        // A window that starts further down says nothing about the top. The rows
        // above it load as the reader scrolls up, and are compared then.
        val couldRestAtTop = startedAtTop
        startedAtTop = position <= 0
        if (position > 0) return false
        val before = rowsBefore
        rowsBefore = rows
        if (position < 0 || before.isEmpty() || before.first().key == top.key) return false
        if (restsAtTop && couldRestAtTop) {
            authors = persistentListOf()
            return true
        }
        val known = before.mapTo(HashSet()) { it.key }
        authors =
            rows
                .takeWhile { it.key !in known }
                .mapNotNull { (it as? CachedFeedRow.Item)?.item?.leafAuthor() }
                .distinctBy { it.did }
                .take(PILL_MAX_FACES)
                .toImmutableList()
        return false
    }

    /** The reader has reached the newest post, so there is nothing left to tell them. */
    fun onNewestReached() {
        authors = persistentListOf()
    }
}

/**
 * Feeds [arrivals] the loaded rows and applies its answer to [listState]. Its
 * own scope, so a new snapshot recomposes this and not the list around it.
 *
 * [leadingItems] is how many rows sit above the first post: a header, posts
 * still being sent.
 */
@Composable
internal fun TrackRefreshArrivals(
    arrivals: RefreshArrivals,
    listState: LazyListState,
    items: LazyPagingItems<CachedFeedRow>,
    leadingItems: Int,
) {
    val rows = items.itemSnapshotList.items
    // A SideEffect for the reason PostFeedList's header uses one: it runs before
    // the new rows are measured, while `listState` still describes the old ones.
    SideEffect {
        val restsAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        // Overrides the key-following for the next measure only.
        if (arrivals.onRows(rows, restsAtTop)) listState.requestScrollToItem(0)
    }
    val hasArrivals = arrivals.authors.isNotEmpty()
    LaunchedEffect(arrivals, listState, hasArrivals, leadingItems) {
        if (hasArrivals) {
            snapshotFlow { listState.firstVisibleItemIndex }.first { it <= leadingItems }
            arrivals.onNewestReached()
        }
    }
}

private fun FeedItemUi.leafAuthor(): AuthorUi? =
    when (this) {
        is FeedItemUi.Single -> post.author
        is FeedItemUi.ReplyCluster -> leaf.author
        is FeedItemUi.SelfThreadChain -> posts.last().author
        is FeedItemUi.Blocked, is FeedItemUi.NotFound -> null
    }
