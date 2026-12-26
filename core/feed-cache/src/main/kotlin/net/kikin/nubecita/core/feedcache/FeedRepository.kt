package net.kikin.nubecita.core.feedcache

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.RemoteMediator
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.database.NubecitaDatabase
import net.kikin.nubecita.core.database.dao.CachedPostDao
import net.kikin.nubecita.core.database.dao.CachedProfileDao
import net.kikin.nubecita.core.database.dao.FeedItemDao
import net.kikin.nubecita.core.database.dao.FeedPartitionStateDao
import net.kikin.nubecita.core.database.dao.FeedPostDao
import net.kikin.nubecita.core.database.dao.FeedRemoteKeyDao
import net.kikin.nubecita.core.database.dao.ThreadSnapshotDao
import net.kikin.nubecita.core.feedmapping.toPostUiCore
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.PostUi
import timber.log.Timber
import javax.inject.Inject

/**
 * Read + maintenance surface over the offline feed cache. Exposes a paged feed
 * (the app-feed read path, backed by a Room `PagingSource` + the
 * [FeedRemoteMediator]) plus two maintenance operations the refresh worker
 * (sub-project B) and the session observer drive off the active-scroll path.
 *
 * Only `:data:models` types cross this boundary — `FeedPostEntity` never leaks.
 */
interface FeedRepository {
    /**
     * The partition's rendered feed items, paged.
     *
     * Items, not posts: the grouping projection is computed when a page is
     * written, so this streams what the reader actually sees — singles,
     * clusters and chains — rather than a flat post list the consumer would
     * have to group again.
     *
     * [initialPosition] is the stored scroll anchor's position when there is
     * one: passing it as the `Pager`'s initial key means the first frame is
     * already where the reader left off, rather than being scrolled there once
     * it has drawn somewhere else.
     *
     * Collecting this is also what bounds the cache. Before the `Pager` is
     * built, every partition of the account that holds more than
     * [DEFAULT_CAP] rows and that no `Pager` is reading is trimmed with
     * [trimToCap], keeping each one's saved place. It is local — no request is
     * made — and it is skipped, not retried, if it fails.
     */
    fun pagedFeed(
        feedKey: FeedKey,
        initialPosition: Int? = null,
    ): Flow<PagingData<CachedFeedRow>>

    /**
     * Stream of the newest (≤) [n] cached [PostUi] for [feedKey], ordered by
     * `position` (newest-first), re-mapped from the cached wire posts with the
     * *current* viewer DID and moderation prefs on each emission. This is the
     * **widget read path** — no Paging: Glance reads a small flat list.
     * Moderation-filtered posts (a resolved HIDE) are dropped, so the emitted
     * list may hold fewer than [n] items.
     */
    fun head(
        feedKey: FeedKey,
        n: Int,
    ): Flow<List<PostUi>>

    /**
     * Refresh [feedKey]'s partition from the top WITHOUT a `Pager`: fetch page 1
     * and transactionally replace the partition (clear + insert + next cursor).
     * This is the **background widget refresh path** (sub-project B) — the worker
     * drives a partition refresh off the active-scroll path. Returns
     * `Result.success(endOfPaginationReached)` (a null next cursor or empty page;
     * the worker ignores the boolean and cares only about success/failure), or
     * `Result.failure` on a network error, leaving the cache untouched.
     */
    suspend fun refresh(feedKey: FeedKey): Result<Boolean>

    /**
     * The reader's saved place in [feedKey], or `null` when there is nothing
     * to restore.
     *
     * Resolved from the stored item key first, because that is what survives a
     * re-projection moving the row. When the key is gone — the item was
     * deleted, moderated out, or evicted — it resolves **downward** to the
     * nearest surviving row below it (D11): the items just under where the
     * reader stopped are the ones they had not read yet, so landing there
     * loses nothing, while landing above would re-show what they finished.
     *
     * Carries the resolved row's own key, not just a position, because the two
     * consumers need different things: the `Pager` opens at the position, and
     * the list scrolls to the key, which is the only identity it has for a row.
     *
     * Always `null` on a feed that cannot prepend what arrived since it was
     * last read (D14) — see [saveAnchor], which declines to store one there.
     */
    suspend fun anchor(feedKey: FeedKey): FeedAnchor?

