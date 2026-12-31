package net.kikin.nubecita.feature.search.impl

import app.cash.turbine.test
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.analytics.SearchPerform
import net.kikin.nubecita.core.analytics.SearchScope
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.feature.search.impl.data.FakeSearchPostsRepository
import net.kikin.nubecita.feature.search.impl.data.PostSearchFilters
import net.kikin.nubecita.feature.search.impl.data.SearchPostsPage
import net.kikin.nubecita.feature.search.impl.data.SearchPostsSort
import net.kikin.nubecita.feature.search.impl.data.SearchSubmissions
import net.kikin.nubecita.feature.search.impl.data.SearchTab
import net.kikin.nubecita.feature.search.impl.data.SubmittedSearchStore
import net.kikin.nubecita.feature.search.impl.data.searchPostFixture
import net.kikin.nubecita.feature.search.impl.data.signedIn
import net.kikin.nubecita.feature.search.impl.data.testSearchFirstPages
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * Unit tests for [SearchPostsViewModel].
 *
 * The VM owns a `MutableStateFlow<FetchKey>` whose `mapLatest` pipeline
 * runs on the test scheduler via `Dispatchers.setMain(UnconfinedTestDispatcher())`.
 * Unlike `SearchViewModelTest` / `ComposerViewModelTypeaheadTest`, no
 * Compose `TextFieldState` / `snapshotFlow` is involved, so we don't
 * need `Snapshot.sendApplyNotifications()` — `runCurrent()` after each
 * `setQuery` / `handleEvent` call is sufficient to drive the pipeline.
 *
 * Repository fake is the hand-written [FakeSearchPostsRepository]; mockk
 * is not in this module's testImplementation.
 *
 * [FakePostInteractionsCache] and [FakePostInteractionHandler] are shared
 * between all tests at class level. Each test that needs fresh state
 * creates its own VM instance (which re-creates the handler binding).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchPostsViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val repo = FakeSearchPostsRepository()
    private val analytics = RecordingAnalyticsClient()
    private val session = MutableStateFlow<SessionState>(signedIn("did:plc:me"))
    private val sessions =
        object : SessionStateProvider {
            override val state = session

            override suspend fun refresh() = Unit
        }
    private val firstPages = testSearchFirstPages(CoroutineScope(SupervisorJob() + testDispatcher), posts = repo, session = session)
    private val cache = FakePostInteractionsCache()
    private val handler = FakePostInteractionHandler(cache)
    private val store = SubmittedSearchStore(SearchSubmissions())

    /** Stands in for the Search screen: submits [query], or ends the search when blank. */
    private fun search(
        query: String,
        fromRecent: Boolean = false,
    ) {
        if (query.isBlank()) store.clear() else store.submit(query, fromRecent)
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildVm() = SearchPostsViewModel(repo, firstPages, store, sessions, analytics, cache, handler, mockk(relaxed = true))

    @Test
    fun aGuestsSearch_isSignInRequired_andAsksForNothing() =
        runTest {
            session.value = SessionState.SignedOut
            val vm = buildVm()

            search("kotlin")
            runCurrent()
            // A filter change is a new key: still nothing asked for.
            vm.handleEvent(SearchPostsEvent.SortClicked(SearchPostsSort.LATEST))
            runCurrent()

            assertEquals(SearchPostsLoadStatus.SignInRequired, vm.uiState.value.loadStatus)
            assertEquals("kotlin", vm.uiState.value.currentQuery)
            assertEquals(null, vm.uiState.value.hitsTotal)
            assertEquals(0, repo.callLog.size, "post search needs a session: a guest's must not hit the repo")
            assertTrue(analytics.events.isEmpty(), "no search ran, so no search_perform")
        }

    @Test
    fun aGuestWithNoQuery_staysIdle() =
        runTest {
            session.value = SessionState.SignedOut
            val vm = buildVm()
            runCurrent()

            assertEquals(SearchPostsLoadStatus.Idle, vm.uiState.value.loadStatus)
        }

    @Test
    fun signingIn_runsTheGuestsSearch() =
        runTest {
            session.value = SessionState.SignedOut
            val vm = buildVm()
            val hit = searchPostFixture(uri = "at://did:plc:fake/p1", text = "kotlin")
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP, items = listOf(hit), nextCursor = null)
            search("kotlin")
            runCurrent()

            session.value = signedIn("did:plc:me")
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded, "expected Loaded, was $status")
            assertEquals(1, repo.callLog.size)
        }

    @Test
    fun setQuery_blank_stateStaysIdle() =
        runTest {
            val vm = buildVm()
            runCurrent()

            assertEquals(SearchPostsLoadStatus.Idle, vm.uiState.value.loadStatus)
            assertEquals("", vm.uiState.value.currentQuery)
            assertEquals(0, repo.callLog.size, "blank query must not hit the repo")
        }

    @Test
    fun search_logsSearchPerform_scopeTracksSort() =
        runTest {
            val vm = buildVm()
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP, items = emptyList(), nextCursor = null)
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.LATEST, items = emptyList(), nextCursor = null)

            // Fresh (typed) search on the default Top sort.
            search("kotlin", fromRecent = false)
            runCurrent()
            // Toggling the sort re-runs the search → a second search_perform in Latest scope.
            vm.handleEvent(SearchPostsEvent.SortClicked(SearchPostsSort.LATEST))
            runCurrent()

            assertEquals(
                listOf(
                    SearchPerform(scope = SearchScope.Top, fromRecent = false),
                    SearchPerform(scope = SearchScope.Latest, fromRecent = false),
                ),
                analytics.events,
            )
        }

    @Test
    fun setQuery_nonBlank_fetchesFirstPage_emitsLoaded() =
        runTest {
            val vm = buildVm()
            val hit = searchPostFixture(uri = "at://did:plc:fake/p1", text = "kotlin")
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(hit),
                nextCursor = "c2",
            )

            search("kotlin")
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded, "expected Loaded, was $status")
            status as SearchPostsLoadStatus.Loaded
            assertEquals(listOf(hit), status.items.toList())
            assertEquals("c2", status.nextCursor)
            assertEquals(false, status.endReached)
            assertEquals(false, status.isAppending)
            assertEquals("kotlin", vm.uiState.value.currentQuery)
        }

    @Test
    fun setQuery_success_seedsCache() =
        runTest {
            val vm = buildVm()
            val hit = searchPostFixture(uri = "at://did:plc:fake/p1", text = "kotlin")
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(hit),
                nextCursor = null,
            )

            search("kotlin")
            runCurrent()

            assertEquals(1, cache.seedCalls.get(), "cache.seed() must be called on first-page success")
            assertEquals(listOf(hit.post), cache.lastSeedPosts.first())
        }

    @Test
    fun loadMore_success_seedsCache() =
        runTest {
            val vm = buildVm()
            val page1 = listOf(searchPostFixture("at://p1", "p1"))
            val page2 = listOf(searchPostFixture("at://p2", "p2"))
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP, items = page1, nextCursor = "c2")
            repo.respond(query = "kotlin", cursor = "c2", sort = SearchPostsSort.TOP, items = page2, nextCursor = null)

            search("kotlin")
            runCurrent()
            val seedsAfterPage1 = cache.seedCalls.get()

            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()

            assertTrue(cache.seedCalls.get() > seedsAfterPage1, "cache.seed() must also be called on append-page success")
            // Last seed call contains page-2 items only (each call seeds the page's items).
            assertEquals(listOf(page2.map { it.post }, page1.map { it.post }), cache.lastSeedPosts.takeLast(2).reversed())
        }

    @Test
    fun cacheState_mergesIntoStatusItems() =
        runTest {
            val vm = buildVm()
            val hit = searchPostFixture(uri = "at://p1", text = "text")
            repo.respond(
                query = "q",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(hit),
                nextCursor = null,
            )

            search("q")
            runCurrent()

            // Emit a synthetic like into the cache (simulates a like from another surface).
            val newState =
                persistentMapOf(
                    hit.post.id to
                        PostInteractionState(
                            likeCount = 7,
                            viewerLikeUri = "at://like/1",
                        ),
                )
            cache.emit(newState)
            runCurrent()

            val status = vm.uiState.value.loadStatus as? SearchPostsLoadStatus.Loaded
            checkNotNull(status) { "expected Loaded after cache merge" }
            assertEquals(
                7,
                status.items
                    .first()
                    .post.stats.likeCount,
            )
            assertEquals(
                true,
                status.items
                    .first()
                    .post.viewer.isLikedByViewer,
            )
        }

    @Test
    fun firstPage_appliesExistingCacheState() =
        runTest {
            val vm = buildVm()
            // A like already exists in the cache (e.g. the post was liked on the feed)
            // BEFORE this search runs. The loaded item must reflect it immediately.
            cache.emit(
                persistentMapOf(
                    "at://p1" to PostInteractionState(likeCount = 9, viewerLikeUri = "at://like/1"),
                ),
            )
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://p1", "p1")),
                nextCursor = null,
            )

            search("kotlin")
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded)
            status as SearchPostsLoadStatus.Loaded
            assertEquals(
                9,
                status.items
                    .first()
                    .post.stats.likeCount,
            )
            assertEquals(
                true,
                status.items
                    .first()
                    .post.viewer.isLikedByViewer,
            )
        }

    @Test
    fun cacheState_mergesIntoCurrentLoadStatus_afterLoadMoreAppend() =
        runTest {
            // Regression for the atomicity race: the pre-fix code read
            // uiState.value.loadStatus OUTSIDE setState, computed the merged
            // status, then applied it — a concurrent loadMore append that
            // landed between the read and the apply would be silently
            // overwritten. Verify that a cache emission after a loadMore
            // preserves the appended items.
            val vm = buildVm()
            val page1 = listOf(searchPostFixture("at://p1", "p1"))
            val page2 = listOf(searchPostFixture("at://p2", "p2"))
            repo.respond(
                query = "q",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = page1,
                nextCursor = "c2",
            )
            repo.respond(
                query = "q",
                cursor = "c2",
                sort = SearchPostsSort.TOP,
                items = page2,
                nextCursor = null,
            )

            search("q")
            runCurrent()
            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()

            // Both pages are present after the append.
            val afterAppend = vm.uiState.value.loadStatus as? SearchPostsLoadStatus.Loaded
            checkNotNull(afterAppend) { "expected Loaded after loadMore" }
            assertEquals(listOf("at://p1", "at://p2"), afterAppend.items.map { it.post.id })

            // Now emit a like on p1 from the cache (simulates a cross-surface like).
            val interactionSnapshot =
                persistentMapOf(
                    page1.first().post.id to
                        PostInteractionState(
                            likeCount = 3,
                            viewerLikeUri = "at://like/x",
                        ),
                )
            cache.emit(interactionSnapshot)
            runCurrent()

            // The merge must apply to the CURRENT (appended) loadStatus — p2 must still be present.
            val afterMerge = vm.uiState.value.loadStatus as? SearchPostsLoadStatus.Loaded
            checkNotNull(afterMerge) { "expected Loaded after cache merge" }
            assertEquals(
                listOf("at://p1", "at://p2"),
                afterMerge.items.map { it.post.id },
                "loadMore-appended p2 must survive a cache-merge emission",
            )
            assertEquals(
                3,
                afterMerge.items
                    .first()
                    .post.stats.likeCount,
            )
            assertEquals(
                true,
                afterMerge.items
                    .first()
                    .post.viewer.isLikedByViewer,
            )
        }

    @Test
    fun onLike_delegatesToHandler() =
        runTest {
            val vm = buildVm()
            val hit = searchPostFixture("at://p1", "test")
            repo.respond(query = "q", cursor = null, sort = SearchPostsSort.TOP, items = listOf(hit), nextCursor = null)
            search("q")
            runCurrent()

            vm.onLike(hit.post)
            runCurrent()

            assertEquals(1, cache.toggleLikeCalls.get(), "onLike must reach the shared handler → cache.toggleLike")
        }

    @Test
    fun onAuthorTapped_emitsNavigateToProfile() =
        runTest {
            val vm = buildVm()
            vm.effects.test {
                vm.handleEvent(SearchPostsEvent.OnAuthorTapped("alice.bsky.social"))
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchPostsEffect.NavigateToProfile)
                assertEquals("alice.bsky.social", (effect as SearchPostsEffect.NavigateToProfile).handle)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun tagTapped_emitsNavigateToHashtag() =
        runTest {
            val vm = buildVm()
            vm.effects.test {
                vm.handleEvent(SearchPostsEvent.TagTapped("Kotlin", "alice.bsky.social"))
                runCurrent()

                assertEquals(SearchPostsEffect.NavigateToHashtag("Kotlin", "alice.bsky.social"), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun setQuery_emptyResponse_emitsEmpty() =
        runTest {
            val vm = buildVm()
            repo.respond(
                query = "no-matches",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = emptyList(),
                nextCursor = null,
            )

            search("no-matches")
            runCurrent()

            assertEquals(SearchPostsLoadStatus.Empty, vm.uiState.value.loadStatus)
        }

    @Test
    fun setQuery_failure_emitsInitialError_withMappedError() =
        runTest {
            val vm = buildVm()
            repo.fail(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                throwable = IOException("disconnected"),
            )

            search("kotlin")
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.InitialError, "expected InitialError, was $status")
            assertEquals(
                SearchPostsError.Network,
                (status as SearchPostsLoadStatus.InitialError).error,
            )
        }

    @Test
    fun setQuery_rapidChange_cancelsPrior_viaMapLatest() =
        runTest {
            val vm = buildVm()
            // Gate the "ali" fetch so it never completes — mapLatest must
            // cancel it when "alic" arrives.
            val aliGate =
                repo.gate(query = "ali", cursor = null, sort = SearchPostsSort.TOP)
            repo.respond(
                query = "alic",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://p1", "alic")),
                nextCursor = null,
            )

            search("ali")
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.InitialLoading)

            search("alic")
            runCurrent()

            // Late completion of the cancelled deferred must NOT clobber
            // the Loaded("alic", ...) that mapLatest wrote.
            aliGate.complete(
                Result.success(
                    SearchPostsPage(
                        items =
                            persistentListOf(
                                searchPostFixture("at://stale", "ali"),
                            ),
                        nextCursor = null,
                    ),
                ),
            )
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded, "expected Loaded for alic, was $status")
            assertEquals(
                "at://p1",
                (status as SearchPostsLoadStatus.Loaded)
                    .items
                    .single()
                    .post.id,
            )
        }

    @Test
    fun loadMore_loaded_appendsNextPage_andClearsIsAppending() =
        runTest {
            val vm = buildVm()
            val page1 = listOf(searchPostFixture("at://p1", "p1"))
            val page2 = listOf(searchPostFixture("at://p2", "p2"), searchPostFixture("at://p3", "p3"))
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = page1,
                nextCursor = "c2",
            )
            repo.respond(
                query = "kotlin",
                cursor = "c2",
                sort = SearchPostsSort.TOP,
                items = page2,
                nextCursor = "c3",
            )

            search("kotlin")
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.Loaded)

            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded)
            status as SearchPostsLoadStatus.Loaded
            assertEquals(listOf("at://p1", "at://p2", "at://p3"), status.items.map { it.post.id })
            assertEquals("c3", status.nextCursor)
            assertEquals(false, status.endReached)
            assertEquals(false, status.isAppending)
        }

    @Test
    fun loadMore_overlappingPage_dedupesByPostId() =
        runTest {
            // AT Proto searchPosts cursor pages can overlap / re-include a post
            // (the backend does not guarantee uniqueness). The Posts-tab LazyColumn
            // keys on post.id, so an appended duplicate AT-URI crashes Compose with
            // "Key ... was already used" (Crashlytics 159e25351be7042db517f3af684684db).
            val vm = buildVm()
            val page1 = listOf(searchPostFixture("at://p1", "p1"), searchPostFixture("at://p2", "p2"))
            // page 2 re-includes at://p2 (overlap) plus a genuinely new at://p3.
            val page2 = listOf(searchPostFixture("at://p2", "p2"), searchPostFixture("at://p3", "p3"))
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP, items = page1, nextCursor = "c2")
            repo.respond(query = "kotlin", cursor = "c2", sort = SearchPostsSort.TOP, items = page2, nextCursor = null)

            search("kotlin")
            runCurrent()
            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded)
            status as SearchPostsLoadStatus.Loaded
            // The duplicate at://p2 appears once (existing item wins, order stable).
            assertEquals(listOf("at://p1", "at://p2", "at://p3"), status.items.map { it.post.id })
            // No duplicate keys can reach the LazyColumn.
            assertEquals(
                status.items.size,
                status.items
                    .map { it.post.id }
                    .distinct()
                    .size,
            )
        }

    @Test
    fun firstPage_duplicateItems_dedupesByPostId() =
        runTest {
            // Defensive: a single searchPosts response can itself contain a dup.
            val vm = buildVm()
            val page =
                listOf(
                    searchPostFixture("at://p1", "p1"),
                    searchPostFixture("at://p1", "p1"),
                    searchPostFixture("at://p2", "p2"),
                )
            repo.respond(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP, items = page, nextCursor = null)

            search("kotlin")
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded)
            status as SearchPostsLoadStatus.Loaded
            assertEquals(listOf("at://p1", "at://p2"), status.items.map { it.post.id })
        }

    @Test
    fun loadMore_endReached_isNoOp() =
        runTest {
            val vm = buildVm()
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://p1", "p1")),
                nextCursor = null, // endReached
            )

            search("kotlin")
            runCurrent()
            val beforeCallCount = repo.callLog.size

            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()

            assertEquals(beforeCallCount, repo.callLog.size, "endReached must short-circuit before hitting repo")
        }

    @Test
    fun loadMore_alreadyAppending_isNoOp_singleFlight() =
        runTest {
            val vm = buildVm()
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://p1", "p1")),
                nextCursor = "c2",
            )
            // Gate the second-page fetch so isAppending stays true.
            repo.gate(query = "kotlin", cursor = "c2", sort = SearchPostsSort.TOP)

            search("kotlin")
            runCurrent()

            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()
            val callsAfterFirstLoadMore = repo.callLog.size
            val statusMid = vm.uiState.value.loadStatus
            assertTrue(statusMid is SearchPostsLoadStatus.Loaded)
            assertEquals(true, (statusMid as SearchPostsLoadStatus.Loaded).isAppending)

            // Second LoadMore while the first is in flight — should be dropped.
            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()
            assertEquals(
                callsAfterFirstLoadMore,
                repo.callLog.size,
                "concurrent LoadMore must not double-fire the repo",
            )
        }

    @Test
    fun loadMore_failure_emitsShowAppendError_keepsExistingItems() =
        runTest {
            val vm = buildVm()
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://p1", "p1")),
                nextCursor = "c2",
            )
            repo.fail(
                query = "kotlin",
                cursor = "c2",
                sort = SearchPostsSort.TOP,
                throwable = IOException("flap"),
            )

            search("kotlin")
            runCurrent()

            vm.effects.test {
                vm.handleEvent(SearchPostsEvent.LoadMore)
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchPostsEffect.ShowAppendError)
                assertEquals(SearchPostsError.Network, (effect as SearchPostsEffect.ShowAppendError).error)
                cancelAndIgnoreRemainingEvents()
            }

            // Existing items still visible, isAppending cleared.
            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded)
            status as SearchPostsLoadStatus.Loaded
            assertEquals(listOf("at://p1"), status.items.map { it.post.id })
            assertEquals("c2", status.nextCursor)
            assertEquals(false, status.isAppending)
        }

    @Test
    fun loadMore_inFlight_whenSortChanges_doesNotClobberNewSortItems() =
        runTest {
            val vm = buildVm()
            // Page 1 TOP: one item + nextCursor=c2 so loadMore is valid.
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://top1", "top1")),
                nextCursor = "c2",
            )
            // Page 1 LATEST: a single fresh item, end-of-results.
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.LATEST,
                items = listOf(searchPostFixture("at://latest1", "latest1")),
                nextCursor = null,
            )
            // Gate the page-2-TOP fetch so we control completion timing.
            val pageTwoTopGate =
                repo.gate(query = "kotlin", cursor = "c2", sort = SearchPostsSort.TOP)

            // 1. Initial query → Loaded(TOP).
            search("kotlin")
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.Loaded)

            // 2. LoadMore on TOP → isAppending=true, page-2-TOP fetch suspended.
            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()
            assertTrue(
                (vm.uiState.value.loadStatus as SearchPostsLoadStatus.Loaded).isAppending,
                "page-2-TOP fetch should be in flight",
            )

            // 3. User switches sort. mapLatest fires runFirstPage(LATEST).
            vm.handleEvent(SearchPostsEvent.SortClicked(SearchPostsSort.LATEST))
            runCurrent()
            val afterSort = vm.uiState.value.loadStatus
            assertTrue(afterSort is SearchPostsLoadStatus.Loaded)
            assertEquals(
                "at://latest1",
                (afterSort as SearchPostsLoadStatus.Loaded)
                    .items
                    .single()
                    .post.id,
                "LATEST results should have landed",
            )

            // 4. The stale page-2-TOP completion arrives AFTER the sort change.
            //    Without the stale guard, this would splice TOP-page-2 items
            //    onto the LATEST list.
            pageTwoTopGate.complete(
                Result.success(
                    SearchPostsPage(
                        items =
                            persistentListOf(
                                searchPostFixture("at://stale-top-page-2", "stale"),
                            ),
                        nextCursor = "c3",
                    ),
                ),
            )
            runCurrent()

            val finalStatus = vm.uiState.value.loadStatus
            assertTrue(finalStatus is SearchPostsLoadStatus.Loaded)
            finalStatus as SearchPostsLoadStatus.Loaded
            assertEquals(
                listOf("at://latest1"),
                finalStatus.items.map { it.post.id },
                "stale TOP-page-2 items must not appear on the LATEST list",
            )
            assertEquals(null, finalStatus.nextCursor, "cursor must remain the LATEST page's null cursor")
        }

    @Test
    fun sortClicked_resetsPaginationAndFetches_freshFirstPage() =
        runTest {
            val vm = buildVm()
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://top1", "top1")),
                nextCursor = "c2",
            )
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.LATEST,
                items = listOf(searchPostFixture("at://latest1", "latest1")),
                nextCursor = null,
            )

            search("kotlin")
            runCurrent()
            val firstStatus = vm.uiState.value.loadStatus as SearchPostsLoadStatus.Loaded
            assertEquals(
                "at://top1",
                firstStatus.items
                    .single()
                    .post.id,
            )

            vm.handleEvent(SearchPostsEvent.SortClicked(SearchPostsSort.LATEST))
            runCurrent()

            val secondStatus = vm.uiState.value.loadStatus
            assertTrue(secondStatus is SearchPostsLoadStatus.Loaded)
            assertEquals(
                "at://latest1",
                (secondStatus as SearchPostsLoadStatus.Loaded)
                    .items
                    .single()
                    .post.id,
            )
            assertEquals(SearchPostsSort.LATEST, vm.uiState.value.sort)
        }

    @Test
    fun retry_initialError_retriggersFirstPage_viaIncarnationBump() =
        runTest {
            val vm = buildVm()
            // First call fails.
            repo.fail(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                throwable = IOException("network"),
            )

            search("kotlin")
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.InitialError)

            // The previous gate has been completed with a failure. Clear
            // it and register a fresh success so the bumped-incarnation
            // refetch returns Loaded.
            repo.clearGate(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP)
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture("at://retry-success", "yay")),
                nextCursor = null,
            )

            vm.handleEvent(SearchPostsEvent.Retry)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchPostsLoadStatus.Loaded, "expected Loaded after retry, was $status")
        }

    @Test
    fun postTapped_emitsNavigateToPostEffect() =
        runTest {
            val vm = buildVm()
            vm.effects.test {
                vm.handleEvent(SearchPostsEvent.PostTapped("at://did:plc:fake/p1"))
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchPostsEffect.NavigateToPost)
                assertEquals("at://did:plc:fake/p1", (effect as SearchPostsEffect.NavigateToPost).uri)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun clearQueryClicked_emitsNavigateToClearQueryEffect() =
        runTest {
            val vm = buildVm()
            vm.effects.test {
                vm.handleEvent(SearchPostsEvent.ClearQueryClicked)
                runCurrent()

                assertEquals(SearchPostsEffect.NavigateToClearQuery, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun setQuery_becomesBlankAfterLoaded_resetsToIdle() =
        runTest {
            // Regression for Copilot finding on PR #199 (backported from
            // vrba.7): the prior `.filter { isNotBlank() }` shape silently
            // kept the stale Loaded state visible after the user cleared
            // the field.
            val vm = buildVm()
            repo.respond(
                query = "kotlin",
                cursor = null,
                sort = SearchPostsSort.TOP,
                items = listOf(searchPostFixture(uri = "at://did:plc:fake/p1", text = "kotlin")),
                nextCursor = null,
            )

            search("kotlin")
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.Loaded)

            search("")
            runCurrent()

            assertEquals(SearchPostsLoadStatus.Idle, vm.uiState.value.loadStatus)
            assertEquals("", vm.uiState.value.currentQuery)
        }

    @Test
    fun setQuery_becomesBlankWhileFetchInFlight_cancelsAndResetsToIdle() =
        runTest {
            // Regression: with `.filter { isNotBlank() }` upstream of
            // mapLatest, a blank emission would NOT cancel an in-flight
            // runFirstPage — so the prior fetch could resolve late and
            // overwrite the Idle reset with a stale Loaded.
            val vm = buildVm()
            val kotlinGate = repo.gate(query = "kotlin", cursor = null, sort = SearchPostsSort.TOP)

            search("kotlin")
            runCurrent()
            assertEquals(SearchPostsLoadStatus.InitialLoading, vm.uiState.value.loadStatus)

            // User clears the field while the fetch is still in flight.
            search("")
            runCurrent()
            assertEquals(SearchPostsLoadStatus.Idle, vm.uiState.value.loadStatus)

            // The cancelled kotlin fetch completes late. mapLatest should
            // have cancelled it before the onSuccess could fire.
            kotlinGate.complete(
                Result.success(
                    net.kikin.nubecita.feature.search.impl.data.SearchPostsPage(
                        items =
                            kotlinx.collections.immutable.persistentListOf(
                                searchPostFixture(uri = "at://stale", text = "stale"),
                            ),
                        nextCursor = null,
                    ),
                ),
            )
            runCurrent()

            assertEquals(
                SearchPostsLoadStatus.Idle,
                vm.uiState.value.loadStatus,
                "stale kotlin completion must not clobber Idle after the field was cleared",
            )
        }

    @Test
    fun `a filter change refetches`() =
        runTest {
            val vm = buildVm()
            search("kotlin")
            runCurrent()
            assertEquals(1, repo.callLog.size)

            store.updateFilters { it.copy(followingOnly = true) }
            runCurrent()

            assertEquals(2, repo.callLog.size)
            assertEquals(PostSearchFilters(followingOnly = true), repo.callLog.last().filters)
            assertEquals("kotlin", vm.uiState.value.currentQuery)
        }

    @Test
    fun `an unchanged search does not refetch`() =
        runTest {
            buildVm()
            search("kotlin")
            runCurrent()
            assertEquals(1, repo.callLog.size)

            // Same filters, same tab: nothing the Posts tab fetches by has changed.
            store.updateFilters { it }
            store.selectTab(SearchTab.PEOPLE)
            store.setFilterSheetOpen(true)
            runCurrent()

            assertEquals(1, repo.callLog.size)
        }

    @Test
    fun `resubmitting the same query refetches`() =
        runTest {
            buildVm()
            search("kotlin")
            runCurrent()
            assertEquals(1, repo.callLog.size)

            search("kotlin")
            runCurrent()

            assertEquals(2, repo.callLog.size)
        }

    @Test
    fun `SortClicked updates the store's filters`() =
        runTest {
            val vm = buildVm()
            search("kotlin")
            runCurrent()

            vm.handleEvent(SearchPostsEvent.SortClicked(SearchPostsSort.LATEST))
            runCurrent()

            assertEquals(
                SearchPostsSort.LATEST,
                store.submitted.value
                    ?.filters
                    ?.sort,
            )
            assertEquals(SearchPostsSort.LATEST, vm.uiState.value.sort)
        }

    @Test
    fun `a load more issued before the ViewModel processed a new search does not use the old cursor`() =
        runTest {
            // A queued dispatcher: the pipeline only reacts to the store when the scheduler runs.
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val vm = buildVm()
            repo.respond("a", null, SearchPostsSort.TOP, listOf(searchPostFixture("at://a1", "a1")), nextCursor = "old")
            repo.respond("b", null, SearchPostsSort.TOP, listOf(searchPostFixture("at://b1", "b1")), nextCursor = null)
            search("a")
            advanceUntilIdle()
            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.Loaded)

            search("b")
            vm.handleEvent(SearchPostsEvent.LoadMore)
            advanceUntilIdle()

            assertTrue(
                repo.callLog.none { it.query == "b" && it.cursor == "old" },
                "the old cursor must never be paired with the new query: ${repo.callLog}",
            )
            val status = vm.uiState.value.loadStatus as SearchPostsLoadStatus.Loaded
            assertEquals(listOf("at://b1"), status.items.map { it.post.id })
        }

    @Test
    fun `a stale append for the previous search is dropped`() =
        runTest {
            val vm = buildVm()
            repo.respond("a", null, SearchPostsSort.TOP, listOf(searchPostFixture("at://a1", "a1")), nextCursor = "c2")
            repo.respond("b", null, SearchPostsSort.TOP, listOf(searchPostFixture("at://b1", "b1")), nextCursor = null)
            val appendGate = repo.gate("a", "c2", SearchPostsSort.TOP)
            search("a")
            runCurrent()
            vm.handleEvent(SearchPostsEvent.LoadMore)
            runCurrent()
            assertTrue((vm.uiState.value.loadStatus as SearchPostsLoadStatus.Loaded).isAppending)

            search("b")
            runCurrent()
            appendGate.complete(
                Result.success(SearchPostsPage(persistentListOf(searchPostFixture("at://a2", "a2")), nextCursor = null)),
            )
            runCurrent()

            val status = vm.uiState.value.loadStatus as SearchPostsLoadStatus.Loaded
            assertEquals(listOf("at://b1"), status.items.map { it.post.id })
        }

    @Test
    fun `FiltersChanged writes the store and the state mirrors it`() =
        runTest {
            val vm = buildVm()
            search("kotlin")
            runCurrent()
            val filters = PostSearchFilters(followingOnly = true, language = "es")

            vm.handleEvent(SearchPostsEvent.FiltersChanged(filters))
            runCurrent()

            assertEquals(filters, store.submitted.value?.filters)
            assertEquals(filters, vm.uiState.value.filters)
        }

    @Test
    fun `OpenFilterSheetClicked opens the sheet through the store`() =
        runTest {
            val vm = buildVm()
            search("kotlin")
            runCurrent()

            vm.handleEvent(SearchPostsEvent.OpenFilterSheetClicked)
            runCurrent()

            assertEquals(true, store.submitted.value?.isFilterSheetOpen)
        }

    private fun respondWithCount(
        query: String,
        sort: SearchPostsSort,
        hitsTotal: Long?,
        empty: Boolean = false,
    ) = repo.respond(
        query = query,
        cursor = null,
        sort = sort,
        items = if (empty) emptyList() else listOf(searchPostFixture(uri = "at://did:plc:fake/$query-$sort", text = query)),
        hitsTotal = hitsTotal,
    )

    @Test
    fun `the first page's hitsTotal lands on the state`() =
        runTest {
            val vm = buildVm()
            respondWithCount("kotlin", SearchPostsSort.TOP, 1_240L)

            search("kotlin")
            runCurrent()

            assertEquals(1_240L, vm.uiState.value.hitsTotal)
        }

    @Test
    fun `a filter change keeps the previous count until the new page lands`() =
        runTest {
            val vm = buildVm()
            respondWithCount("kotlin", SearchPostsSort.TOP, 1_240L)
            search("kotlin")
            runCurrent()

            // Gate the LATEST request so the reload stays in flight.
            repo.gate("kotlin", null, SearchPostsSort.LATEST)
            store.updateFilters { it.copy(sort = SearchPostsSort.LATEST) }
            runCurrent()

            assertEquals(SearchPostsLoadStatus.InitialLoading, vm.uiState.value.loadStatus)
            assertEquals(1_240L, vm.uiState.value.hitsTotal)

            respondWithCount("kotlin", SearchPostsSort.LATEST, 300L)
            runCurrent()

            assertEquals(300L, vm.uiState.value.hitsTotal)
        }

    @Test
    fun `a new query drops the previous count at once`() =
        runTest {
            val vm = buildVm()
            respondWithCount("kotlin", SearchPostsSort.TOP, 1_240L)
            search("kotlin")
            runCurrent()

            repo.gate("compose", null, SearchPostsSort.TOP)
            search("compose")
            runCurrent()

            assertEquals(SearchPostsLoadStatus.InitialLoading, vm.uiState.value.loadStatus)
            assertEquals(null, vm.uiState.value.hitsTotal)
        }

    @Test
    fun `an empty result clears the count`() =
        runTest {
            val vm = buildVm()
            respondWithCount("kotlin", SearchPostsSort.TOP, 1_240L)
            search("kotlin")
            runCurrent()

            respondWithCount("kotlin", SearchPostsSort.LATEST, 0L, empty = true)
            store.updateFilters { it.copy(sort = SearchPostsSort.LATEST) }
            runCurrent()

            assertEquals(SearchPostsLoadStatus.Empty, vm.uiState.value.loadStatus)
            assertEquals(null, vm.uiState.value.hitsTotal)
        }

    @Test
    fun `a failed reload clears the count`() =
        runTest {
            val vm = buildVm()
            respondWithCount("kotlin", SearchPostsSort.TOP, 1_240L)
            search("kotlin")
            runCurrent()

            repo.fail(query = "kotlin", cursor = null, sort = SearchPostsSort.LATEST, throwable = IOException("down"))
            store.updateFilters { it.copy(sort = SearchPostsSort.LATEST) }
            runCurrent()

            assertTrue(vm.uiState.value.loadStatus is SearchPostsLoadStatus.InitialError)
            assertEquals(null, vm.uiState.value.hitsTotal)
        }
}
