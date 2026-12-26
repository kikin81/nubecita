package net.kikin.nubecita.core.feedcache

import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.room.InvalidationTracker
import kotlinx.coroutines.CancellationException
import net.kikin.nubecita.core.database.NubecitaDatabase
import net.kikin.nubecita.core.database.dao.CachedPostDao
import net.kikin.nubecita.core.database.dao.FeedItemDao
import net.kikin.nubecita.core.database.model.FeedItemEntity
import net.kikin.nubecita.core.moderation.ModerationPrefs

/**
 * Pages the persisted projection, keyed on `position`.
 *
 * Room's generated `PagingSource` cannot be used here, and the reason is the
 * single most important behavioural constraint in this change. The
 * `InvalidationTracker` is table-level, so **any** write invalidates the
 * source — including a write that added rows above the reader without touching
 * anything they can see. Paging then reloads using `getRefreshKey`, and for
 * the generated source that key is an **offset**: after N rows are inserted
 * above, the same offset points N items further down. The viewport jumps,
 * which this change treats as worse than having no feature at all.
 *
 * A position key does not move. Positions are assigned once and never
 * renumbered — a prepend writes negatives above, an append writes upward from
 * the maximum — so reloading at a position returns the reader to the same item
 * regardless of what arrived around it.
 *
 * [initialPosition] is how a restored scroll anchor enters Paging: the `Pager`
 * starts at that key, so the first frame is already in the right place rather
 * than being scrolled there afterwards.
 *
 * [onRowsLeftAbove] is called when an upward load lands and the partition still
 * holds rows above it, so the window has not reached the top.
 *
 * Invalidation is wired by hand for the same reason the source is: the
 * generated one would have done it, this one must. The observer is removed when
 * the source is invalidated, because a `PagingSource` is single-use and Paging
 * creates a fresh one.
 */