    /**
     * The reader's saved place, as the key of the item at the top of the
     * viewport and its pixel offset within that row.
     *
     * Takes a key, not a position: the caller is the screen, which knows what
     * is on screen but not where those rows sit in the partition. Resolving
     * the key to a position is this layer's job, and storing both is what lets
     * a later restore fall back when the key is gone.
     *
     * A no-op on a feed that does not support `since` (D14): a generator
     * refreshes on open, so the partition the place referred to is gone before
     * anyone could be put back in it.
     */
    suspend fun saveAnchor(
        feedKey: FeedKey,
        itemKey: String,
        offset: Int,
    )

    /**
     * The authors of entries sitting above the reader's place that they have
     * not acknowledged — what the new-posts pill shows, and the signal for
     * whether to show it at all (empty means no pill).
     *
     * Derived from the partition rather than raised by a prepend result
     * (D20). It has to be: the writes that matter are the background worker's,
     * made while the app is away, where there is no in-session event for the
     * UI to have observed. A `Flow`, so returning to a feed the worker touched
     * raises the pill without anything asking.
     *
     * Capped at [PILL_FACES]: the pill shows a few faces, not a count.
     */
    fun newPostAuthors(feedKey: FeedKey): Flow<ImmutableList<AuthorUi>>

    /**
     * Acknowledge everything currently above the reader — what tapping the
     * pill, or scrolling up past the new entries, means.
     *
     * Recorded as a position rather than a flag so a later arrival raises the
     * pill again: anything written above the mark is new, anything below it
     * has been seen.
     */
    suspend fun dismissNewPosts(feedKey: FeedKey)

    /**
     * Drop the reader's place — what pull-to-refresh does (D8).
     *
     * The gesture means "give me a clean timeline", so restoring into the old
     * one would be the opposite of what was asked, and the rows the anchor
     * named are gone with the partition anyway.
     */
    suspend fun clearAnchor(feedKey: FeedKey)

    /**
     * Catch [feedKey]'s partition up on what arrived above its head, WITHOUT a
     * `Pager` and without clearing anything.
     *
     * The background worker's write path (D10). The worker runs on a period
     * while the app is backgrounded — exactly the window in which a reader's
     * saved position matters, and the one window the foreground guard does not
     * cover — so a clear-and-replace there would delete the scrollback and the
     * row the anchor points at between sittings.
     *
     * [CatchUpOutcome.NOT_POSSIBLE] is decided from local state, before any
     * fetch, so a caller can fall back to [refresh] without having paid for a
     * request. The worker must fall back: a partition it can neither catch up
     * on nor refresh would leave the widget frozen on whatever it last showed.
     */
    suspend fun catchUp(feedKey: FeedKey): Result<CatchUpOutcome>

    /**
     * Evict [feedKey]'s partition down to the newest [cap] rows, across every
     * grain the cache stores.
     *
     * NOT called from the mediator's `load()` (D-A5). It runs off the scroll
     * path: when a feed is opened, before its `Pager` exists (see [pagedFeed]),
     * and from the refresh worker after a background write. Leaves the
     * partition's cursor row intact.
     *
     * [anchorItemPosition] is the reader's saved place, as a projection
     * position. Everything from it upward survives even when that is more than
     * [cap] rows (D19): an anchor is a reader's unread backlog, the cap is a
     * storage guard, and a guard that deletes the thing it protects is worse
     * than no guard. A catch-up can write up to half the cap above the anchor,
     * so without this the next worker run would delete the anchor and the whole
     * backlog while the app was backgrounded — the feature eating itself at
     * exactly the volume it was built for.
     *
     * [ceiling] bounds that exception, so a partition cannot grow without limit
     * just because an anchor sits deep in it.
     *
     * The caller resolves the stored anchor to a position ([anchor]) and
     * passes it; `null` gets the plain row-count trim.
     */
    suspend fun trimToCap(
        feedKey: FeedKey,
        cap: Int = DEFAULT_CAP,
        anchorItemPosition: Int? = null,
        ceiling: Int = HARD_CEILING,
    )

