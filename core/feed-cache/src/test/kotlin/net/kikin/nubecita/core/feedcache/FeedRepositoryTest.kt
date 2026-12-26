package net.kikin.nubecita.core.feedcache

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.paging.testing.asSnapshot
import app.cash.turbine.test
import io.github.kikin81.atproto.app.bsky.feed.FeedViewPost
import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import net.kikin.nubecita.core.analytics.NoOpAnalyticsClient
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.database.NubecitaDatabase
import net.kikin.nubecita.core.database.dao.CachedPostDao
import net.kikin.nubecita.core.database.dao.CachedProfileDao
import net.kikin.nubecita.core.database.dao.FeedItemDao
import net.kikin.nubecita.core.database.dao.FeedPartitionStateDao
import net.kikin.nubecita.core.database.dao.FeedPostDao
import net.kikin.nubecita.core.database.dao.FeedRemoteKeyDao
import net.kikin.nubecita.core.database.dao.ThreadSnapshotDao
import net.kikin.nubecita.core.database.model.CachedFeedEntry
import net.kikin.nubecita.core.database.model.CachedPostEntity
import net.kikin.nubecita.core.database.model.FeedItemEntity
import net.kikin.nubecita.core.database.model.FeedPartitionRef
import net.kikin.nubecita.core.database.model.FeedPartitionStateEntity
import net.kikin.nubecita.core.database.model.FeedRemoteKeyEntity
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.data.models.FeedItemUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.IOException