internal class FeedItemPagingSource(
    private val feedKey: FeedKey,
    private val feedItemDao: FeedItemDao,
    private val cachedPostDao: CachedPostDao,
    database: NubecitaDatabase,
    private val initialPosition: Int?,
    private val viewerDid: () -> String?,
    private val prefs: () -> ModerationPrefs,
    private val viewerIsGuest: () -> Boolean = { false },
    private val onRowsLeftAbove: () -> Unit = {},
) : PagingSource<Int, CachedFeedRow>() {
    private val observer =
        object : InvalidationTracker.Observer(
            arrayOf("feed_item", "feed_item_member", "cached_post"),
        ) {
            override fun onInvalidated(tables: Set<String>) = invalidate()
        }

    init {
        registerInvalidatedCallback { database.invalidationTracker.removeObserver(observer) }
        database.invalidationTracker.addObserver(observer)
    }

    /**
     * The key to reload at after an invalidation.
     *
     * Called on the NEW source, which has loaded nothing, so the answer comes
     * from the rows in [state] alone: each carries its stored position. An
     * offset would be the bug this class exists to avoid.
     *
     * The reload starts half an initial load ABOVE the anchor rather than at
     * it. The anchor is the index the list last accessed, and a list scrolling
     * down has already composed rows below the viewport, so it sits below what
     * the reader sees. Starting at it would drop the rows on screen from the
     * reloaded window, and the list would come back further down the feed.
     * Room's own source centres its reload the same way.
     */
    override fun getRefreshKey(state: PagingState<Int, CachedFeedRow>): Int? {
        val anchor = state.anchorPosition ?: return initialPosition
        val start = (anchor - state.config.initialLoadSize / 2).coerceAtLeast(0)
        return state.closestItemToPosition(start)?.position ?: initialPosition
    }

    /**
     * `CancellationException` is rethrown rather than reported.
     *
     * Paging cancels a load whenever the reader scrolls past what it asked
     * for, which is routine. Collapsing that into `LoadResult.Error` would
     * surface an error state for an ordinary scroll — and a bare
     * `runCatching` here would do exactly that, since it catches
     * cancellation like anything else.
     */
    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, CachedFeedRow> =
        try {
            when (params) {
                is LoadParams.Prepend -> loadUpwards(params.key, params.loadSize)
                else -> loadDownwards(params.key, params.loadSize)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (exception: Exception) {
            // Exception, not Throwable: an OutOfMemoryError or a
            // StackOverflowError is not something a feed page can recover from
            // by showing a retry button, and swallowing it into LoadResult
            // would hide it from Crashlytics.
            LoadResult.Error(exception)
        }

    /** Refresh and append: `position` ascending from the key. */
    private suspend fun loadDownwards(
        key: Int?,
        loadSize: Int,
    ): LoadResult<Int, CachedFeedRow> {
        val from = key ?: initialPosition ?: minPosition() ?: return empty()
        // One extra row tells us whether another page exists without a second
        // query, and is dropped before mapping.
        val rows = feedItemDao.itemsFrom(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, from, loadSize + 1)
        val page = rows.take(loadSize)
        val hasMore = rows.size > loadSize
        return LoadResult.Page(
            data = page.toUi(),
            // Only offer an upward key when rows actually exist above, or
            // Paging asks for a page that cannot be filled.
            prevKey = page.firstOrNull()?.position?.takeIf { hasRowsAbove(it) },
            nextKey = if (hasMore) rows[loadSize].position else null,
        )
    }

    /** Prepend: the window above the key, returned in display order. */
    private suspend fun loadUpwards(
        key: Int,
        loadSize: Int,
    ): LoadResult<Int, CachedFeedRow> {
        val rows =
            feedItemDao
                .itemsBefore(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, key, loadSize)
                .reversed()
        val prevKey = rows.firstOrNull()?.position?.takeIf { hasRowsAbove(it) }
        val data = rows.toUi()
        if (prevKey != null) onRowsLeftAbove()
        return LoadResult.Page(data = data, prevKey = prevKey, nextKey = key)
    }

    private suspend fun hasRowsAbove(position: Int): Boolean = (minPosition() ?: position) < position

    private suspend fun minPosition(): Int? = feedItemDao.minPosition(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)

    /**
     * Rehydrates rows for rendering, dropping any item that cannot be shown.
     *
     * A seam row passes through as [CachedFeedRow.Seam]: it is the one row
     * with no post behind it, and the feature renders it as the boundary
     * between what just arrived and what the reader already read.
     */
    private suspend fun List<FeedItemEntity>.toUi(): List<CachedFeedRow> {
        if (isEmpty()) return emptyList()
        // One query for the whole page. Per-row lookups made this scale with
        // page size — 26 queries to render 25 items — on the read path a
        // 120 Hz scroll depends on.
        val members =
            feedItemDao.membersOfAll(
                feedKey.accountDid,
                feedKey.feedType.name,
                feedKey.feedUri,
                map { it.position },
            )
        val postsByUri =
            cachedPostDao
                .byUris(feedKey.accountDid, members.map { it.uri }.distinct())
                .associateBy { it.uri }
        val membersByPosition = members.groupBy { it.position }
        val viewer = viewerDid()
        val guest = viewerIsGuest()
        val moderation = prefs()
        return mapNotNull { row ->
            if (row.rowType == FeedItemEntity.ROW_TYPE_SEAM) {
                return@mapNotNull CachedFeedRow.Seam(position = row.position, exhausted = row.seamExhausted == true)
            }
            row
                .toFeedItemUi(
                    members = membersByPosition[row.position].orEmpty(),
                    postsByUri = postsByUri,
                    viewerDid = viewer,
                    prefs = moderation,
                    viewerIsGuest = guest,
                )?.let { CachedFeedRow.Item(it, position = row.position) }
        }
    }

    private fun empty(): LoadResult<Int, CachedFeedRow> = LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
}