    /**
     * Purge all cached feed partitions (posts + cursors) for [accountDid].
     * Driven by the session observer on sign-out / account removal.
     */
    suspend fun clearAccount(accountDid: String)

    companion object {
        /** Per-partition retention cap (D-A5: ~500 newest posts). */
        const val DEFAULT_CAP = 500

        /**
         * The most rows a partition may hold even when an anchor asks for more.
         *
         * The anchor exception has to be bounded by something, or a reader who
         * never returns to a deep position keeps that partition alive forever.
         * Three times the cap is a worst case, not a target: reaching it needs
         * an anchor that far down, which only an unusually long unread backlog
         * produces.
         */
        const val HARD_CEILING = DEFAULT_CAP * 3

        /** Paging page size for the app feed. */
        const val PAGE_SIZE = 25

        /**
         * How many faces the new-posts pill shows.
         *
         * Three overlapping avatars and no count: the number of new posts is
         * not something a reader acts on, and a count invites the "inbox at
         * zero" feeling this feature is meant to avoid.
         */
        const val PILL_FACES = 3
    }
}

/**
 * Default [FeedRepository]. The read path maps `CachedFeedEntry → PostUi?` at map
 * time (so a later prefs/account change reflects on the next load), dropping the
 * nulls that moderation / malformed-blob produce. Reads `viewerDid` / `prefs`
 * via `.value` per item so the projection always reflects current state.
 */
