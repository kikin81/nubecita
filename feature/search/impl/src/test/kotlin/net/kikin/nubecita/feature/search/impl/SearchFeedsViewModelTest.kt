package net.kikin.nubecita.feature.search.impl

import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.analytics.FeedAction
import net.kikin.nubecita.core.analytics.FeedType
import net.kikin.nubecita.core.analytics.InteractFeed
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.SearchPerform
import net.kikin.nubecita.core.analytics.SearchScope
import net.kikin.nubecita.core.analytics.ViewFeed
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.feature.search.impl.data.FakeSearchFeedsRepository
import net.kikin.nubecita.feature.search.impl.data.FeedGeneratorUi
import net.kikin.nubecita.feature.search.impl.data.FeedPinToggle
import net.kikin.nubecita.feature.search.impl.data.feedFixture
import net.kikin.nubecita.feature.search.impl.data.signedIn
import net.kikin.nubecita.feature.search.impl.data.testSearchFirstPages
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [SearchFeedsViewModel]. Same harness shape as
 * SearchActorsViewModelTest — `Dispatchers.setMain(UnconfinedTestDispatcher())`
 * + `runTest { runCurrent() }`. No snapshotFlow involved, no debounce
 * inside this VM.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchFeedsViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val repo = FakeSearchFeedsRepository()

    // Recording analytics sink so view_feed emission can be asserted.
    private val analytics = RecordingAnalyticsClient()
    private val pinnedRepo = FakePinnedFeedsRepository()
    private val session = MutableStateFlow<SessionState>(signedIn("did:plc:me"))
    private val sessionProvider =
        object : SessionStateProvider {
            override val state = session

            override suspend fun refresh() = Unit
        }
    private val firstPages = testSearchFirstPages(CoroutineScope(SupervisorJob() + testDispatcher), feeds = repo)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun setQuery_blank_stateStaysIdle() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            runCurrent()

            assertEquals(SearchFeedsLoadStatus.Idle, vm.uiState.value.loadStatus)
            assertEquals("", vm.uiState.value.currentQuery)
            assertEquals(0, repo.callLog.size, "blank query must not hit the repo")
        }

    @Test
    fun setQuery_nonBlank_fetchesFirstPage_emitsLoaded() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            val hit = feedFixture(uri = "at://did:plc:f1/app.bsky.feed.generator/discover", displayName = "Discover")
            repo.respond(query = "art", cursor = null, items = listOf(hit), nextCursor = "c2")

            vm.setQuery("art", submission = 1)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchFeedsLoadStatus.Loaded, "expected Loaded, was $status")
            status as SearchFeedsLoadStatus.Loaded
            assertEquals(listOf(hit), status.items.toList())
            assertEquals("c2", status.nextCursor)
            assertEquals(false, status.endReached)
            assertEquals(false, status.isAppending)
            assertEquals("art", vm.uiState.value.currentQuery)
        }

    @Test
    fun setQuery_nonBlank_emitsViewFeedCustom() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "art", cursor = null, items = listOf(feedFixture()), nextCursor = null)

            vm.setQuery("art", submission = 1)
            runCurrent()

            assertEquals(
                listOf(ViewFeed(FeedType.Custom), SearchPerform(scope = SearchScope.Feeds, fromRecent = false)),
                analytics.events,
            )
        }

    @Test
    fun setQuery_emptyResponse_emitsEmpty() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "no-matches", cursor = null, items = emptyList(), nextCursor = null)

            vm.setQuery("no-matches", submission = 1)
            runCurrent()

            assertEquals(SearchFeedsLoadStatus.Empty, vm.uiState.value.loadStatus)
        }

    @Test
    fun setQuery_failure_emitsInitialError_withMappedError() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.fail(query = "art", cursor = null, throwable = java.io.IOException("disconnected"))

            vm.setQuery("art", submission = 1)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchFeedsLoadStatus.InitialError, "expected InitialError, was $status")
            assertEquals(
                SearchFeedsError.Network,
                (status as SearchFeedsLoadStatus.InitialError).error,
            )
        }

    @Test
    fun loadMore_loaded_appendsNextPage_andClearsIsAppending() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            val page1 = listOf(feedFixture(uri = "at://did:plc:a/app.bsky.feed.generator/a"))
            val page2 =
                listOf(
                    feedFixture(uri = "at://did:plc:b/app.bsky.feed.generator/b"),
                    feedFixture(uri = "at://did:plc:c/app.bsky.feed.generator/c"),
                )
            repo.respond(query = "x", cursor = null, items = page1, nextCursor = "c2")
            repo.respond(query = "x", cursor = "c2", items = page2, nextCursor = "c3")

            vm.setQuery("x", submission = 1)
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.Loaded)

            vm.handleEvent(SearchFeedsEvent.LoadMore)
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchFeedsLoadStatus.Loaded)
            status as SearchFeedsLoadStatus.Loaded
            assertEquals(
                listOf(
                    "at://did:plc:a/app.bsky.feed.generator/a",
                    "at://did:plc:b/app.bsky.feed.generator/b",
                    "at://did:plc:c/app.bsky.feed.generator/c",
                ),
                status.items.map { it.uri },
            )
            assertEquals("c3", status.nextCursor)
            assertEquals(false, status.isAppending)
        }

    @Test
    fun loadMore_endReached_isNoOp() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "x", cursor = null, items = listOf(feedFixture()), nextCursor = null)

            vm.setQuery("x", submission = 1)
            runCurrent()
            val beforeCallCount = repo.callLog.size

            vm.handleEvent(SearchFeedsEvent.LoadMore)
            runCurrent()

            assertEquals(beforeCallCount, repo.callLog.size, "endReached must short-circuit before hitting repo")
        }

    @Test
    fun loadMore_alreadyAppending_isNoOp_singleFlight() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "x", cursor = null, items = listOf(feedFixture()), nextCursor = "c2")
            // Gate the second-page fetch so isAppending stays true.
            repo.gate(query = "x", cursor = "c2")

            vm.setQuery("x", submission = 1)
            runCurrent()

            vm.handleEvent(SearchFeedsEvent.LoadMore)
            runCurrent()
            val callsAfterFirstLoadMore = repo.callLog.size
            val statusMid = vm.uiState.value.loadStatus
            assertTrue(statusMid is SearchFeedsLoadStatus.Loaded)
            assertEquals(true, (statusMid as SearchFeedsLoadStatus.Loaded).isAppending)

            vm.handleEvent(SearchFeedsEvent.LoadMore)
            runCurrent()
            assertEquals(
                callsAfterFirstLoadMore,
                repo.callLog.size,
                "concurrent LoadMore must not double-fire the repo",
            )
        }

    @Test
    fun setQuery_rapidChange_cancelsPrior_viaMapLatest() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            val staleGate = repo.gate(query = "ar", cursor = null)
            repo.respond(
                query = "art",
                cursor = null,
                items = listOf(feedFixture(uri = "at://did:plc:art/app.bsky.feed.generator/art")),
                nextCursor = null,
            )

            vm.setQuery("ar", submission = 1)
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.InitialLoading)

            vm.setQuery("art", submission = 1)
            runCurrent()

            staleGate.complete(
                Result.success(
                    net.kikin.nubecita.feature.search.impl.data.SearchFeedsPage(
                        items =
                            kotlinx.collections.immutable.persistentListOf(
                                feedFixture(uri = "at://did:plc:stale/app.bsky.feed.generator/stale"),
                            ),
                        nextCursor = null,
                    ),
                ),
            )
            runCurrent()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchFeedsLoadStatus.Loaded, "expected Loaded for art, was $status")
            assertEquals(
                "at://did:plc:art/app.bsky.feed.generator/art",
                (status as SearchFeedsLoadStatus.Loaded).items.single().uri,
                "stale 'ar' completion must not clobber 'art' results",
            )
        }

    @Test
    fun loadMore_inFlight_whenQueryChanges_doesNotClobberNewQueryItems() =
        runTest {
            // Regression test for the stale-completion guard. Mirrors the
            // analogous People VM test inherited from vrba.6's review.
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            // Page 1 "art": one item + nextCursor=c2 so loadMore is valid.
            repo.respond(
                query = "art",
                cursor = null,
                items = listOf(feedFixture(uri = "at://did:plc:art/app.bsky.feed.generator/art")),
                nextCursor = "c2",
            )
            // Page 1 "books": end-of-results.
            repo.respond(
                query = "books",
                cursor = null,
                items = listOf(feedFixture(uri = "at://did:plc:books/app.bsky.feed.generator/books")),
                nextCursor = null,
            )
            // Gate the page-2-art fetch so we control completion timing.
            val pageTwoArtGate = repo.gate(query = "art", cursor = "c2")

            vm.setQuery("art", submission = 1)
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.Loaded)

            vm.handleEvent(SearchFeedsEvent.LoadMore)
            runCurrent()
            assertTrue(
                (vm.uiState.value.loadStatus as SearchFeedsLoadStatus.Loaded).isAppending,
                "page-2-art fetch should be in flight",
            )

            // User types past the boundary. mapLatest fires runFirstPage(books).
            vm.setQuery("books", submission = 1)
            runCurrent()
            val afterTyping = vm.uiState.value.loadStatus
            assertTrue(afterTyping is SearchFeedsLoadStatus.Loaded)
            assertEquals(
                "at://did:plc:books/app.bsky.feed.generator/books",
                (afterTyping as SearchFeedsLoadStatus.Loaded).items.single().uri,
                "books results should have landed",
            )

            // Stale page-2-art completion arrives AFTER the query change.
            pageTwoArtGate.complete(
                Result.success(
                    net.kikin.nubecita.feature.search.impl.data.SearchFeedsPage(
                        items =
                            kotlinx.collections.immutable.persistentListOf(
                                feedFixture(uri = "at://did:plc:stale-art/app.bsky.feed.generator/stale"),
                            ),
                        nextCursor = "c3",
                    ),
                ),
            )
            runCurrent()

            val finalStatus = vm.uiState.value.loadStatus
            assertTrue(finalStatus is SearchFeedsLoadStatus.Loaded)
            finalStatus as SearchFeedsLoadStatus.Loaded
            assertEquals(
                listOf("at://did:plc:books/app.bsky.feed.generator/books"),
                finalStatus.items.map { it.uri },
                "stale art-page-2 items must not appear on the books list",
            )
            assertEquals(null, finalStatus.nextCursor, "cursor must remain books' null cursor")
        }

    @Test
    fun loadMore_failure_emitsShowAppendError_keepsExistingItems() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "x", cursor = null, items = listOf(feedFixture()), nextCursor = "c2")
            repo.fail(query = "x", cursor = "c2", throwable = java.io.IOException("flap"))

            vm.setQuery("x", submission = 1)
            runCurrent()

            vm.effects.test {
                vm.handleEvent(SearchFeedsEvent.LoadMore)
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchFeedsEffect.ShowAppendError)
                assertEquals(SearchFeedsError.Network, (effect as SearchFeedsEffect.ShowAppendError).error)
                cancelAndIgnoreRemainingEvents()
            }

            val status = vm.uiState.value.loadStatus
            assertTrue(status is SearchFeedsLoadStatus.Loaded)
            assertEquals(false, (status as SearchFeedsLoadStatus.Loaded).isAppending)
        }

    @Test
    fun retry_initialError_retriggersFirstPage_viaIncarnationBump() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.fail(query = "x", cursor = null, throwable = java.io.IOException("network"))

            vm.setQuery("x", submission = 1)
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.InitialError)

            repo.clearGate(query = "x", cursor = null)
            repo.respond(query = "x", cursor = null, items = listOf(feedFixture()), nextCursor = null)

            vm.handleEvent(SearchFeedsEvent.Retry)
            runCurrent()

            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.Loaded)
        }

    @Test
    fun clearQueryClicked_emitsNavigateToClearQueryEffect() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            vm.effects.test {
                vm.handleEvent(SearchFeedsEvent.ClearQueryClicked)
                runCurrent()

                assertEquals(SearchFeedsEffect.NavigateToClearQuery, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun feedTapped_emitsNavigateToFeedEffect() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            vm.effects.test {
                vm.handleEvent(
                    SearchFeedsEvent.FeedTapped(
                        uri = "at://did:plc:fake/app.bsky.feed.generator/discover",
                        displayName = "Discover",
                    ),
                )
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchFeedsEffect.NavigateToFeed)
                effect as SearchFeedsEffect.NavigateToFeed
                assertEquals("at://did:plc:fake/app.bsky.feed.generator/discover", effect.uri)
                assertEquals("Discover", effect.displayName)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun feedTapped_nullDisplayName_emitsNavigateToFeedWithNullDisplayName() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            vm.effects.test {
                vm.handleEvent(
                    SearchFeedsEvent.FeedTapped(
                        uri = "at://did:plc:fake/app.bsky.feed.generator/discover",
                        displayName = null,
                    ),
                )
                runCurrent()

                val effect = awaitItem()
                assertTrue(effect is SearchFeedsEffect.NavigateToFeed)
                assertEquals(null, (effect as SearchFeedsEffect.NavigateToFeed).displayName)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun setQuery_becomesBlankAfterLoaded_resetsToIdle() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            repo.respond(query = "art", cursor = null, items = listOf(feedFixture()), nextCursor = null)

            vm.setQuery("art", submission = 1)
            runCurrent()
            assertTrue(vm.uiState.value.loadStatus is SearchFeedsLoadStatus.Loaded)

            vm.setQuery("", submission = 1)
            runCurrent()

            assertEquals(SearchFeedsLoadStatus.Idle, vm.uiState.value.loadStatus)
            assertEquals("", vm.uiState.value.currentQuery)
        }

    @Test
    fun `resubmitting the same query refetches`() =
        runTest {
            val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
            vm.setQuery("kotlin", submission = 1)
            runCurrent()
            assertEquals(1, repo.callLog.size)

            vm.setQuery("kotlin", submission = 1)
            runCurrent()
            assertEquals(1, repo.callLog.size, "the same submission is the same search")

            vm.setQuery("kotlin", submission = 2)
            runCurrent()

            assertEquals(2, repo.callLog.size)
        }

    // -------------------------------------------------------------------------
    // Pin toggle — same mechanism as DiscoverViewModel.onPinTapped
    // -------------------------------------------------------------------------

    private fun loadedWith(vararg feeds: FeedGeneratorUi): SearchFeedsViewModel {
        val vm = SearchFeedsViewModel(repo, firstPages, pinnedRepo, FeedPinToggle(pinnedRepo), analytics, sessionProvider)
        repo.respond(query = "art", cursor = null, items = feeds.toList(), nextCursor = null)
        vm.setQuery("art", submission = 1)
        return vm
    }

    private fun SearchFeedsViewModel.items(): List<FeedGeneratorUi> = (uiState.value.loadStatus as SearchFeedsLoadStatus.Loaded).items.toList()

    @Test
    fun `a loaded feed is marked pinned from the pinned feeds repository`() =
        runTest {
            pinnedRepo.setPinnedUris(setOf("at://f/pinned"))
            val vm = loadedWith(feedFixture(uri = "at://f/pinned"), feedFixture(uri = "at://f/other"))
            runCurrent()

            assertEquals(listOf(true, false), vm.items().map { it.isPinned })
        }

    @Test
    fun `pinning elsewhere updates the rows already on screen`() =
        runTest {
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()
            assertFalse(vm.items().single().isPinned)

            pinnedRepo.setPinnedUris(setOf("at://f/a"))
            runCurrent()

            assertTrue(vm.items().single().isPinned)
        }

    @Test
    fun `pin success flips isPinned, calls pinFeed and logs Pin`() =
        runTest {
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()

            vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
            runCurrent()

            assertTrue(vm.items().single().isPinned)
            assertEquals(listOf("at://f/a"), pinnedRepo.pinCallUris)
            assertEquals(listOf(InteractFeed(FeedAction.Pin, PostSurface.Search)), analytics.events.filterIsInstance<InteractFeed>())
        }

    @Test
    fun `pin is optimistic while the request is in flight, and a second tap is dropped`() =
        runTest {
            val gate = CompletableDeferred<Result<Unit>>()
            val gatedPins =
                object : PinnedFeedsRepository by pinnedRepo {
                    var calls = 0

                    override suspend fun pinFeed(uri: String): Result<Unit> {
                        calls++
                        return gate.await()
                    }
                }
            val vm = SearchFeedsViewModel(repo, firstPages, gatedPins, FeedPinToggle(gatedPins), analytics, sessionProvider)
            repo.respond(query = "art", cursor = null, items = listOf(feedFixture(uri = "at://f/a")), nextCursor = null)
            vm.setQuery("art", submission = 1)
            runCurrent()

            vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
            vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
            runCurrent()

            assertTrue(vm.items().single().isPinned, "flipped before the server answered")
            assertEquals(1, gatedPins.calls, "the concurrent tap is dropped")
            gate.complete(Result.success(Unit))
        }

    @Test
    fun `a guest's pin asks for sign-in and writes nothing`() =
        runTest {
            session.value = SessionState.SignedOut
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()

            vm.effects.test {
                vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
                runCurrent()

                assertEquals(SearchFeedsEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other), awaitItem())
            }
            assertFalse(vm.items().single().isPinned)
            assertTrue(pinnedRepo.pinCallUris.isEmpty())
        }

    @Test
    fun `pin failure rolls back and emits PinFailed`() =
        runTest {
            pinnedRepo.pinResult = Result.failure(java.io.IOException("net"))
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()

            vm.effects.test {
                vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
                runCurrent()

                assertEquals(SearchFeedsEffect.PinFailed(wasUnpin = false), awaitItem())
            }
            assertFalse(vm.items().single().isPinned)
            assertTrue(analytics.events.filterIsInstance<InteractFeed>().isEmpty())
        }

    @Test
    fun `unpin success clears isPinned and logs Unpin`() =
        runTest {
            pinnedRepo.setPinnedUris(setOf("at://f/a"))
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()

            vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
            runCurrent()

            assertFalse(vm.items().single().isPinned)
            assertEquals(listOf("at://f/a"), pinnedRepo.unpinCallUris)
            assertEquals(listOf(InteractFeed(FeedAction.Unpin, PostSurface.Search)), analytics.events.filterIsInstance<InteractFeed>())
        }

    @Test
    fun `unpin failure restores the pin and emits PinFailed for an unpin`() =
        runTest {
            pinnedRepo.unpinResult = Result.failure(java.io.IOException("net"))
            pinnedRepo.setPinnedUris(setOf("at://f/a"))
            val vm = loadedWith(feedFixture(uri = "at://f/a"))
            runCurrent()

            vm.effects.test {
                vm.handleEvent(SearchFeedsEvent.PinTapped("at://f/a"))
                runCurrent()

                assertEquals(SearchFeedsEffect.PinFailed(wasUnpin = true), awaitItem())
            }
            assertTrue(vm.items().single().isPinned)
        }
}