@OptIn(ExperimentalPagingApi::class, ExperimentalCoroutinesApi::class)
internal class FeedRepositoryTest {
    private val key = FeedKey.following("did:plc:me")
    private val guestDiscover =
        FeedKey(FeedKey.GUEST_ACCOUNT, FeedType.DISCOVER, "at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot")
    private val feedPostDao = mockk<FeedPostDao>(relaxed = true)
    private val cachedPostDao = mockk<CachedPostDao>(relaxed = true)
    private val projectionWriter = mockk<FeedProjectionWriter>(relaxed = true)
    private val feedItemDao = mockk<FeedItemDao>(relaxed = true)
    private val partitionStateDao = mockk<FeedPartitionStateDao>(relaxed = true)
    private val database = mockk<NubecitaDatabase>(relaxed = true)
    private val remoteKeyDao = mockk<FeedRemoteKeyDao>(relaxed = true)
    private val cachedProfileDao = mockk<CachedProfileDao>(relaxed = true)
    private val threadSnapshotDao = mockk<ThreadSnapshotDao>(relaxed = true)
    private val networkSource = mockk<FeedNetworkSource>(relaxed = true)

    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn("me.bsky.social", "did:plc:me"))
    private val prefs = MutableStateFlow(ModerationPrefs.DEFAULT)

    private val sessionProvider =
        object : SessionStateProvider {
            override val state = session

            override suspend fun refresh() = Unit
        }

    private val moderationPrefs =
        mockk<ModerationPreferencesRepository> {
            every { prefs } returns this@FeedRepositoryTest.prefs
        }

    // No-op mediator so the Pager doesn't hit the network; the PagingSource
    // already returns the seeded rows.
    private val noopMediator =
        object : RemoteMediator<Int, CachedFeedRow>() {
            override suspend fun initialize() = InitializeAction.SKIP_INITIAL_REFRESH

            override suspend fun load(
                loadType: LoadType,
                state: PagingState<Int, CachedFeedRow>,
            ) = MediatorResult.Success(endOfPaginationReached = true)
        }

    private fun repository(
        seed: List<FeedItemUi>,
        rowsLeftAbove: Boolean = false,
        onSourceCreated: () -> Unit = {},
    ): DefaultFeedRepository {
        val factory =
            object : FeedRemoteMediator.Factory {
                override fun create(feedKey: FeedKey) = error("unused — repository wraps in a no-op for the test")
            }
        return TestFeedRepository(
            feedPostDao = feedPostDao,
            cachedPostDao = cachedPostDao,
            feedItemDao = feedItemDao,
            partitionStateDao = partitionStateDao,
            database = database,
            remoteKeyDao = remoteKeyDao,
            mediatorFactory = factory,
            sessionStateProvider = sessionProvider,
            moderationPreferences = moderationPrefs,
            transactionRunner = passthroughRunner,
            feedRefresher =
                FeedRefresher(
                    networkSource = networkSource,
                    feedPostDao = feedPostDao,
                    cachedPostDao = cachedPostDao,
                    projectionWriter = projectionWriter,
                    remoteKeyDao = remoteKeyDao,
                    transactionRunner = passthroughRunner,
                ),
            // PREPEND delegates to the shared FeedCatchUp for the same reason;
            // a real one over the same mocks keeps these tests exercising the
            // actual window allocation rather than a stub of it.
            feedCatchUp =
                FeedCatchUp(
                    networkSource = networkSource,
                    feedPostDao = feedPostDao,
                    feedItemDao = feedItemDao,
                    cachedPostDao = cachedPostDao,
                    projectionWriter = projectionWriter,
                    remoteKeyDao = remoteKeyDao,
                    transactionRunner = passthroughRunner,
                    analytics = NoOpAnalyticsClient(),
                ),
            cachedProfileDao = cachedProfileDao,
            threadSnapshotDao = threadSnapshotDao,
            testMediator = noopMediator,
            testRows = seed,
            rowsLeftAbove = rowsLeftAbove,
            onSourceCreated = onSourceCreated,
        )
    }

    @Test
    fun `normal entity maps to PostUi in the paged stream`() =
        runTest {
            val repo = repository(listOf(item("good", text = "hello", position = 0)))

            val items = repo.pagedFeed(key).asSnapshot()

            assertEquals(1, items.size)
            assertEquals(
                "hello",
                items
                    .single()
                    .asSingle()
                    .post.text,
            )
        }

    @Test
    fun `the paged stream serves the projection unchanged`() =
        runTest {
            // Moderation and the reply tuners are applied where the projection
            // is computed, not here: this layer hands through whatever the
            // source read. The dropping behaviour is covered against the
            // rehydration mapper, which is where it now lives.
            val repo = repository(listOf(item("a", text = "first", position = 0), item("b", text = "second", position = 1)))

            val items = repo.pagedFeed(key).asSnapshot()

            assertEquals(listOf("first", "second"), items.map { it.asSingle().post.text })
        }

    @Test
    fun `head returns at most n posts mapped to PostUi in position order`() =
        runTest {
            val rows =
                MutableStateFlow(
                    listOf(
                        entry("a", text = "first", position = 0),
                        entry("b", text = "second", position = 1),
                    ),
                )
            every { feedPostDao.head("did:plc:me", "FOLLOWING", "", 5) } returns rows
            val repo = repository(emptyList())

            repo.head(key, n = 5).test {
                assertEquals(listOf("first", "second"), awaitItem().map { it.text })
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `head drops a moderation-filtered entity`() =
        runTest {
            // adult content disabled (DEFAULT) -> a porn-labeled post is dropped.
            val rows =
                MutableStateFlow(
                    listOf(
                        entry("ok", text = "kept", position = 0),
                        entry("nsfw", text = "dropped", position = 1, labels = listOf("did:plc:labeler" to "porn")),
                    ),
                )
            every { feedPostDao.head("did:plc:me", "FOLLOWING", "", 10) } returns rows
            val repo = repository(emptyList())

            repo.head(key, n = 10).test {
                assertEquals(listOf("kept"), awaitItem().map { it.text })
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `head emits again on a cache change`() =
        runTest {
            val rows = MutableStateFlow(listOf(entry("a", text = "first", position = 0)))
            every { feedPostDao.head("did:plc:me", "FOLLOWING", "", 5) } returns rows
            val repo = repository(emptyList())

            repo.head(key, n = 5).test {
                assertEquals(listOf("first"), awaitItem().map { it.text })
                rows.value = listOf(entry("a", text = "first", position = 0), entry("b", text = "second", position = 1))
                assertEquals(listOf("first", "second"), awaitItem().map { it.text })
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the trim bounds every grain, not just the entry table`() =
        runTest {
            // The growth bug the scale measurement found: the old trim bounded
            // feed_post alone while the projection, its members and the post
            // store grew without limit.
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 120
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 1499) } returns null
            coEvery { feedPostDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 140
            coEvery { feedPostDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 1499) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null

            repository(emptyList()).trimToCap(key, cap = 100)

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 120) }
            coVerify { feedPostDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 140) }
            // Reference-counted, and last: a context post holds no position, so
            // nothing above could have evicted it.
            coVerify { cachedPostDao.deleteUnreferenced("did:plc:me") }
        }

    @Test
    fun `a partition under the cap is left alone`() =
        runTest {
            coEvery { feedItemDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null

            repository(emptyList()).trimToCap(key, cap = 100)

            coVerify(exactly = 0) { feedItemDao.deleteOlderThan(any(), any(), any(), any()) }
            coVerify(exactly = 0) { feedPostDao.deleteOlderThan(any(), any(), any(), any()) }
            // Still run: a post can be unreferenced without any row being
            // deleted here — a REFRESH replaced the partition it belonged to.
            coVerify { cachedPostDao.deleteUnreferenced("did:plc:me") }
        }

    @Test
    fun `the anchor's backlog survives a cap that would delete it`() =
        runTest {
            // A catch-up writes up to half the cap above the anchor, so the
            // newest `cap` rows are the freshly fetched ones and the reader's
            // unread backlog is everything below. Trimming to the cap here
            // would delete the anchor and the backlog while the app was
            // backgrounded, which is the window this feature exists to protect.
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 40
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 1499) } returns null
            coEvery { feedPostDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null

            repository(emptyList()).trimToCap(key, cap = 100, anchorItemPosition = 310)

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 310) }
        }

    @Test
    fun `an anchor above the cap boundary does not shrink the retention`() =
        runTest {
            // The anchor only ever EXTENDS what is kept. A reader sitting near
            // the top must not cause a deeper trim than the cap asks for.
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 120
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 1499) } returns null
            coEvery { feedPostDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null

            repository(emptyList()).trimToCap(key, cap = 100, anchorItemPosition = 5)

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 120) }
        }

    @Test
    fun `the ceiling bounds the anchor exception`() =
        runTest {
            // Otherwise a reader who never comes back to a deep position keeps
            // that partition alive forever.
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 120
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 299) } returns 400
            coEvery { feedPostDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null

            repository(emptyList()).trimToCap(key, cap = 100, anchorItemPosition = 9_000, ceiling = 300)

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 400) }
        }

    @Test
    fun `entries the surviving projection references are kept`() =
        runTest {
            // Entry positions and item positions are different coordinate
            // spaces — a chain folds several entries into one item — so the
            // two grains are tied by content. An entry trimmed out from under a
            // surviving item would leave a re-projection unable to rebuild it.
            coEvery { feedItemDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
            coEvery { feedPostDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 99) } returns 100
            coEvery { feedPostDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", 1499) } returns null
            coEvery { feedPostDao.oldestReferencedByProjection("did:plc:me", "FOLLOWING", "") } returns 175

            repository(emptyList()).trimToCap(key, cap = 100)

            coVerify { feedPostDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 175) }
        }

    // ---------- the trim on open ----------

    @Test
    fun `opening a feed trims its partition before the Pager exists`() =
        runTest {
            // The whole trigger is the open. No worker, widget or watch takes
            // part, which is the point: the only other caller of the trim
            // returns early for an account that has neither.
            val order = mutableListOf<String>()
            overCap(key)
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null
            coEvery { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 620) } coAnswers { order += "trim" }
            val repo = repository(listOf(item("a", text = "kept", position = 0)), onSourceCreated = { order += "pager" })

            val items = repo.pagedFeed(key).asSnapshot()

            // Before, not beside: a delete under a live source invalidates it,
            // and the reload that follows is what a trim must never cause.
            assertEquals(listOf("trim", "pager"), order)
            assertEquals(listOf("kept"), items.map { it.asSingle().post.text })
            coVerify { cachedPostDao.deleteUnreferenced("did:plc:me") }
        }

    @Test
    fun `the reader's saved place survives the trim on open`() =
        runTest {
            overCap(key)
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state("did:plc:me", "FOLLOWING", "") } returns
                FeedPartitionStateEntity(
                    "did:plc:me",
                    "FOLLOWING",
                    "",
                    anchorItemKey = "single:at://post/a",
                    anchorPosition = 900,
                    anchorOffset = 0,
                )
            coEvery { feedItemDao.positionOf("did:plc:me", "FOLLOWING", "", "single:at://post/a") } returns 900

            repository(emptyList()).pagedFeed(key, initialPosition = 900).first()

            // Extended past the anchor, not cut at the cap. The anchor is the
            // row at the top of the screen the reader left, so the first load
            // below it stays too: cutting at the anchor itself would leave one
            // local row and fill the rest of the screen from the network.
            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 900 + FIRST_LOAD) }
            coVerify(exactly = 0) { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 620) }
        }

    @Test
    fun `the position a Pager is about to open at is kept even with no stored anchor`() =
        runTest {
            // The caller resolved a place and is about to read from it. Trust
            // that over a second lookup that could disagree — a scroll settling
            // between the two would otherwise trim the row out from under the
            // first page.
            overCap(key)
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null

            repository(emptyList()).pagedFeed(key, initialPosition = 700).first()

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 700 + FIRST_LOAD) }
        }

    @Test
    fun `opening one feed trims the account's other partitions too`() =
        runTest {
            // A feed scrolled deep once and never opened again would otherwise
            // keep whatever that one sitting left behind.
            val generator = FeedKey("did:plc:me", FeedType.CUSTOM, "at://did:plc:gen/app.bsky.feed.generator/cats")
            overCap(generator)
            capCutAt(generator, position = 510)

            repository(emptyList()).pagedFeed(key).first()

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "CUSTOM", generator.feedUri, 510) }
            coVerify(exactly = 0) { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", any()) }
        }

    @Test
    fun `a partition another Pager is reading is left alone until that Pager is gone`() =
        runTest {
            val list = FeedKey("did:plc:me", FeedType.LIST, "at://did:plc:me/app.bsky.graph.list/friends")
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null
            val repo = repository(emptyList())

            // Following is open and stays open — nothing over the cap yet.
            val following = launch { repo.pagedFeed(key).collect { } }
            runCurrent()

            // It grows past the cap while it is being read, then a second
            // screen opens a different feed.
            overCap(key)
            repo.pagedFeed(list).first()
            coVerify(exactly = 0) { feedItemDao.deleteOlderThan(any(), any(), any(), any()) }

            // Once nothing reads it, the next open of anything trims it.
            following.cancelAndJoin()
            repo.pagedFeed(list).first()
            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 620) }
        }

    @Test
    fun `an open cancelled during its trim does not count as a reader`() =
        runTest {
            // The one place a cancelled open can stop short of its Pager. If
            // it had registered by then, nothing would ever unregister it and
            // the partition would look read for the life of the process.
            val list = FeedKey("did:plc:me", FeedType.LIST, "at://did:plc:me/app.bsky.graph.list/friends")
            coEvery { feedPostDao.partitionsOver(any(), any()) } coAnswers { awaitCancellation() }
            val repo = repository(emptyList())
            val abandoned = launch { repo.pagedFeed(key).collect { } }
            runCurrent()
            abandoned.cancelAndJoin()

            overCap(key)
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null
            repo.pagedFeed(list).first()

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 620) }
        }

    @Test
    fun `a feed opened well below the top fetches what arrived above it, once`() =
        runTest {
            // Paging prepends only once it has loaded up to the top, which a
            // reader this far down does not reach.
            stubCatchUp()
            val repo = repository(emptyList(), rowsLeftAbove = true)

            val reading = launch { repo.pagedFeed(key, initialPosition = 60).collect { } }
            advanceUntilIdle()
            reading.cancel()

            coVerify(exactly = 1) { networkSource.fetchPage(key, cursor = null, since = "boundary", limit = any()) }
        }

    @Test
    fun `a feed opened near the top leaves the catch-up to Paging`() =
        runTest {
            stubCatchUp()

            val reading = launch { repository(emptyList()).pagedFeed(key, initialPosition = 3).collect { } }
            advanceUntilIdle()
            reading.cancel()

            coVerify(exactly = 0) { networkSource.fetchPage(any(), any(), any(), any()) }
        }

    @Test
    fun `a catch-up that fails on open does not stop the feed`() =
        runTest {
            stubCatchUp()
            val repo = repository(listOf(item("a", text = "cached", position = 60)), rowsLeftAbove = true)

            val items = repo.pagedFeed(key, initialPosition = 60).asSnapshot()

            assertEquals(listOf("cached"), items.map { it.asSingle().post.text })
        }

    @Test
    fun `the first guest open of the process clears every guest grain and no account's`() =
        runTest {
            // The cold start. Rows a guest read in an earlier process would
            // otherwise flash up before Discover's refresh replaces them.
            session.value = SessionState.SignedOut

            repository(emptyList()).pagedFeed(guestDiscover).first()

            coVerify(exactly = 1) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 1) { feedItemDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 1) { cachedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 1) { partitionStateDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 1) { remoteKeyDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 0) { feedPostDao.clearAccount("did:plc:me") }
        }

    @Test
    fun `a second guest open in the same session keeps the guest rows`() =
        runTest {
            // Pushing a custom feed from Search, or coming back to Discover,
            // must not throw away what the guest is already reading.
            session.value = SessionState.SignedOut
            val repo = repository(emptyList())

            repo.pagedFeed(guestDiscover).first()
            repo.pagedFeed(FeedKey(FeedKey.GUEST_ACCOUNT, FeedType.CUSTOM, "at://did:plc:gen/app.bsky.feed.generator/cats")).first()

            coVerify(exactly = 1) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
        }

    @Test
    fun `a guest after a sign-out does not see what was browsed before the sign-in`() =
        runTest {
            // A sign-out, or a session that expired. The account's open
            // cleared what the reader browsed as a guest before signing in,
            // so the next guest open has nothing left to clear.
            session.value = SessionState.SignedOut
            val repo = repository(emptyList())
            repo.pagedFeed(guestDiscover).first()

            session.value = SessionState.SignedIn("me.bsky.social", "did:plc:me")
            repo.pagedFeed(key).first()
            session.value = SessionState.SignedOut
            repo.pagedFeed(guestDiscover).first()

            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 0) { feedPostDao.clearAccount("did:plc:me") }
        }

    @Test
    fun `a signed-in open clears nothing`() =
        runTest {
            // No cost on a signed-in cold start, and the account's own rows
            // are the cache this whole module exists to keep.
            repository(emptyList()).pagedFeed(key).first()

            coVerify(exactly = 0) { feedPostDao.clearAccount(any()) }
            coVerify(exactly = 0) { cachedPostDao.clearAccount(any()) }
        }

    @Test
    fun `guest rows a guest Pager is still reading are not cleared under it`() =
        runTest {
            session.value = SessionState.SignedOut
            val repo = repository(emptyList())
            val reading = launch { repo.pagedFeed(guestDiscover).collect { } }
            runCurrent()

            // An account's feed opens while the guest one is still collected,
            // and then a second guest feed opens beside it.
            repo.pagedFeed(key).first()
            repo.pagedFeed(guestDiscover).first()
            coVerify(exactly = 1) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }

            // Once nothing reads the guest rows, the next guest open clears them.
            reading.cancelAndJoin()
            repo.pagedFeed(guestDiscover).first()
            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
        }

    @Test
    fun `an account's feed opening after a guest feed clears the guest rows`() =
        runTest {
            // The guest signed in and pulled to refresh: the screen re-binds
            // from the guest partition to the account's, and nothing is left
            // reading the guest rows.
            session.value = SessionState.SignedOut
            val repo = repository(emptyList())
            repo.pagedFeed(guestDiscover).first()

            session.value = SessionState.SignedIn("me.bsky.social", "did:plc:me")
            repo.pagedFeed(key).first()

            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
            coVerify(exactly = 0) { feedPostDao.clearAccount("did:plc:me") }
        }

    @Test
    fun `an account's feed opening while a guest feed is still read clears it at a later open`() =
        runTest {
            // Signing in adds Following beside the Discover page, which keeps
            // the guest partition until the reader refreshes it.
            session.value = SessionState.SignedOut
            val repo = repository(emptyList())
            val guestPage = launch { repo.pagedFeed(guestDiscover).collect { } }
            runCurrent()

            session.value = SessionState.SignedIn("me.bsky.social", "did:plc:me")
            repo.pagedFeed(key).first()
            coVerify(exactly = 1) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }

            guestPage.cancelAndJoin()
            repo.pagedFeed(key).first()
            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }

            // Nothing left to clear after that.
            repo.pagedFeed(key).first()
            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
        }

    @Test
    fun `a guest clear that fails does not stop the feed opening`() =
        runTest {
            session.value = SessionState.SignedOut
            coEvery { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) } throws IllegalStateException("disk full")
            val repo = repository(listOf(item("a", text = "kept", position = 0)))

            val items = repo.pagedFeed(guestDiscover).asSnapshot()
            assertEquals(listOf("kept"), items.map { it.asSingle().post.text })

            // Still stale, so the next guest open tries again.
            repo.pagedFeed(guestDiscover).first()
            coVerify(exactly = 2) { feedPostDao.clearAccount(FeedKey.GUEST_ACCOUNT) }
        }

    @Test
    fun `a cache within its cap costs one read and no transaction`() =
        runTest {
            coEvery { feedPostDao.partitionsOver("did:plc:me", FeedRepository.DEFAULT_CAP) } returns emptyList()

            repository(emptyList()).pagedFeed(key).first()

            coVerify(exactly = 1) { feedPostDao.partitionsOver(any(), any()) }
            coVerify(exactly = 0) { feedItemDao.positionAtOffsetFromTop(any(), any(), any(), any()) }
            coVerify(exactly = 0) { cachedPostDao.deleteUnreferenced(any()) }
        }

    @Test
    fun `a trim that fails does not stop the feed opening`() =
        runTest {
            coEvery { feedPostDao.partitionsOver(any(), any()) } throws IllegalStateException("disk")
            val repo = repository(listOf(item("a", text = "still here", position = 0)))

            val items = repo.pagedFeed(key).asSnapshot()

            assertEquals(listOf("still here"), items.map { it.asSingle().post.text })
        }

    @Test
    fun `one partition failing to trim does not skip the next`() =
        runTest {
            val generator = FeedKey("did:plc:me", FeedType.CUSTOM, "at://did:plc:gen/app.bsky.feed.generator/cats")
            overCap(key, generator)
            capCutAt(generator, position = 510)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null
            coEvery { feedItemDao.positionAtOffsetFromTop("did:plc:me", "FOLLOWING", "", any()) } throws IllegalStateException("disk")

            repository(emptyList()).pagedFeed(key).first()

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "CUSTOM", generator.feedUri, 510) }
        }

    @Test
    fun `a partition of a kind this build does not know is skipped`() =
        runTest {
            // Rows written by a newer build and read after a downgrade. Not
            // this build's to delete, and not worth failing an open over.
            coEvery { feedPostDao.partitionsOver("did:plc:me", FeedRepository.DEFAULT_CAP) } returns
                listOf(FeedPartitionRef("NOT_A_FEED_TYPE", "at://somewhere"))

            repository(emptyList()).pagedFeed(key).first()

            coVerify(exactly = 0) { feedItemDao.deleteOlderThan(any(), any(), any(), any()) }
        }

    @Test
    fun `a place within the cap does not deepen the trim`() =
        runTest {
            // The place only ever extends what is kept. A reader near the top
            // gets the plain cap, margin or no margin.
            overCap(key)
            capCutAt(key, position = 620)
            coEvery { partitionStateDao.state(any(), any(), any()) } returns null

            repository(emptyList()).pagedFeed(key, initialPosition = 40).first()

            coVerify { feedItemDao.deleteOlderThan("did:plc:me", "FOLLOWING", "", 620) }
        }

    /** Reports [partitions] as holding more than the cap. */
    private fun overCap(vararg partitions: FeedKey) {
        coEvery { feedPostDao.partitionsOver("did:plc:me", FeedRepository.DEFAULT_CAP) } returns
            partitions.map { FeedPartitionRef(it.feedType.name, it.feedUri) }
    }

    /** Puts [feedKey]'s cap-th item at [position], with nothing else bounding the trim. */
    private fun capCutAt(
        feedKey: FeedKey,
        position: Int,
    ) {
        val (did, type, uri) = Triple(feedKey.accountDid, feedKey.feedType.name, feedKey.feedUri)
        coEvery { feedItemDao.positionAtOffsetFromTop(did, type, uri, FeedRepository.DEFAULT_CAP - 1) } returns position
        coEvery { feedItemDao.positionAtOffsetFromTop(did, type, uri, FeedRepository.HARD_CEILING - 1) } returns null
        coEvery { feedPostDao.positionAtOffsetFromTop(any(), any(), any(), any()) } returns null
        coEvery { feedPostDao.oldestReferencedByProjection(any(), any(), any()) } returns null
    }

    // ---------- the reader's place ----------

    @Test
    fun `the anchor resolves by key, carrying its stored offset`() =
        runTest {
            // The key is what survives a re-projection moving the row, so it
            // is tried first and the position it resolves to may differ from
            // the one stored.
            coEvery { partitionStateDao.state("did:plc:me", "FOLLOWING", "") } returns
                FeedPartitionStateEntity(
                    "did:plc:me",
                    "FOLLOWING",
                    "",
                    anchorItemKey = "single:at://post/a",
                    anchorPosition = 40,
                    anchorOffset = -24,
                )
            coEvery { feedItemDao.positionOf("did:plc:me", "FOLLOWING", "", "single:at://post/a") } returns 37

            assertEquals(
                FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = -24),
                repository(emptyList()).anchor(key),
            )
        }

    @Test
    fun `a dead anchor resolves downward, to the first surviving row below it`() =
        runTest {
            // D11: the items just under where the reader stopped are the ones
            // they had not read. Landing above would re-show what they
            // finished, which is the one outcome worse than landing at the top.
            coEvery { partitionStateDao.state("did:plc:me", "FOLLOWING", "") } returns
                FeedPartitionStateEntity(
                    "did:plc:me",
                    "FOLLOWING",
                    "",
                    anchorItemKey = "single:at://post/deleted",
                    anchorPosition = 40,
                    anchorOffset = -24,
                )
            coEvery { feedItemDao.positionOf(any(), any(), any(), any()) } returns null
            coEvery { feedItemDao.firstAtOrBelow("did:plc:me", "FOLLOWING", "", 40) } returns
                itemRow(position = 43, key = "single:at://post/next")

            val anchor = repository(emptyList()).anchor(key)

            assertEquals(43, anchor?.position)
            assertEquals("single:at://post/next", anchor?.itemKey)
            // Offset 0: the stored one measured a scroll into a row that is
            // gone, and a different row is a different height.
            assertEquals(0, anchor?.offset)
        }

    @Test
    fun `an anchor below everything that survived resolves to nothing`() =
        runTest {
            // The reader was in a stretch the trim has since evicted. Opening
            // at the top is the honest answer; there is no backlog left to
            // return them to.
            coEvery { partitionStateDao.state("did:plc:me", "FOLLOWING", "") } returns
                FeedPartitionStateEntity(
                    "did:plc:me",
                    "FOLLOWING",
                    "",
                    anchorItemKey = "single:at://post/evicted",
                    anchorPosition = 900,
                )
            coEvery { feedItemDao.positionOf(any(), any(), any(), any()) } returns null
            coEvery { feedItemDao.firstAtOrBelow(any(), any(), any(), any()) } returns null

            assertNull(repository(emptyList()).anchor(key))
        }

    @Test
    fun `a partition with no anchor restores nothing`() =
        runTest {
            coEvery { partitionStateDao.state(any(), any(), any()) } returns
                FeedPartitionStateEntity("did:plc:me", "FOLLOWING", "", prefsFingerprint = "replies=false")

            assertNull(repository(emptyList()).anchor(key))
        }

    @Test
    fun `a generator feed keeps no place, and asks the database nothing about one`() =
        runTest {
            // D14. A generator refreshes on open, so the partition a place
            // referred to is gone before anyone could be put back in it. The
            // gate lives here rather than at each screen, and the `coVerify`
            // is the point: reading or writing the row at all would mean a
            // later caller could still get a place out of it.
            val discover = FeedKey("did:plc:me", FeedType.DISCOVER, "at://feed/whats-hot")

            val repo = repository(emptyList())
            repo.saveAnchor(discover, itemKey = "single:at://post/a", offset = -8)

            assertNull(repo.anchor(discover))
            coVerify(exactly = 0) { partitionStateDao.saveAnchor(any(), any(), any(), any(), any(), any()) }
            coVerify(exactly = 0) { partitionStateDao.state("did:plc:me", "DISCOVER", any()) }
        }

    @Test
    fun `saving an anchor resolves its position first`() =
        runTest {
            coEvery { feedItemDao.positionOf("did:plc:me", "FOLLOWING", "", "single:at://post/a") } returns 12

            repository(emptyList()).saveAnchor(key, itemKey = "single:at://post/a", offset = -8)

            coVerify {
                partitionStateDao.saveAnchor(
                    accountDid = "did:plc:me",
                    feedType = "FOLLOWING",
                    feedUri = "",
                    itemKey = "single:at://post/a",
                    position = 12,
                    offset = -8,
                )
            }
        }

    @Test
    fun `an anchor whose row has gone is not written at all`() =
        runTest {
            // A refresh landed between the scroll settling and this write.
            // Storing a position the key does not have would make the
            // dead-anchor fallback resolve from a stale place; the next settle
            // writes a current one.
            coEvery { feedItemDao.positionOf(any(), any(), any(), any()) } returns null

            repository(emptyList()).saveAnchor(key, itemKey = "single:at://post/gone", offset = 0)

            coVerify(exactly = 0) { partitionStateDao.saveAnchor(any(), any(), any(), any(), any(), any()) }
        }

    @Test
    fun `clearing the anchor leaves the rest of the partition state`() =
        runTest {
            repository(emptyList()).clearAnchor(key)

            coVerify { partitionStateDao.clearAnchor("did:plc:me", "FOLLOWING", "") }
            coVerify(exactly = 0) { partitionStateDao.upsert(any()) }
        }

    // ---------- the new-posts pill ----------

    @Test
    fun `entries written above the reader raise the pill`() =
        runTest {
            // The case the pill exists for: the background worker prepended
            // while the app was away, so there is no in-session event to
            // observe — only rows written ABOVE the last refresh's top, which
            // a prepend gives negative positions (D20). Note the anchor is set
            // and deliberately ignored: where the reader is sitting has no
            // bearing on what arrived.
            coEvery { partitionStateDao.observe("did:plc:me", "FOLLOWING", "") } returns
                flowOf(FeedPartitionStateEntity("did:plc:me", "FOLLOWING", "", anchorPosition = 12))
            coEvery {
                feedItemDao.leafPostsAbove("did:plc:me", "FOLLOWING", "", position = 0, limit = 15)
            } returns flowOf(listOf(cachedPost("at://new/1", "did:plc:nova"), cachedPost("at://new/2", "did:plc:theo")))

            val authors = repository(emptyList()).newPostAuthors(key).first()

            assertEquals(listOf("did:plc:nova", "did:plc:theo"), authors.map { it.did })
        }

    @Test
    fun `a generator feed shows no pill no matter how far the reader scrolled`() =
        runTest {
            // The phantom-pill report: open For You, scroll, and the pill
            // appears even though nothing new arrived. A generator cannot
            // prepend, so every row it has sits at position 0 or below the
            // reader — there is never anything "above" to announce.
            val forYou = FeedKey("did:plc:me", FeedType.CUSTOM, "at://did:plc:x/app.bsky.feed.generator/for-you")
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns flowOf(null)
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns flowOf(emptyList())

            val faces = repository(emptyList()).newPostAuthors(forYou).first()

            assertEquals(emptyList<String>(), faces.map { it.did })
            // Position 0 is the waterline for a partition with no state.
            coVerify { feedItemDao.leafPostsAbove(any(), any(), any(), position = 0, limit = any()) }
        }

    @Test
    fun `a stale anchor left by an older build no longer raises the pill`() =
        runTest {
            // Reproduces the reported bug. `saveAnchor` is gated on
            // `supportsSince` since 1.366.0, but the gate only stops NEW
            // writes — a row written by an older build keeps its
            // anchorPosition forever, and the pill treats it as the waterline.
            // Everything the reader scrolled past is then "above" them.
            val forYou = FeedKey("did:plc:me", FeedType.CUSTOM, "at://did:plc:x/app.bsky.feed.generator/for-you")
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns
                flowOf(
                    FeedPartitionStateEntity(
                        "did:plc:me",
                        FeedType.CUSTOM.name,
                        forYou.feedUri,
                        anchorPosition = 12,
                    ),
                )
            // Rows the reader already scrolled past, which the stale anchor
            // used to turn into "new posts".
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), position = 12, limit = any()) } returns
                flowOf(listOf(cachedPost("at://old/1", "did:plc:nova")))
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), position = 0, limit = any()) } returns
                flowOf(emptyList())

            val faces = repository(emptyList()).newPostAuthors(forYou).first()

            assertEquals(emptyList<String>(), faces.map { it.did })
            // The stale anchor is never consulted; the waterline stays at 0.
            coVerify { feedItemDao.leafPostsAbove(any(), any(), any(), position = 0, limit = any()) }
        }

    @Test
    fun `scrolling down Following must not announce the posts just scrolled past`() =
        runTest {
            // Following DOES store an anchor on every scroll settle, so if the
            // anchor is the waterline then simply scrolling turns already-read
            // posts into "new" ones. Nothing arrived here: the partition holds
            // only what a refresh wrote at 0..n and the reader is at 12.
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns
                flowOf(FeedPartitionStateEntity("did:plc:me", "FOLLOWING", "", anchorPosition = 12))
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), position = 0, limit = any()) } returns
                flowOf(emptyList())
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), position = 12, limit = any()) } returns
                flowOf(listOf(cachedPost("at://read/1", "did:plc:nova")))

            val faces = repository(emptyList()).newPostAuthors(key).first()

            assertEquals(emptyList<String>(), faces.map { it.did })
        }

    @Test
    fun `nothing above the reader means no pill`() =
        runTest {
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns
                flowOf(FeedPartitionStateEntity("did:plc:me", "FOLLOWING", "", anchorPosition = 12))
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns flowOf(emptyList())

            assertEquals(emptyList<String>(), repository(emptyList()).newPostAuthors(key).first().map { it.did })
        }

    @Test
    fun `a dismissal, not the anchor, is the waterline once it exists`() =
        runTest {
            // Dismissing has to beat the anchor or the pill would come back on
            // the next composition, since the rows are still above the reader.
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns
                flowOf(
                    FeedPartitionStateEntity(
                        "did:plc:me",
                        "FOLLOWING",
                        "",
                        anchorPosition = 12,
                        pillDismissedPosition = -250,
                    ),
                )
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns flowOf(emptyList())

            repository(emptyList()).newPostAuthors(key).first()

            // Queried above the dismissal, not above the anchor.
            coVerify { feedItemDao.leafPostsAbove("did:plc:me", "FOLLOWING", "", position = -250, limit = 15) }
        }

    @Test
    fun `with neither anchor nor dismissal the waterline is the top of the last refresh`() =
        runTest {
            // Position 0 is where a destructive refresh starts writing, so a
            // prepend's negative positions are above it and a reader who never
            // scrolled still gets told about new posts.
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns flowOf(null)
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns flowOf(emptyList())

            repository(emptyList()).newPostAuthors(key).first()

            coVerify { feedItemDao.leafPostsAbove("did:plc:me", "FOLLOWING", "", position = 0, limit = 15) }
        }

    @Test
    fun `a burst from one account does not crowd out the people behind it`() =
        runTest {
            // The ordinary shape of an absence: one account posts a thread,
            // and two other people post once each behind it. De-duplicating a
            // query that stopped at three rows would show nova alone, so the
            // query reads further than the pill shows.
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns flowOf(null)
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns
                flowOf(
                    listOf(
                        cachedPost("at://new/1", "did:plc:nova"),
                        cachedPost("at://new/2", "did:plc:nova"),
                        cachedPost("at://new/3", "did:plc:nova"),
                        cachedPost("at://new/4", "did:plc:theo"),
                        cachedPost("at://new/5", "did:plc:wren"),
                    ),
                )

            val authors = repository(emptyList()).newPostAuthors(key).first()

            assertEquals(listOf("did:plc:nova", "did:plc:theo", "did:plc:wren"), authors.map { it.did })
            // The mocked DAO hands back five rows whatever the limit, so the
            // over-fetch itself is pinned here rather than inferred from them.
            coVerify { feedItemDao.leafPostsAbove(any(), any(), any(), any(), limit = 15) }
        }

    @Test
    fun `more distinct people than the pill holds are cut to its width`() =
        runTest {
            // Over-fetching is for de-duplication, not for a wider pill.
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns flowOf(null)
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns
                flowOf((1..6).map { cachedPost("at://new/$it", "did:plc:p$it") })

            assertEquals(3, repository(emptyList()).newPostAuthors(key).first().size)
        }

    @Test
    fun `the same author twice shows one face`() =
        runTest {
            coEvery { partitionStateDao.observe(any(), any(), any()) } returns flowOf(null)
            coEvery { feedItemDao.leafPostsAbove(any(), any(), any(), any(), any()) } returns
                flowOf(listOf(cachedPost("at://new/1", "did:plc:nova"), cachedPost("at://new/2", "did:plc:nova")))

            assertEquals(1, repository(emptyList()).newPostAuthors(key).first().size)
        }

    @Test
    fun `dismissing records the current top as the waterline`() =
        runTest {
            // Everything above the reader right now is what they acknowledged;
            // a later arrival lands above that mark and raises the pill again.
            coEvery { feedItemDao.minPosition("did:plc:me", "FOLLOWING", "") } returns -250

            repository(emptyList()).dismissNewPosts(key)

            coVerify { partitionStateDao.dismissPillAbove("did:plc:me", "FOLLOWING", "", -250) }
        }

    @Test
    fun `dismissing an empty partition writes nothing`() =
        runTest {
            coEvery { feedItemDao.minPosition(any(), any(), any()) } returns null

            repository(emptyList()).dismissNewPosts(key)

            coVerify(exactly = 0) { partitionStateDao.dismissPillAbove(any(), any(), any(), any()) }
        }

    @Test
    fun `clearAccount clears every grain, not just the entry table`() =
        runTest {
            // Sign-out has to remove the content, and the content is in the post
            // store and the projection — the entry table holds only references.
            // Clearing envelopes and cursors alone would leave a signed-out
            // account's posts readable on disk.
            repository(emptyList()).clearAccount("did:plc:me")
            coVerify { feedPostDao.clearAccount("did:plc:me") }
            coVerify { feedItemDao.clearAccount("did:plc:me") }
            coVerify { cachedPostDao.clearAccount("did:plc:me") }
            coVerify { partitionStateDao.clearAccount("did:plc:me") }
            coVerify { remoteKeyDao.clearAccount("did:plc:me") }
            // The profile and post-detail thread caches hold another viewer's
            // relationship data and post bodies too — sign-out clears them with
            // the feed, in the same transaction.
            coVerify { cachedProfileDao.clearAccount("did:plc:me") }
            coVerify { threadSnapshotDao.clearAccount("did:plc:me") }
        }

    @Test
    fun `refresh delegates to FeedRefresher`() =
        runTest {
            // Empty page + null cursor -> endOfPaginationReached == true; the
            // delegated FeedRefresher fetches page 1 and writes through.
            coEvery { networkSource.fetchPage(key, cursor = null) } returns Result.success(FeedNetworkPage(emptyList<FeedViewPost>(), null))

            val result = repository(emptyList()).refresh(key)

            assertEquals(Result.success(true), result)
            coVerify { networkSource.fetchPage(key, cursor = null) }
            coVerify { feedPostDao.clearPartition("did:plc:me", "FOLLOWING", "") }
        }

    private val passthroughRunner =
        object : FeedCacheTransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T = block()
        }

    @Test
    fun `head is undeduplicated - two entries in one thread both survive`() =
        runTest {
            // The projection would collapse these to one item: they share a
            // thread root, and thread-root de-duplication keeps the first. The
            // widget and the watch render a flat list and want both, so head
            // must not go through the projection.
            val rows =
                MutableStateFlow(
                    listOf(
                        entry("r1", text = "first reply", position = 0),
                        entry("r2", text = "second reply", position = 1),
                    ),
                )
            every { feedPostDao.head("did:plc:me", "FOLLOWING", "", 10) } returns rows
            val repo = repository(emptyList())

            repo.head(key, n = 10).test {
                assertEquals(listOf("first reply", "second reply"), awaitItem().map { it.text })
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `head never reads the projection`() =
        runTest {
            // The structural guarantee behind D15, and the one a future change
            // is most likely to break: routing head through feed_item would
            // silently apply the reply tuners and de-duplication to the widget
            // and the watch, which curate nothing and expect every entry.
            val rows = MutableStateFlow(listOf(entry("a", text = "only", position = 0)))
            every { feedPostDao.head("did:plc:me", "FOLLOWING", "", 3) } returns rows
            val repo = repository(emptyList())

            repo.head(key, n = 3).test {
                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }

            coVerify(exactly = 0) { feedItemDao.itemsIn(any(), any(), any()) }
            coVerify(exactly = 0) { feedItemDao.itemsFrom(any(), any(), any(), any(), any()) }
        }

    /**
     * One joined entry row, as `head` reads them — built from the two
     * production write mappers so a test cannot serve a pairing the write path
     * would never produce.
     */
    private fun entry(
        tail: String,
        text: String,
        position: Int,
        labels: List<Pair<String, String>> = emptyList(),
    ): CachedFeedEntry {
        val wire = FeedViewPost(post = wirePost(tail, text, labels))
        val envelope = wire.toFeedPostEntity(key, position)
        return CachedFeedEntry(
            position = envelope.position,
            uri = envelope.uri,
            repostedByDid = envelope.repostedByDid,
            repostedByLabel = envelope.repostedByLabel,
            replyRootUri = envelope.replyRootUri,
            replyParentUri = envelope.replyParentUri,
            post = wire.toCachedPosts(key).first { it.uri == envelope.uri },
        )
    }

    /** A partition that can catch up, over a network that cannot be reached. */
    private fun stubCatchUp() {
        coEvery { remoteKeyDao.remoteKey("did:plc:me", "FOLLOWING", "") } returns
            FeedRemoteKeyEntity(
                accountDid = "did:plc:me",
                feedType = "FOLLOWING",
                feedUri = "",
                nextCursor = "older",
                boundarySince = "boundary",
            )
        coEvery { networkSource.fetchPage(any(), any(), any(), any()) } returns Result.failure(IOException("offline"))
    }

    /** The rendered post inside a paged row — the shape every assertion here is about. */
    private fun CachedFeedRow.asSingle(): FeedItemUi.Single = (this as CachedFeedRow.Item).item as FeedItemUi.Single

    /** A stored post whose blob carries [authorDid] — what the pill reads faces from. */
    private fun cachedPost(
        uri: String,
        authorDid: String,
    ) = CachedPostEntity(
        accountDid = "did:plc:me",
        uri = uri,
        cid = "bafyreipill000000000000000000000000000000000000",
        authorDid = authorDid,
        postBlob =
            """
            {
              "${'$'}type": "app.bsky.feed.defs#postView",
              "uri": "$uri",
              "cid": "bafyreipill000000000000000000000000000000000000",
              "author": { "did": "$authorDid", "handle": "${authorDid.substringAfterLast(':')}.bsky.social" },
              "record": { "${'$'}type": "app.bsky.feed.post", "text": "new post", "createdAt": "2026-04-26T12:00:00Z" },
              "indexedAt": "2026-04-26T12:00:00Z"
            }
            """.trimIndent(),
    )

    /** A projection row as the DAO returns it — what the dead-anchor fallback resolves to. */
    private fun itemRow(
        position: Int,
        key: String,
    ) = FeedItemEntity(
        accountDid = "did:plc:me",
        feedType = "FOLLOWING",
        feedUri = "",
        position = position,
        rowType = FeedItemEntity.ROW_TYPE_ITEM,
        variant = "single",
        itemKey = key,
        leafUri = key.substringAfter(':'),
        suppressedReplyCount = 0,
    )

    /** One rendered item, as the projection would have produced it. */
    private fun item(
        tail: String,
        text: String,
        position: Int,
        labels: List<Pair<String, String>> = emptyList(),
    ): FeedItemUi =
        FeedItemUi.Single(
            requireNotNull(entry(tail, text, position, labels).toPostUi("did:plc:me", ModerationPrefs.DEFAULT)),
        )
}

/**
 * Subclass that swaps the assisted mediator factory for a fixed no-op mediator,
 * so the Pager runs purely against the seeded [FakePagingSource] on the JVM.
 */
@OptIn(ExperimentalPagingApi::class)
private class TestFeedRepository(
    feedPostDao: FeedPostDao,
    cachedPostDao: CachedPostDao,
    feedItemDao: FeedItemDao,
    partitionStateDao: FeedPartitionStateDao,
    database: NubecitaDatabase,
    remoteKeyDao: FeedRemoteKeyDao,
    mediatorFactory: FeedRemoteMediator.Factory,
    sessionStateProvider: SessionStateProvider,
    moderationPreferences: ModerationPreferencesRepository,
    transactionRunner: FeedCacheTransactionRunner,
    feedRefresher: FeedRefresher,
    feedCatchUp: FeedCatchUp,
    cachedProfileDao: CachedProfileDao,
    threadSnapshotDao: ThreadSnapshotDao,
    private val testMediator: RemoteMediator<Int, CachedFeedRow>,
    private val testRows: List<FeedItemUi>,
    private val rowsLeftAbove: Boolean,
    private val onSourceCreated: () -> Unit,
) : DefaultFeedRepository(
        feedPostDao,
        cachedPostDao,
        feedItemDao,
        partitionStateDao,
        database,
        remoteKeyDao,
        mediatorFactory,
        sessionStateProvider,
        moderationPreferences,
        transactionRunner,
        feedRefresher,
        feedCatchUp,
        cachedProfileDao,
        threadSnapshotDao,
    ) {
    override fun mediatorFor(feedKey: FeedKey): RemoteMediator<Int, CachedFeedRow> = testMediator

    override fun pagingSourceFor(
        feedKey: FeedKey,
        initialPosition: Int?,
        onRowsLeftAbove: () -> Unit,
    ): PagingSource<Int, CachedFeedRow> {
        onSourceCreated()
        if (rowsLeftAbove) onRowsLeftAbove()
        return FakePagingSource(testRows)
    }
}

/** In-memory single-page [PagingSource] over the seeded rows. */
private class FakePagingSource(
    private val rows: List<FeedItemUi>,
) : PagingSource<Int, CachedFeedRow>() {
    override fun getRefreshKey(state: PagingState<Int, CachedFeedRow>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, CachedFeedRow> = LoadResult.Page(data = rows.map(CachedFeedRow::Item), prevKey = null, nextKey = null)
}

/** What Paging's first load reads downward from its key: three pages. */
private const val FIRST_LOAD = FeedRepository.PAGE_SIZE * 3

private val repoTestJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

private fun wirePost(
    tail: String,
    text: String,
    labels: List<Pair<String, String>>,
): PostView {
    val uri = "at://did:plc:abc/app.bsky.feed.post/$tail"
    val wire =
        buildJsonObject {
            put("\$type", "app.bsky.feed.defs#postView")
            put("uri", uri)
            put("cid", "bafyreiekyd2wqraqliwm3qolheg6txryqncxhf7zkdlqbogqlj6szorvhq")
            putJsonObject("author") {
                put("did", "did:plc:other")
                put("handle", "alice.bsky.social")
                put("displayName", "Alice")
            }
            putJsonObject("record") {
                put("\$type", "app.bsky.feed.post")
                put("text", text)
                put("createdAt", "2026-04-15T19:51:12.861Z")
                putJsonArray("langs") { add("en") }
            }
            put("indexedAt", "2026-04-15T19:51:13.000Z")
            if (labels.isNotEmpty()) {
                putJsonArray("labels") {
                    labels.forEach { (src, value) ->
                        addJsonObject {
                            put("src", src)
                            put("uri", uri)
                            put("val", value)
                            put("cts", "2026-04-15T19:51:13.000Z")
                        }
                    }
                }
            }
        }
    return repoTestJson.decodeFromJsonElement(PostView.serializer(), wire)
}