@OptIn(ExperimentalPagingApi::class, ExperimentalCoroutinesApi::class)
internal open class DefaultFeedRepository
    @Inject
    constructor(
        private val feedPostDao: FeedPostDao,
        private val cachedPostDao: CachedPostDao,
        private val feedItemDao: FeedItemDao,
        private val partitionStateDao: FeedPartitionStateDao,
        private val database: NubecitaDatabase,
        private val remoteKeyDao: FeedRemoteKeyDao,
        private val mediatorFactory: FeedRemoteMediator.Factory,
        private val sessionStateProvider: SessionStateProvider,
        private val moderationPreferences: ModerationPreferencesRepository,
        private val transactionRunner: FeedCacheTransactionRunner,
        private val feedRefresher: FeedRefresher,
        private val feedCatchUp: FeedCatchUp,
        private val cachedProfileDao: CachedProfileDao,
        private val threadSnapshotDao: ThreadSnapshotDao,
    ) : FeedRepository {
        /**
         * The [RemoteMediator] for [feedKey]. Extracted as an `open` seam so a
         * JVM unit test can swap a no-op mediator (the assisted factory needs the
         * Hilt-generated impl, which a pure-JVM test can't construct).
         */
        protected open fun mediatorFor(feedKey: FeedKey): RemoteMediator<Int, CachedFeedRow> = mediatorFactory.create(feedKey)

        /**
         * Serializes feed opens: one open's trim, and its registration in
         * [readers], finish before the next open looks at either.
         *
         * Without it two feeds opening together could each see the other's
         * partition as unread and trim it while the other's `Pager` was being
         * built.
         */
        private val openMutex = Mutex()

        /**
         * How many `Pager`s are reading each partition.
         *
         * Guarded by its own monitor rather than [openMutex], because the
         * decrement runs in a `finally` under cancellation, where suspending
         * to take a mutex would throw instead of releasing.
         */
        private val readers = HashMap<FeedKey, Int>()

        /**
         * Whether the guest partitions may still hold rows from before the
         * current guest session: true at process start and again whenever an
         * account's feed opens. Read and written under [openMutex] only.
         */
        private var guestRowsStale = true

        /**
         * Whether a guest feed has opened in this process since the guest
         * partitions were last emptied, so they may hold rows. Read and
         * written under [openMutex] only.
         */
        private var guestRowsWritten = false

        override fun pagedFeed(
            feedKey: FeedKey,
            initialPosition: Int?,
        ): Flow<PagingData<CachedFeedRow>> =
            flow {
                openMutex.withLock {
                    clearStaleGuestRows(opening = feedKey)
                    trimUnreadPartitions(opening = feedKey, initialPosition = initialPosition)
                    synchronized(readers) { readers[feedKey] = (readers[feedKey] ?: 0) + 1 }
                }
                // Nothing may suspend, or throw, between the registration
                // above and this `try`. Cancellation is only ever delivered at
                // a suspension point, and there is none: registering is the
                // last thing the lock's block does, and releasing the lock
                // does not suspend. A cancellation that lands earlier, while
                // waiting for the lock or inside the trim, leaves before the
                // count is touched. Put a suspending call in that gap and the
                // count can be left one too high, and that partition is then
                // never trimmed again in this process.
                try {
                    coroutineScope {
                        val rowsLeftAbove = CompletableDeferred<Unit>()
                        val catchUp =
                            launch {
                                rowsLeftAbove.await()
                                catchUpOnOpen(feedKey)
                            }
                        emitAll(
                            Pager(
                                config = PagingConfig(pageSize = FeedRepository.PAGE_SIZE),
                                initialKey = initialPosition,
                                remoteMediator = mediatorFor(feedKey),
                                pagingSourceFactory = {
                                    pagingSourceFor(feedKey, initialPosition, onRowsLeftAbove = { rowsLeftAbove.complete(Unit) })
                                },
                            ).flow,
                        )
                        catchUp.cancel()
                    }
                } finally {
                    synchronized(readers) {
                        val remaining = (readers[feedKey] ?: 1) - 1
                        if (remaining > 0) readers[feedKey] = remaining else readers.remove(feedKey)
                    }
                }
            }

        /**
         * Fetches what arrived above a feed that opened further down than Paging
         * looks by itself. Runs at most once per open.
         *
         * Paging asks the mediator to PREPEND only once the loaded window
         * reaches the top of the partition. A reader who left the feed deep in
         * it opens on a window that stops short of there, so nothing would ask
         * for newer posts, and the new-posts pill would stay away until they
         * had scrolled most of the way back up (nubecita-u39v).
         *
         * It waits for the first page above the reader to load, for two
         * reasons. Whether rows are left above that page is what tells this open
         * apart from one near the top, where Paging prepends without help. And
         * the write below reloads the window: with nothing loaded above the
         * reader yet, the reload returns the rows already on screen, no row is
         * read again, and Paging never loads upwards. The reader is then at the
         * top of the list, where scrolling up is a pull to refresh.
         *
         * Never throws, cancellation aside, and reports nothing: the reader did
         * not ask for this, and the feed they are looking at is complete
         * without it. Reaching the top asks again.
         */
        private suspend fun catchUpOnOpen(feedKey: FeedKey) {
            if (!feedKey.feedType.supportsSince) return
            runCatchingCancellable { catchUp(feedKey).getOrThrow() }
                .onFailure { Timber.tag(TAG).w(it, "catch-up on open failed: %s", feedKey.feedType) }
        }

        /**
         * Empties the guest partitions before the first guest feed opens after
         * the process starts or after an account's feed was open: the cold
         * start, a sign-out and an expired session.
         *
         * **Why on open rather than on the session changing.** The guest feed
         * opens on that same change. A clear launched from an observer of the
         * session could land after the guest `Pager` had already loaded its
         * first page, and leave the reader looking at an empty feed with
         * nothing left to fetch it. Here it runs under [openMutex] before any
         * guest `Pager` exists, so it always comes first.
         *
         * Every guest feed is a generator, which refreshes on open (D14), so
         * the rows dropped here are about to be replaced anyway. What the
         * clear prevents is the last guest session's rows flashing up first.
         *
         * A signed-in open empties the guest partitions too, once no guest
         * `Pager` reads them, if a guest feed opened earlier in this process.
         * That is the feed a guest was reading when they signed in, which
         * keeps the guest partition until they pull to refresh and the screen
         * re-binds to the account's partition. A signed-in cold start has had
         * no guest feed, so it deletes nothing.
         *
         * Never throws, cancellation aside: if the clear fails, the feed still
         * opens and a later open tries again.
         */
        private suspend fun clearStaleGuestRows(opening: FeedKey) {
            if (!opening.isGuest) {
                guestRowsStale = true
                if (guestRowsWritten) clearGuestRows()
                return
            }
            if (guestRowsStale) clearGuestRows()
            // After the clear, which resets it: this open is about to write.
            guestRowsWritten = true
        }

        /** Empties the guest partitions unless a guest `Pager` still reads them. */
        private suspend fun clearGuestRows() {
            // A guest Pager still reading would lose its rows from under it.
            // Leave them and clear at a later open.
            if (synchronized(readers) { readers.keys.any { it.isGuest } }) return
            try {
                clearAccount(FeedKey.GUEST_ACCOUNT)
                guestRowsStale = false
                guestRowsWritten = false
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                Timber.tag(TAG).w(exception, "could not clear the guest partitions")
            }
        }

        /**
         * Trims every partition of the account that is over the cap and that
         * no `Pager` is reading — the one about to be opened included.
         *
         * **Why here.** The only other caller of [trimToCap] is the background
         * refresh worker, which returns before it for an account with no
         * widget and no watch (nubecita-kvh0). Following and list feeds are
         * additive — a catch-up prepends, scrolling appends, and only
         * pull-to-refresh clears — so for that account nothing ever deleted a
         * row, and a partition grew for as long as it stayed signed in
         * (nubecita-7sf2).
         *
         * An open is the one moment that is safe on every count. No `Pager`
         * exists for the partition yet, so there is no live `PagingSource` to
         * invalidate and no scroll to disturb (D-A5). The app is in front of
         * the reader, so it adds no background work. And it reads and deletes
         * local rows only.
         *
         * Trimming when the app goes to the background, or from the worker,
         * was the alternative, and it is not local in effect even though the
         * delete is. A `Pager` kept alive by a cached process is invalidated
         * by the delete and builds a new generation, and Paging asks the
         * mediator to prepend or append after any first load that reaches an
         * end of the partition not already reported exhausted. That is a
         * request made in the background, which is what can rotate the OAuth
         * refresh token with nobody there to receive the answer.
         *
         * **Every partition, not just this one**, because a feed scrolled deep
         * in one sitting and never opened again would otherwise keep that
         * sitting's rows until sign-out. Partitions another `Pager` is reading
         * are skipped and picked up by a later open.
         *
         * Never throws, cancellation aside: a storage guard failing is not a
         * reason for a feed not to open.
         */
        private suspend fun trimUnreadPartitions(
            opening: FeedKey,
            initialPosition: Int?,
        ) {
            val oversized =
                try {
                    feedPostDao.partitionsOver(opening.accountDid, FeedRepository.DEFAULT_CAP)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (exception: Exception) {
                    Timber.tag(TAG).w(exception, "could not list oversized partitions")
                    return
                }
            for (partition in oversized) {
                // A kind this build has no name for was written by a newer one
                // and read after a downgrade. Not this build's to delete.
                val type = FeedType.entries.firstOrNull { it.name == partition.feedType } ?: continue
                val feedKey = FeedKey(opening.accountDid, type, partition.feedUri)
                if (synchronized(readers) { feedKey in readers }) continue
                try {
                    val saved = anchor(feedKey)?.position
                    // The position the caller is about to open at counts as
                    // well as the stored one. They are normally the same row,
                    // but they were read at different moments, and the first
                    // page must not load from a row this just deleted.
                    val opensAt = initialPosition.takeIf { feedKey == opening }
                    val place = listOfNotNull(saved, opensAt).maxOrNull()
                    trimToCap(feedKey, anchorItemPosition = place?.plus(ROWS_KEPT_BELOW_PLACE))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (exception: Exception) {
                    // The feed type only: the full key carries the account DID
                    // and the feed URI, and this reaches Crashlytics.
                    Timber.tag(TAG).w(exception, "trim on open failed: %s", type)
                }
            }
        }

        /**
         * The partition's read source. An `open` seam for the same reason
         * [mediatorFor] is one: a JVM test can serve fixed rows without a real
         * database, and the source itself is covered by its own tests.
         */
        protected open fun pagingSourceFor(
            feedKey: FeedKey,
            initialPosition: Int?,
            onRowsLeftAbove: () -> Unit,
        ): PagingSource<Int, CachedFeedRow> =
            // A hand-rolled source keyed on `position`, not Room's generated
            // one. The generated source's refresh key is an offset, so any
            // write that adds rows above the reader moves it — see
            // FeedItemPagingSource.
            FeedItemPagingSource(
                feedKey = feedKey,
                feedItemDao = feedItemDao,
                cachedPostDao = cachedPostDao,
                database = database,
                initialPosition = initialPosition,
                // Read per load, not captured once: a later page, or a
                // preference change between pages, reflects the current state
                // without rebuilding the Pager.
                viewerDid = { (sessionStateProvider.state.value as? SessionState.SignedIn)?.did },
                prefs = { moderationPreferences.prefs.value },
                viewerIsGuest = { sessionStateProvider.viewerIsGuest },
                onRowsLeftAbove = onRowsLeftAbove,
            )

        override fun head(
            feedKey: FeedKey,
            n: Int,
        ): Flow<List<PostUi>> =
            combine(
                feedPostDao.head(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, n),
                sessionStateProvider.state,
                moderationPreferences.prefs,
            ) { entities, session, prefs ->
                // combine re-emits on ANY source change — the DB head, the
                // session, OR moderation prefs — so a mute/adult-pref toggle or
                // account change refreshes the widget list immediately, not only
                // on a DB write. (pagedFeed uses the per-item read instead because
                // PagingData can't be combined the same way.)
                val viewerDid = (session as? SessionState.SignedIn)?.did
                val viewerIsGuest = session is SessionState.SignedOut
                entities.mapNotNull { it.toPostUi(viewerDid, prefs, viewerIsGuest) }
            }

        override suspend fun refresh(feedKey: FeedKey): Result<Boolean> = feedRefresher.refresh(feedKey)

        override suspend fun catchUp(feedKey: FeedKey): Result<CatchUpOutcome> = feedCatchUp.catchUp(feedKey)

        override suspend fun anchor(feedKey: FeedKey): FeedAnchor? {
            if (!feedKey.feedType.supportsSince) return null
            val state =
                partitionStateDao.state(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)
                    ?: return null
            val key = state.anchorItemKey ?: return null
            feedItemDao
                .positionOf(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, key)
                ?.let { position ->
                    return FeedAnchor(position = position, itemKey = key, offset = state.anchorOffset ?: 0)
                }
            // The key is gone. The stored position is the only thing left to
            // resolve from, which is why it is stored alongside the key.
            val from = state.anchorPosition ?: return null
            val fallback =
                feedItemDao.firstAtOrBelow(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, from)
                    ?: return null
            // Offset 0, deliberately: the stored one measured a scroll into a
            // row that no longer exists, and applying it to a different row of
            // a different height would land somewhere arbitrary.
            return FeedAnchor(position = fallback.position, itemKey = fallback.itemKey, offset = 0)
        }

        override suspend fun saveAnchor(
            feedKey: FeedKey,
            itemKey: String,
            offset: Int,
        ) {
            // Gated here rather than at each screen: keeping a place is only
            // meaningful on a feed that can prepend what arrived since (D14).
            // A generator refreshes on open, so an anchor written for one would
            // point into a partition that no longer exists by the time anyone
            // read it — and every caller would have to remember that.
            if (!feedKey.feedType.supportsSince) return
            // No row for this key means the list moved under the write — a
            // refresh landed between the scroll settling and this call.
            // Storing a position the key does not have would make the
            // dead-anchor fallback resolve from a stale place, so skip it: the
            // next settle writes a current one.
            val position =
                feedItemDao.positionOf(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri, itemKey)
                    ?: return
            partitionStateDao.saveAnchor(
                accountDid = feedKey.accountDid,
                feedType = feedKey.feedType.name,
                feedUri = feedKey.feedUri,
                itemKey = itemKey,
                position = position,
                offset = offset,
            )
        }

        override fun newPostAuthors(feedKey: FeedKey): Flow<ImmutableList<AuthorUi>> =
            partitionStateDao
                .observe(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)
                .flatMapLatest { state ->
                    // The waterline is NEVER the reader's anchor. The anchor is
                    // where they are *now*, so using it means everything they
                    // scrolled past counts as newly arrived: scroll down, and the
                    // pill announces the posts just read. That was the bug —
                    // visible on Following, which stores an anchor on every
                    // scroll settle, and on generator feeds through anchor rows
                    // left behind by builds predating the `supportsSince` gate.
                    //
                    // Position 0 is the top of the last destructive refresh, so
                    // only a prepend's negative positions are above it. A
                    // dismissal moves the mark up once the reader acknowledges
                    // what arrived.
                    val above = state?.pillDismissedPosition ?: 0
                    feedItemDao.leafPostsAbove(
                        feedKey.accountDid,
                        feedKey.feedType.name,
                        feedKey.feedUri,
                        position = above,
                        limit = PILL_FACE_CANDIDATES,
                    )
                }.map { posts ->
                    // Distinct by author: three faces from three people says
                    // more than the same person three times.
                    //
                    // Which is why the query asks for more rows than the pill
                    // shows: one person on a burst owns the newest three
                    // entries often enough that de-duplicating a LIMIT 3 would
                    // routinely leave a single face. Over-fetch, then cut.
                    val viewerDid = currentViewerDid()
                    val viewerIsGuest = sessionStateProvider.viewerIsGuest
                    posts
                        .mapNotNull { post -> post.toPostViewOrNull()?.toPostUiCore(viewerDid, viewerIsGuest)?.author }
                        .distinctBy { author -> author.did }
                        .take(FeedRepository.PILL_FACES)
                        .toImmutableList()
                }

        private fun currentViewerDid(): String? = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did

        override suspend fun dismissNewPosts(feedKey: FeedKey) {
            // The current top IS the waterline: everything above the reader
            // right now is what they are acknowledging.
            val top =
                feedItemDao.minPosition(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)
                    ?: return
            partitionStateDao.dismissPillAbove(
                accountDid = feedKey.accountDid,
                feedType = feedKey.feedType.name,
                feedUri = feedKey.feedUri,
                position = top,
            )
        }

        override suspend fun clearAnchor(feedKey: FeedKey) = partitionStateDao.clearAnchor(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)

        override suspend fun trimToCap(
            feedKey: FeedKey,
            cap: Int,
            anchorItemPosition: Int?,
            ceiling: Int,
        ) {
            val did = feedKey.accountDid
            val type = feedKey.feedType.name
            val uri = feedKey.feedUri
            transactionRunner.run {
                // The projection first, and by row count: it is the grain the
                // reader actually sees, and the grain the anchor is expressed
                // in. The old trim bounded `feed_post` alone, which left this
                // table, its members and the post store growing without limit —
                // measured at 5510 projection rows against a 5250-row cap.
                val itemCut =
                    cutOff(
                        cap = cap,
                        ceiling = ceiling,
                        anchorPosition = anchorItemPosition,
                        positionAtOffset = { offset -> feedItemDao.positionAtOffsetFromTop(did, type, uri, offset) },
                    )
                if (itemCut != null) feedItemDao.deleteOlderThan(did, type, uri, itemCut)

                // Entries are tied to the projection by CONTENT, not by count:
                // a self-thread chain folds several entries into one item, so
                // trimming both to the same number would leave a surviving item
                // whose entries are gone and a re-projection unable to rebuild
                // it. Whatever the surviving items reference stays, and the cap
                // only ever extends that.
                val referenced = feedPostDao.oldestReferencedByProjection(did, type, uri)
                val entryCut =
                    cutOff(
                        cap = cap,
                        ceiling = ceiling,
                        anchorPosition = referenced,
                        positionAtOffset = { offset -> feedPostDao.positionAtOffsetFromTop(did, type, uri, offset) },
                    )
                if (entryCut != null) feedPostDao.deleteOlderThan(did, type, uri, entryCut)

                // Last, and reference-counted: a post with no position in any
                // partition can still be a cluster's root or parent, so
                // position arithmetic cannot see whether it is still needed
                // (D24). Running it after both deletes means the rows that just
                // went are no longer holding anything alive.
                cachedPostDao.deleteUnreferenced(did)
            }
        }

        /**
         * The oldest position to keep: the newest [cap] rows, extended to
         * [anchorPosition] when that is deeper, and clamped to [ceiling].
         *
         * `null` means nothing to delete — the grain holds fewer than [cap]
         * rows, so the cut-off is past its end.
         */
        private suspend inline fun cutOff(
            cap: Int,
            ceiling: Int,
            anchorPosition: Int?,
            positionAtOffset: (Int) -> Int?,
        ): Int? {
            val capCut = positionAtOffset(cap - 1) ?: return null
            val extended = if (anchorPosition != null && anchorPosition > capCut) anchorPosition else capCut
            val ceilingCut = positionAtOffset(ceiling - 1)
            return if (ceilingCut != null && extended > ceilingCut) ceilingCut else extended
        }

        override suspend fun clearAccount(accountDid: String) {
            transactionRunner.run {
                // All four grains, not just the entry table. The post store and
                // the projection hold the actual cached content, so clearing
                // only envelopes and cursors would leave a signed-out account's
                // posts readable on disk — which the `core-feed-cache` spec
                // forbids and which adding those tables silently introduced.
                feedPostDao.clearAccount(accountDid)
                feedItemDao.clearAccount(accountDid)
                cachedPostDao.clearAccount(accountDid)
                partitionStateDao.clearAccount(accountDid)
                remoteKeyDao.clearAccount(accountDid)
                // The profile and post-detail thread caches are not feed grains,
                // but they hold the same kind of per-account content (another
                // viewer's relationships, post bodies). This is the account-purge
                // hub the eviction coordinator already calls, so they clear here.
                cachedProfileDao.clearAccount(accountDid)
                threadSnapshotDao.clearAccount(accountDid)
            }
        }
    }

/**
 * Where a reader left a feed: the row, and how far into it.
 *
 * [position] opens the `Pager` at the right page; [itemKey] is what the list
 * scrolls to, since a key is the only identity a rendered row has; [offset]
 * puts the row back where it sat in the viewport rather than snapping it to
 * the top.
 */
data class FeedAnchor(
    val position: Int,
    val itemKey: String,
    val offset: Int,
)

/**
 * How many rows the pill's face query reads before de-duplicating by author.
 *
 * A multiple of [FeedRepository.PILL_FACES] rather than the count itself: the
 * faces have to come from distinct people, and a burst from one account is the
 * ordinary shape of what arrives while a reader is away. Bounded all the same —
 * the window above the anchor can be hundreds of rows, and nothing here needs
 * to read them.
 */
private const val PILL_FACE_CANDIDATES = FeedRepository.PILL_FACES * 5

/**
 * How far below the reader's place the trim on open keeps rows, when that
 * place is deeper than the cap.
 *
 * [FeedRepository.trimToCap] keeps everything from the position it is given
 * upward, and a saved place is the row at the *top* of the viewport. Passing
 * it as it is would delete the rest of the screen the reader left, and the
 * first page would be one local row followed by whatever the network returned
 * for the append cursor, which points past the old tail.
 *
 * Three pages is what Paging's first load reads downward from its key
 * (`PagingConfig`'s default `initialLoadSize`), so the first frame is served
 * whole from the cache. Counted in position values, which is the only unit
 * the trim takes; positions below the head are close to dense, and where they
 * are not this keeps fewer rows, never more.
 */
private const val ROWS_KEPT_BELOW_PLACE = FeedRepository.PAGE_SIZE * 3

private const val TAG = "FeedRepository"

/**
 * Tiny non-null carrier so a nullable [PostUi] can flow through `PagingData`
 * (whose element type is non-null) before the null-dropping `filter`.
 */
private data class PostUiOrNull(
    val value: PostUi?,
)
