package net.kikin.nubecita.feature.feed.impl

import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.testing.asSnapshot
import app.cash.turbine.test
import io.github.kikin81.atproto.app.bsky.feed.FeedService
import io.github.kikin81.atproto.app.bsky.feed.GetFeedRequest
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.XrpcClient
import io.github.kikin81.atproto.runtime.XrpcError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.analytics.FeedType
import net.kikin.nubecita.core.analytics.ViewFeed
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.feedcache.CachedFeedRow
import net.kikin.nubecita.core.feedcache.CatchUpOutcome
import net.kikin.nubecita.core.feedcache.FeedAnchor
import net.kikin.nubecita.core.feedcache.FeedKey
import net.kikin.nubecita.core.feedcache.FeedRepository
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.preferences.AutoplayPolicy
import net.kikin.nubecita.core.preferences.AutoplayPreference
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.search.api.Hashtag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException
import kotlin.time.Instant
import net.kikin.nubecita.core.feedcache.FeedType as CacheFeedType

/**
 * The feed VM no longer fetches or accumulates a list — `:core:feed-cache`
 * does, and its own tests cover paging, de-duplication and the chain merge.
 *
 * What is left here, and what these tests are about: which cache partition a
 * binding reads, the three optimistic transforms over the paged data, the
 * outgoing-post rows, the analytics moment, and the error mapping the screen
 * renders. The paged output is asserted with `asSnapshot`, which collects a
 * `PagingData` the way the UI would.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class FeedViewModelTest {
    // Unconfined, not the extension's Standard default: `cachedIn` runs on
    // `viewModelScope` (Main), and `asSnapshot` has to see the cached
    // generation while it collects. Under a Standard dispatcher nothing drives
    // that scope while `asSnapshot` is suspended, and the collection never
    // settles — a hang, not a failure. `advanceUntilIdle` still works, since
    // both share the test scheduler.
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension(UnconfinedTestDispatcher())

    // SharedVideoPlayer is process-scoped; a relaxed mock satisfies the
    // constructor without affecting anything asserted here.
    private val sharedVideoPlayer: SharedVideoPlayer = mockk(relaxed = true)
    private val analytics = RecordingAnalyticsClient()
    private val noOpMuteRepo = FakeMuteRepository()
    private val outgoingStore = FakeOutgoingPostStore()
    private val session = FakeSessionStateProvider()

    private val created = mutableListOf<FeedViewModel>()

    /**
     * Runs a test and cancels every ViewModel scope it created before
     * `runTest` inspects the scheduler.
     *
     * `cachedIn(viewModelScope)` keeps a sharing coroutine alive for the
     * scope's lifetime. A real `ViewModel` loses that scope in `onCleared`;
     * a test has no such moment, so without this `runTest` waits out its
     * timeout and fails with `UncompletedCoroutinesError` — a timeout, not an
     * assertion, which is a slow and confusing way to learn nothing.
     */
    private fun feedTest(body: suspend TestScope.() -> Unit) =
        runTest(mainDispatcher.dispatcher) {
            try {
                body()
            } finally {
                created.forEach { it.viewModelScope.cancel() }
                created.clear()
            }
        }

    private fun viewModel(
        repository: FakeFeedRepository = FakeFeedRepository(),
        cache: FakePostInteractionsCache = FakePostInteractionsCache(),
        muteRepository: FakeMuteRepository = noOpMuteRepo,
        handler: FakePostInteractionHandler = FakePostInteractionHandler(),
        autoplayEnabled: Boolean = true,
    ): FeedViewModel =
        FeedViewModel(
            feedRepository = repository,
            sessionStateProvider = session,
            postInteractionsCache = cache,
            sharedVideoPlayer = sharedVideoPlayer,
            windowPlayback = mockk(relaxed = true),
            analytics = analytics,
            muteRepository = muteRepository,
            handler = handler,
            outgoingPostStore = outgoingStore,
            // Exposed for the screen's Compose layer; the VM never touches it,
            // so a relaxed mock is the whole of its involvement here.
            translations = mockk(relaxed = true),
            autoplayPolicy = autoplayPolicy(autoplayEnabled),
        ).also { created += it }

    // ---------- which partition a binding reads ----------

    @Test
    fun `an unbound VM reads the Following partition`() =
        feedTest {
            // A pane that never receives an explicit Bind — the pre-host
            // FeedScreen — must still show the home timeline.
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.feed.first()

            assertEquals(listOf(FeedKey.following(VIEWER)), repo.keys)
        }

    @Test
    fun `each feed kind maps to its own partition`() =
        feedTest {
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.feed.first()

            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            vm.feed.first()
            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/mine", FeedKind.Generator))
            vm.feed.first()
            vm.handleEvent(FeedEvent.Bind("at://did:plc:me/app.bsky.graph.list/friends", FeedKind.List))
            vm.feed.first()

            assertEquals(
                listOf(CacheFeedType.FOLLOWING, CacheFeedType.DISCOVER, CacheFeedType.CUSTOM, CacheFeedType.LIST),
                repo.keys.map { it.feedType },
            )
        }

    @Test
    fun `re-binding the same feed does not restart the pager`() =
        feedTest {
            // The host re-emits Bind from a LaunchedEffect on every
            // recomposition of the pane. Re-emitting the binding would restart
            // the Pager and throw away the reader's position — the opposite of
            // what this feature is for.
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.feed.first()

            vm.handleEvent(FeedEvent.Bind("", FeedKind.Following))
            vm.handleEvent(FeedEvent.Bind("", FeedKind.Following))
            vm.feed.first()

            assertEquals(1, repo.keys.size)
        }

    @Test
    fun `a signed-out reader bound to Discover reads the guest partition`() =
        feedTest {
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            vm.feed.first()

            assertEquals(
                listOf(FeedKey(FeedKey.GUEST_ACCOUNT, CacheFeedType.DISCOVER, PinnedFeedsRepository.DISCOVER_FEED_URI)),
                repo.keys,
            )
        }

    @Test
    fun `signing in keeps the guest partition until the reader refreshes`() =
        feedTest {
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            backgroundScope.launch { vm.feed.collect { } }
            advanceUntilIdle()

            session.state.value = SessionState.SignedIn(handle = "viewer.bsky.social", did = VIEWER)
            advanceUntilIdle()
            assertEquals(listOf(FeedKey.GUEST_ACCOUNT), repo.keys.map { it.accountDid })

            vm.handleEvent(FeedEvent.Refresh)
            advanceUntilIdle()
            assertEquals(listOf(FeedKey.GUEST_ACCOUNT, VIEWER), repo.keys.map { it.accountDid })
            assertEquals(CacheFeedType.DISCOVER, repo.keys.last().feedType)
        }

    @Test
    fun `a feed opened after sign-in reads the account's partition at once`() =
        feedTest {
            session.state.value = SessionState.SignedOut
            viewModel().handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            session.state.value = SessionState.SignedIn(handle = "viewer.bsky.social", did = VIEWER)
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            vm.feed.first()

            assertEquals(listOf(VIEWER), repo.keys.map { it.accountDid })
        }

    @Test
    fun `binding another feed after sign-in lets go of the guest partition`() =
        feedTest {
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            backgroundScope.launch { vm.feed.collect { } }
            advanceUntilIdle()
            session.state.value = SessionState.SignedIn(handle = "viewer.bsky.social", did = VIEWER)

            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/cats", FeedKind.Generator))
            advanceUntilIdle()

            assertEquals(listOf(FeedKey.GUEST_ACCOUNT, VIEWER), repo.keys.map { it.accountDid })
        }

    @Test
    fun `a signed-out reader's custom feed reads the guest partition too`() =
        feedTest {
            // A generator opened from Search or a profile: the guest's rows go
            // to the guest partition, never to an account's.
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/cats", FeedKind.Generator))
            vm.feed.first()

            assertEquals(listOf(FeedKey.GUEST_ACCOUNT), repo.keys.map { it.accountDid })
            assertEquals(listOf(CacheFeedType.CUSTOM), repo.keys.map { it.feedType })
        }

    @Test
    fun `a signed-out reader bound to Following reads nothing`() =
        feedTest {
            // A guest has no home timeline: the public AppView refuses
            // getTimeline. Opening the partition would only fail.
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            // Collected, as the screen would: the feed is cold, so without a
            // collector nothing is read whatever the key resolves to.
            val reading = launch { vm.feed.collect { } }
            advanceUntilIdle()

            assertEquals(emptyList<FeedKey>(), repo.keys)
            reading.cancel()
        }

    @Test
    fun `nothing is read while the session is still loading`() =
        feedTest {
            // At cold start a signed-in reader is Loading first. Reading the
            // guest partition in that moment would show them un-personalised
            // rows; reading nothing is the only safe answer.
            session.state.value = SessionState.Loading
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            val reading = launch { vm.feed.collect { } }
            advanceUntilIdle()
            assertEquals(emptyList<FeedKey>(), repo.keys)

            session.state.value = SessionState.SignedIn(handle = "viewer.bsky.social", did = VIEWER)
            advanceUntilIdle()

            assertEquals(listOf(VIEWER), repo.keys.map { it.accountDid })
            reading.cancel()
        }

    // ---------- the optimistic transforms ----------
    //
    // Driven through the extracted composition rather than `vm.feed`: that
    // flow is `cachedIn(viewModelScope)`, and `asSnapshot` cannot settle over a
    // scope the test has no way to complete. The VM's own tests below cover
    // what it does with these — which set it fills, and when it empties them.

    @Test
    fun `muting filters that author's items out`() =
        runTest {
            val items = listOf(single("at://mine", author = MUTED), single("at://theirs", author = OTHER))

            val kept = paged(items).withOptimisticState(mutes = setOf(MUTED)).asSnapshot()

            assertEquals(listOf("at://theirs"), kept.map { it.leafId })
        }

    @Test
    fun `an empty mute set changes nothing, and keeps item identity`() =
        runTest {
            // The common case. Preserving identity is what lets LazyColumn skip
            // recomposition for rows that did not change.
            val item = single("at://a")

            val kept = paged(listOf(item)).withOptimisticState().asSnapshot()

            assertSame(item, kept.single().item)
        }

    @Test
    fun `muting filters a cluster by its leaf's author, not its context`() =
        runTest {
            // The leaf is the followed post; root and parent are context. A
            // cluster whose leaf is someone else replying to the muted author
            // stays, which is what the server's next fetch does too.
            val items =
                listOf(
                    cluster(rootAuthor = OTHER, leafUri = "at://muted-leaf", leafAuthor = MUTED),
                    cluster(rootAuthor = MUTED, leafUri = "at://other-leaf", leafAuthor = OTHER),
                )

            val kept = paged(items).withOptimisticState(mutes = setOf(MUTED)).asSnapshot()

            assertEquals(listOf("at://other-leaf"), kept.map { it.leafId })
        }

    @Test
    fun `muting filters a whole chain by that author`() =
        runTest {
            val items =
                listOf(
                    FeedItemUi.SelfThreadChain(
                        persistentListOf(
                            samplePost("at://c1", authorDid = MUTED),
                            samplePost("at://c2", authorDid = MUTED),
                        ),
                    ),
                    single("at://keep", author = OTHER),
                )

            val kept = paged(items).withOptimisticState(mutes = setOf(MUTED)).asSnapshot()

            assertEquals(listOf("at://keep"), kept.map { it.leafId })
        }

    @Test
    fun `a tombstone is never filtered by a mute`() =
        runTest {
            // It carries no author to match on.
            val items = listOf(FeedItemUi.Blocked(uri = "at://blocked", authorDid = MUTED))

            val kept = paged(items).withOptimisticState(mutes = setOf(MUTED)).asSnapshot()

            assertEquals(1, kept.size)
        }

    @Test
    fun `unmuting flips the viewer flag without filtering anything`() =
        runTest {
            val items = listOf(single("at://mine", author = MUTED, mutedByViewer = true))

            val kept = paged(items).withOptimisticState(unmutes = setOf(MUTED)).asSnapshot()

            assertFalse((kept.single().item as FeedItemUi.Single).post.viewer.isAuthorMutedByViewer)
        }

    @Test
    fun `unmuting reaches every matching post in a cluster and leaves the rest alone`() =
        runTest {
            val original = cluster(rootAuthor = MUTED, leafUri = "at://leaf", leafAuthor = OTHER)

            val kept = paged(listOf(original)).withOptimisticState(unmutes = setOf(MUTED)).asSnapshot()

            val item = kept.single().item as FeedItemUi.ReplyCluster
            assertFalse(item.root.viewer.isAuthorMutedByViewer)
            assertSame(original.leaf, item.leaf)
        }

    @Test
    fun `a cached interaction state is overlaid onto the item`() =
        runTest {
            val kept =
                paged(listOf(single("at://a")))
                    .withOptimisticState(
                        interactions =
                            persistentMapOf(
                                "at://a" to PostInteractionState(viewerLikeUri = "at://like", likeCount = 42),
                            ),
                    ).asSnapshot()

            val item = kept.single().item as FeedItemUi.Single
            assertEquals(42, item.post.stats.likeCount)
            assertEquals("at://like", item.post.viewer.likeUri)
        }

    @Test
    fun `the overlay reaches posts inside a cluster and a chain`() =
        runTest {
            val items =
                listOf(
                    cluster(rootAuthor = OTHER, leafUri = "at://leaf", leafAuthor = OTHER),
                    FeedItemUi.SelfThreadChain(persistentListOf(samplePost("at://c1"), samplePost("at://c2"))),
                )

            val kept =
                paged(items)
                    .withOptimisticState(
                        interactions =
                            persistentMapOf(
                                "at://leaf" to PostInteractionState(likeCount = 7),
                                "at://c1" to PostInteractionState(likeCount = 9),
                            ),
                    ).asSnapshot()

            assertEquals(7, (kept[0].item as FeedItemUi.ReplyCluster).leaf.stats.likeCount)
            assertEquals(
                9,
                (kept[1].item as FeedItemUi.SelfThreadChain)
                    .posts
                    .first()
                    .stats.likeCount,
            )
        }

    @Test
    fun `a deleted post leaves the list instead of being re-rendered`() =
        runTest {
            val kept =
                paged(listOf(single("at://gone"), single("at://stays")))
                    .withOptimisticState(
                        interactions = persistentMapOf("at://gone" to PostInteractionState(isDeleted = true)),
                    ).asSnapshot()

            assertEquals(listOf("at://stays"), kept.map { it.leafId })
        }

    @Test
    fun `deleting a chain's leaf removes the item, deleting its ancestor does not`() =
        runTest {
            // The check reads leafId, not key. It read `key` while the two were
            // the same value; now a chain is keyed on its FIRST post, so a
            // check on `key` would look "chain:…" up in a map of post URIs,
            // never match, and silently leave deleted posts in the feed.
            val chain =
                FeedItemUi.SelfThreadChain(
                    persistentListOf(samplePost("at://first"), samplePost("at://leaf")),
                )

            val ancestorDeleted =
                paged(listOf(chain))
                    .withOptimisticState(
                        interactions = persistentMapOf("at://first" to PostInteractionState(isDeleted = true)),
                    ).asSnapshot()
            assertEquals(1, ancestorDeleted.size)

            val leafDeleted =
                paged(listOf(chain))
                    .withOptimisticState(
                        interactions = persistentMapOf("at://leaf" to PostInteractionState(isDeleted = true)),
                    ).asSnapshot()
            assertEquals(emptyList<String>(), leafDeleted.map { it.leafId })
        }

    // ---------- what the VM does with the optimistic sets ----------

    @Test
    fun `muting calls the repository`() =
        feedTest {
            val mute = FakeMuteRepository()
            val vm = viewModel(muteRepository = mute)

            vm.onOverflowAction(samplePost("at://mine", authorDid = MUTED), PostOverflowAction.MuteAuthor)
            advanceUntilIdle()

            assertEquals(listOf(MUTED), mute.muteActorCalls)
        }

    @Test
    fun `a guest's mute goes to the handler, not the mute repository`() =
        feedTest {
            session.state.value = SessionState.SignedOut
            val mute = FakeMuteRepository()
            val handler = FakePostInteractionHandler().apply { guest = true }
            val vm = viewModel(muteRepository = mute, handler = handler)

            vm.onOverflowAction(samplePost("at://mine", authorDid = MUTED), PostOverflowAction.MuteAuthor)
            advanceUntilIdle()

            assertEquals(listOf(PostOverflowAction.MuteAuthor), handler.overflowActions)
            assertTrue(mute.muteActorCalls.isEmpty())
        }

    @Test
    fun `a failed mute reports it, and the rollback is removing the DID`() =
        feedTest {
            // Rollback is removing the DID from the set, not restoring a saved
            // list: the rows were only filtered, so they return where they were.
            val mute = FakeMuteRepository().apply { nextMuteResult = Result.failure(IOException("down")) }
            val vm = viewModel(muteRepository = mute)

            vm.effects.test {
                vm.onOverflowAction(samplePost("at://mine", authorDid = MUTED), PostOverflowAction.MuteAuthor)
                advanceUntilIdle()
                assertEquals(FeedEffect.ShowError(FeedError.Network), awaitItem())
            }
        }

    @Test
    fun `unmuting calls the repository`() =
        feedTest {
            val mute = FakeMuteRepository()
            val vm = viewModel(muteRepository = mute)

            vm.onOverflowAction(samplePost("at://mine", authorDid = MUTED), PostOverflowAction.UnmuteAuthor)
            advanceUntilIdle()

            assertEquals(listOf(MUTED), mute.unmuteActorCalls)
        }

    @Test
    fun `a failed unmute reports it`() =
        feedTest {
            val mute = FakeMuteRepository().apply { nextUnmuteResult = Result.failure(IOException("down")) }
            val vm = viewModel(muteRepository = mute)

            vm.effects.test {
                vm.onOverflowAction(samplePost("at://mine", authorDid = MUTED), PostOverflowAction.UnmuteAuthor)
                advanceUntilIdle()
                assertEquals(FeedEffect.ShowError(FeedError.Network), awaitItem())
            }
        }

    // ---------- outgoing posts ----------

    @Test
    fun `the Following feed carries the user's just-sent posts`() =
        feedTest {
            val vm = viewModel()
            outgoingStore.set(outgoing("local-1", "at://sent"))
            advanceUntilIdle()

            assertEquals(
                listOf("local-1"),
                vm.uiState.value.outgoingPosts
                    .map { it.localId },
            )
        }

    @Test
    fun `other feeds carry none`() =
        feedTest {
            val vm = viewModel()
            outgoingStore.set(outgoing("local-1", "at://sent"))
            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            advanceUntilIdle()

            assertEquals(
                emptyList<String>(),
                vm.uiState.value.outgoingPosts
                    .map { it.localId },
            )
        }

    @Test
    fun `a reply is not shown as an outgoing row`() =
        feedTest {
            // Only top-level posts belong at the top of the timeline; a reply
            // belongs in its thread.
            val vm = viewModel()
            outgoingStore.set(outgoing("local-1", "at://sent", replyTo = "at://parent"))
            advanceUntilIdle()

            assertEquals(
                emptyList<String>(),
                vm.uiState.value.outgoingPosts
                    .map { it.localId },
            )
        }

    @Test
    fun `retry and discard go to the outgoing store`() =
        feedTest {
            val vm = viewModel()

            vm.handleEvent(FeedEvent.RetryOutgoing("local-1"))
            vm.handleEvent(FeedEvent.DiscardOutgoing("local-2"))

            assertEquals(listOf("local-1"), outgoingStore.retried)
            assertEquals(listOf("local-2"), outgoingStore.discarded)
        }

    // ---------- loaded-pages signal ----------

    @Test
    fun `loaded posts the interactions cache does not know are seeded into it`() =
        feedTest {
            // Rows read from disk were never fetched in this process. Without an
            // entry a like would start from zero counts.
            val cache = FakePostInteractionsCache()
            val vm = viewModel(cache = cache)

            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://a"), samplePost("at://b"))))

            assertEquals(listOf(listOf("at://a", "at://b")), cache.lastSeedPosts.map { page -> page.map { it.id } })
        }

    @Test
    fun `loaded posts the interactions cache already knows are not seeded back`() =
        feedTest {
            // These rows carry the cache's own overlay, or counts stored before the
            // latest fetch. Seeding them would undo what the server just sent.
            val cache = FakePostInteractionsCache()
            cache.emit(persistentMapOf("at://a" to PostInteractionState(likeCount = 99)))
            val vm = viewModel(cache = cache)

            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://a"), samplePost("at://b"))))
            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://a"))))

            assertEquals(listOf(listOf("at://b")), cache.lastSeedPosts.map { page -> page.map { it.id } })
        }

    @Test
    fun `an empty load seeds nothing`() =
        feedTest {
            val cache = FakePostInteractionsCache()
            val vm = viewModel(cache = cache)

            vm.handleEvent(FeedEvent.ItemsLoaded(emptyList()))

            assertEquals(0, cache.seedCalls.get())
        }

    @Test
    fun `view_feed is logged once per feed, not per page`() =
        feedTest {
            val vm = viewModel()

            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://a"))))
            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://b"))))

            assertEquals(listOf(ViewFeed(FeedType.Following)), analytics.events)
        }

    @Test
    fun `view_feed reports the feed kind it was logged for`() =
        feedTest {
            val vm = viewModel()

            vm.handleEvent(FeedEvent.Bind(PinnedFeedsRepository.DISCOVER_FEED_URI, FeedKind.Generator))
            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://a"))))
            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/mine", FeedKind.Generator))
            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://b"))))
            vm.handleEvent(FeedEvent.Bind("at://did:plc:me/app.bsky.graph.list/friends", FeedKind.List))
            vm.handleEvent(FeedEvent.ItemsLoaded(listOf(samplePost("at://c"))))

            assertEquals(
                listOf(ViewFeed(FeedType.Discover), ViewFeed(FeedType.Custom), ViewFeed(FeedType.List)),
                analytics.events,
            )
        }

    // ---------- the reader's place ----------

    @Test
    fun `the pager opens at the saved place`() =
        feedTest {
            // Seeding the Pager is what makes the first page fetched the one
            // the reader was in, rather than the top of the feed.
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = -24)
            val vm = viewModel(repo)

            vm.feed.first()

            assertEquals(listOf(37), repo.initialPositions)
        }

    @Test
    fun `a partition with no saved place opens at the top`() =
        feedTest {
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.feed.first()

            assertEquals(listOf<Int?>(null), repo.initialPositions)
        }

    @Test
    fun `the resolved place is offered to the screen, once`() =
        feedTest {
            // The VM never touches LazyListState (D9): it publishes where to
            // go and the list does the scrolling, then says it is done.
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = -24)
            val vm = viewModel(repo)
            vm.feed.first()

            assertEquals(repo.storedAnchor, vm.restoreTarget.value)

            vm.handleEvent(FeedEvent.RestoreConsumed)
            assertNull(vm.restoreTarget.value)
        }

    @Test
    fun `a settled scroll saves the key and the offset`() =
        feedTest {
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.AnchorChanged("single:at://post/a", offset = -24))
            advanceUntilIdle()

            assertEquals(listOf("single:at://post/a" to -24), repo.savedAnchors)
        }

    @Test
    fun `nothing is saved for a signed-out reader's Following pane`() =
        feedTest {
            // A guest bound to Following has no partition to key the place
            // against.
            session.state.value = SessionState.SignedOut
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.AnchorChanged("single:at://post/a", offset = 0))
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, Int>>(), repo.savedAnchors)
        }

    @Test
    fun `a refresh drops the saved place`() =
        feedTest {
            // The reader asked for a clean timeline (D8), so restoring them
            // into the old one would be the opposite of the gesture.
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = -24)
            val vm = viewModel(repo)
            vm.feed.first()
            assertEquals(repo.storedAnchor, vm.restoreTarget.value)

            vm.handleEvent(FeedEvent.Refresh)
            advanceUntilIdle()

            assertNull(vm.restoreTarget.value)
            assertEquals(1, repo.anchorCleared)
        }

    @Test
    fun `tapping the new-posts pill reopens the feed at the newest entry`() =
        feedTest {
            // The loaded window starts at the saved place, so scrolling it to
            // index 0 only reaches the top of what happens to be loaded —
            // hundreds of rows below the newest on a reader who was away a
            // day (nubecita-lrnv.4). The pager itself has to start at the top,
            // where the first page has nothing above it and Paging's PREPEND
            // catches up straight away.
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = -24)
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()
            assertEquals(listOf<Int?>(37), repo.initialPositions)

            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            assertEquals(listOf<Int?>(37, null), repo.initialPositions)
            // And nothing is left for the screen to restore: a pending target
            // would scroll the reader straight back to where they were.
            assertNull(vm.restoreTarget.value)
            // What was new has been seen.
            assertEquals(1, repo.dismissals)
        }

    @Test
    fun `the newest page is fetched before the feed reopens, and only then scrolled to`() =
        feedTest {
            // Reopened first, the catch-up would write the newest page ABOVE the
            // reader, and the list would keep the row it was showing — landing
            // the reader under the posts they asked to see.
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = 0)
            repo.catchUpGate = CompletableDeferred()
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()

            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()
            assertEquals(1, repo.catchUpCalls)
            assertEquals(listOf<Int?>(37), repo.initialPositions, "reopened before the catch-up wrote")
            assertEquals(false, vm.scrollToNewest.value)

            repo.catchUpGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf<Int?>(37, null), repo.initialPositions)
            assertEquals(true, vm.scrollToNewest.value)

            vm.handleEvent(FeedEvent.NewestShown)
            assertEquals(false, vm.scrollToNewest.value)
        }

    @Test
    fun `a capped catch-up still opens the feed at the newest entry, with no error`() =
        feedTest {
            // The catch-up reached its budget and left a gap. That is a
            // completed fetch, not a failure: the newest page is stored, so the
            // reader goes to it as for any other catch-up (nubecita-2xk0).
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = 0)
            repo.catchUpResult = Result.success(CatchUpOutcome.CAUGHT_UP_WITH_GAP)
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(FeedEvent.ShowNewest)
                advanceUntilIdle()
                expectNoEvents()
            }
            assertEquals(1, repo.catchUpCalls)
            assertEquals(listOf<Int?>(37, null), repo.initialPositions)
            assertEquals(true, vm.scrollToNewest.value)
        }

    @Test
    fun `a second ask while the first is still fetching starts nothing new`() =
        feedTest {
            val repo = FakeFeedRepository()
            repo.catchUpGate = CompletableDeferred()
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()

            vm.handleEvent(FeedEvent.ShowNewest)
            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            assertEquals(1, repo.catchUpCalls)
        }

    @Test
    fun `a failed fetch still opens at the newest entry held, and says why`() =
        feedTest {
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = 0)
            repo.catchUpResult = Result.failure(java.io.IOException("offline"))
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(FeedEvent.ShowNewest)
                advanceUntilIdle()
                assertTrue(awaitItem() is FeedEffect.ShowError)
            }
            assertEquals(listOf<Int?>(37, null), repo.initialPositions)
            assertEquals(true, vm.scrollToNewest.value)
        }

    @Test
    fun `switching feeds while the newest is still fetching drops that request`() =
        feedTest {
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = 0)
            repo.catchUpGate = CompletableDeferred()
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()
            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            vm.handleEvent(FeedEvent.Bind("at://did:plc:me/app.bsky.graph.list/friends", FeedKind.List))
            advanceUntilIdle()
            repo.catchUpGate?.complete(Unit)
            advanceUntilIdle()

            // The list opened at its own saved place and stays there.
            assertEquals(37, repo.initialPositions.last())
            assertEquals(false, vm.scrollToNewest.value)
        }

    @Test
    fun `asking for the newest again rebuilds again`() =
        feedTest {
            // A reader who taps twice — the pill, then the tab a minute later —
            // gets a fresh catch-up both times rather than the second ask being
            // read as "already at the top".
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()

            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()
            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            assertEquals(3, repo.initialPositions.size)
        }

    @Test
    fun `a generator feed does not rebuild when asked for the newest`() =
        feedTest {
            // D14: it refreshes on open and keeps no place, so its window
            // already starts at the top and a rebuild would only refetch it.
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)
            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/mine", FeedKind.Generator))
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()
            val before = repo.initialPositions.size

            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            assertEquals(before, repo.initialPositions.size)
            assertEquals(0, repo.dismissals)
        }

    @Test
    fun `switching feeds after asking for the newest restores the next feed's place`() =
        feedTest {
            val repo = FakeFeedRepository()
            repo.storedAnchor = FeedAnchor(position = 37, itemKey = "single:at://post/a", offset = 0)
            val vm = viewModel(repo)
            backgroundScope.launch { vm.feed.collect {} }
            advanceUntilIdle()
            vm.handleEvent(FeedEvent.ShowNewest)
            advanceUntilIdle()

            vm.handleEvent(FeedEvent.Bind("at://did:plc:me/app.bsky.graph.list/friends", FeedKind.List))
            advanceUntilIdle()

            assertEquals(37, repo.initialPositions.last())
        }

    @Test
    fun `a generator feed raises no pill, however many faces the cache offers`() =
        feedTest {
            // D14. A generator refreshes on open, so its reader is already at
            // the newest content and "posts arrived above you" is not a thing
            // that happens to them. The gate is the feed type rather than a
            // list of kinds: a pill means entries were prepended, and only a
            // feed that can ask for a `since` range has those.
            val repo = FakeFeedRepository()
            repo.newPosts.value =
                persistentListOf(AuthorUi(did = "did:plc:nova", handle = "nova.astro", displayName = "Nova", avatarUrl = null))
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.Bind("at://did:plc:gen/app.bsky.feed.generator/mine", FeedKind.Generator))
            vm.feed.first()

            // Collected, because the pill's flow is `WhileSubscribed`: the
            // faces only reach it while something is listening, which on the
            // screen is the composition.
            vm.newPosts.test {
                assertEquals(persistentListOf<AuthorUi>(), awaitItem())
                advanceUntilIdle()
                expectNoEvents()
            }
        }

    @Test
    fun `the Following feed does raise one, from the same cache`() =
        feedTest {
            // The other half of the gate, so a change that empties the pill
            // everywhere cannot pass by satisfying the test above alone.
            val repo = FakeFeedRepository()
            val nova = AuthorUi(did = "did:plc:nova", handle = "nova.astro", displayName = "Nova", avatarUrl = null)
            repo.newPosts.value = persistentListOf(nova)
            val vm = viewModel(repo)

            vm.feed.first()

            vm.newPosts.test {
                // The replayed empty initial value may or may not reach this
                // collector before the query's first emission, so skip past it
                // rather than assume which arrives.
                var faces = awaitItem()
                while (faces.isEmpty()) faces = awaitItem()
                assertEquals(persistentListOf(nova), faces)
            }
        }

    // ---------- the seam's fill ----------

    @Test
    fun `a second ask while a fill is in flight does not start a second fill`() =
        feedTest {
            // The row asks on every crossing and a reader can also tap it, so
            // without the guard a fill that takes a moment would be started
            // again by the next recomposition — N prepends for one gap.
            val repo = FakeFeedRepository()
            repo.catchUpGate = CompletableDeferred()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.FillSeam(-250))
            vm.handleEvent(FeedEvent.FillSeam(-250))
            advanceUntilIdle()

            assertEquals(1, repo.catchUpCalls)
            assertTrue(vm.uiState.value.isFillingSeam)

            repo.catchUpGate?.complete(Unit)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isFillingSeam)
        }

    @Test
    fun `the next crossing fills again once the previous one has finished`() =
        feedTest {
            // The guard is in-flight-only, not once-per-seam: a fill that
            // narrowed the gap without closing it leaves the same seam in
            // place, and the reader scrolling back to it means the same thing
            // it meant the first time.
            val repo = FakeFeedRepository()
            val vm = viewModel(repo)

            vm.handleEvent(FeedEvent.FillSeam(-250))
            advanceUntilIdle()
            vm.handleEvent(FeedEvent.FillSeam(-250))
            advanceUntilIdle()

            assertEquals(2, repo.catchUpCalls)
        }

    @Test
    fun `a failed fill surfaces an error and leaves nothing in flight`() =
        feedTest {
            val repo = FakeFeedRepository()
            repo.catchUpResult = Result.failure(IOException("offline"))
            val vm = viewModel(repo)

            vm.effects.test {
                vm.handleEvent(FeedEvent.FillSeam(-250))
                advanceUntilIdle()

                assertEquals(FeedEffect.ShowError(FeedError.Network), awaitItem())
            }
            assertFalse(vm.uiState.value.isFillingSeam)
        }

    // ---------- autoplay ----------

    @Test
    fun `state carries the resolved autoplay answer`() =
        feedTest {
            val vm = viewModel(autoplayEnabled = false)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.videoAutoplayEnabled)
        }

    @Test
    fun `autoplay defaults to enabled so the pre-emission frame does not flash a stopped feed`() =
        feedTest {
            // The policy's flow is cold, and seeding `false` would show every
            // video card with a play badge for a frame on every cold start.
            assertTrue(FeedState().videoAutoplayEnabled)
        }

    // ---------- navigation effects ----------

    @Test
    fun `tapping a post, author, image, quote, video or tag navigates`() =
        feedTest {
            val vm = viewModel()

            vm.effects.test {
                vm.handleEvent(FeedEvent.OnPostTapped(samplePost("at://p")))
                assertEquals(FeedEffect.NavigateToPost("at://p"), awaitItem())

                vm.handleEvent(FeedEvent.OnAuthorTapped("did:plc:someone"))
                assertEquals(FeedEffect.NavigateToAuthor("did:plc:someone"), awaitItem())

                vm.handleEvent(FeedEvent.OnImageTapped(samplePost("at://p"), 2))
                assertEquals(FeedEffect.NavigateToMediaViewer("at://p", 2), awaitItem())

                vm.handleEvent(FeedEvent.OnQuotedImageTapped("at://quoted", 1))
                assertEquals(FeedEffect.NavigateToMediaViewer("at://quoted", 1), awaitItem())

                vm.handleEvent(FeedEvent.OnQuotedPostTapped("at://quoted"))
                assertEquals(FeedEffect.NavigateToPost("at://quoted"), awaitItem())

                vm.handleEvent(FeedEvent.OnVideoTapped("at://video"))
                assertEquals(FeedEffect.NavigateToVideoPlayer("at://video"), awaitItem())

                vm.handleEvent(FeedEvent.OnTagTapped("kotlin", "alice.bsky.social"))
                assertEquals(FeedEffect.NavigateTo(Hashtag("kotlin", "alice.bsky.social")), awaitItem())
            }
        }

    // ---------- error mapping ----------

    @Test
    fun `load failures map to the categories the error screen renders`() {
        assertEquals(FeedError.Unauthenticated, NoSessionException().toFeedError())
        assertEquals(FeedError.Network, IOException("down").toFeedError())
        assertEquals(FeedError.FeedNotFound, xrpcError("UnknownFeed").toFeedError())
        assertEquals(
            FeedError.FeedOffline(serverMessage = "generator is down"),
            xrpcError("UpstreamFailure", "generator is down").toFeedError(),
        )
        assertEquals(
            FeedError.FeedOffline(serverMessage = "generator is down"),
            xrpcError("UpstreamTimeout", "generator is down").toFeedError(),
        )
    }

    @Test
    fun `a blank upstream message normalises to no message at all`() {
        // Otherwise the screen renders a dangling "Message from server:" label.
        assertEquals(FeedError.FeedOffline(serverMessage = null), xrpcError("UpstreamFailure", "").toFeedError())
    }

    @Test
    fun `a generator that needs a signed-in viewer is Unauthenticated`() =
        runTest {
            // The body public.api.bsky.app returned for `thevids` with no
            // session, recorded 2026-12-16. Driven through a real client so the
            // test exercises the exception the SDK actually throws for a 401,
            // not a mock shaped like the one the mapping expects.
            val engine =
                MockEngine {
                    respond(
                        content = """{"error":"AuthRequired","message":"this feed requires a signed-in viewer"}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val failure =
                runCatching {
                    FeedService(XrpcClient("https://public.test", HttpClient(engine)))
                        .getFeed(GetFeedRequest(feed = AtUri("at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/thevids")))
                }.exceptionOrNull()

            assertEquals(FeedError.Unauthenticated, requireNotNull(failure) { "the 401 must throw" }.toFeedError())
        }

    @Test
    fun `an unmapped XrpcError is Unknown, not Network`() {
        // XrpcError is a RuntimeException, so the ordering in the mapping is
        // what keeps it from falling through to the IOException branch.
        assertTrue(xrpcError("SomethingElse").toFeedError() is FeedError.Unknown)
    }

    private companion object {
        const val VIEWER = "did:plc:viewer"
        const val MUTED = "did:plc:muted"
        const val OTHER = "did:plc:other"
    }
}

// ---------- fixtures ----------

/**
 * The leaf of a rendered row.
 *
 * The transforms now carry seams as well as items, so every assertion about
 * what survived them unwraps first — and a seam reaching one of these is a
 * failure worth the cast's exception, not something to silently skip.
 */
private val CachedFeedRow.item: FeedItemUi
    get() = (this as CachedFeedRow.Item).item

private val CachedFeedRow.leafId: String
    get() = item.leafId

/** One page of [items], the shape the transforms see. */
private fun paged(items: List<FeedItemUi>): Flow<PagingData<CachedFeedRow>> = flowOf(PagingData.from(items.map<FeedItemUi, CachedFeedRow>(CachedFeedRow::Item)))

/** The transform chain under test, with every input defaulting to "nothing optimistic". */
private fun Flow<PagingData<CachedFeedRow>>.withOptimisticState(
    mutes: Set<String> = emptySet(),
    unmutes: Set<String> = emptySet(),
    interactions: PersistentMap<String, PostInteractionState> = persistentMapOf(),
): Flow<PagingData<CachedFeedRow>> =
    withOptimisticState(
        mutedAuthors = flowOf(mutes),
        unmutedAuthors = flowOf(unmutes),
        interactions = flowOf(interactions),
    )

private fun single(
    uri: String,
    author: String = "did:plc:fake",
    mutedByViewer: Boolean = false,
): FeedItemUi.Single =
    FeedItemUi.Single(
        samplePost(uri, authorDid = author, viewer = ViewerStateUi(isAuthorMutedByViewer = mutedByViewer)),
    )

private fun cluster(
    rootAuthor: String,
    leafUri: String,
    leafAuthor: String,
): FeedItemUi.ReplyCluster =
    FeedItemUi.ReplyCluster(
        root = samplePost("at://root", authorDid = rootAuthor),
        parent = samplePost("at://parent", authorDid = rootAuthor),
        leaf = samplePost(leafUri, authorDid = leafAuthor),
        hasEllipsis = false,
    )

private fun samplePost(
    id: String,
    cid: String = "bafyreifakefakefakefakefakefakefakefakefakefake",
    stats: PostStatsUi = PostStatsUi(),
    viewer: ViewerStateUi = ViewerStateUi(),
    authorDid: String = "did:plc:fake",
): PostUi =
    PostUi(
        id = id,
        cid = cid,
        author =
            AuthorUi(
                did = authorDid,
                handle = "fake.bsky.social",
                displayName = "Fake",
                avatarUrl = null,
            ),
        createdAt = Instant.parse("2026-04-25T12:00:00Z"),
        text = "fake text $id",
        facets = persistentListOf(),
        embed = EmbedUi.Empty,
        stats = stats,
        viewer = viewer,
        repostedBy = null,
    )

private fun outgoing(
    localId: String,
    uri: String,
    replyTo: String? = null,
): OutgoingPost =
    OutgoingPost(
        localId = localId,
        draft =
            PostDraft(
                text = "sent",
                attachments = emptyList(),
                replyTo = null,
                replyToUri = replyTo,
            ),
        post = samplePost(uri),
        status = OutgoingPostStatus.Sending,
        threadId = localId,
        threadIndex = 0,
        threadSize = 1,
    )

private fun xrpcError(
    name: String,
    message: String? = null,
): XrpcError =
    mockk<XrpcError>(relaxed = true) {
        every { errorName } returns name
        every { errorMessage } returns message
    }

private fun autoplayPolicy(videoAutoplayEnabled: Boolean = true): AutoplayPolicy =
    AutoplayPolicy(
        preferences =
            mockk(relaxed = true) {
                every { autoplayPreference } returns
                    flowOf(
                        if (videoAutoplayEnabled) AutoplayPreference.ALWAYS else AutoplayPreference.NEVER,
                    )
                every { autoplayGifs } returns flowOf(true)
            },
        networkStatus = mockk { every { isMetered } returns flowOf(false) },
    )

/** A signed-in viewer, which is what having a feed at all requires. */
private class FakeSessionStateProvider : SessionStateProvider {
    override val state =
        MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer"))

    override suspend fun refresh() = Unit
}

/**
 * Serves one page of [items] for every partition, recording the keys it was
 * asked for so the binding tests can prove which partition was read.
 */
private class FakeFeedRepository(
    private val items: List<FeedItemUi> = emptyList(),
) : FeedRepository {
    val keys = mutableListOf<FeedKey>()
    val initialPositions = mutableListOf<Int?>()

    override fun pagedFeed(
        feedKey: FeedKey,
        initialPosition: Int?,
    ): Flow<PagingData<CachedFeedRow>> {
        keys += feedKey
        initialPositions += initialPosition
        return flowOf(PagingData.from(items.map<FeedItemUi, CachedFeedRow>(CachedFeedRow::Item)))
    }

    override fun head(
        feedKey: FeedKey,
        n: Int,
    ): Flow<List<PostUi>> = flowOf(emptyList())

    override suspend fun refresh(feedKey: FeedKey): Result<Boolean> = Result.success(true)

    /** How many fills were asked for, and what each one answers. */
    var catchUpCalls = 0
    var catchUpResult: Result<CatchUpOutcome> = Result.success(CatchUpOutcome.CAUGHT_UP)
    var catchUpGate: CompletableDeferred<Unit>? = null

    override suspend fun catchUp(feedKey: FeedKey): Result<CatchUpOutcome> {
        catchUpCalls++
        catchUpGate?.await()
        return catchUpResult
    }

    /** The saved place, as the screen would have written it. */
    var storedAnchor: FeedAnchor? = null
    val savedAnchors = mutableListOf<Pair<String, Int>>()
    var anchorCleared = 0

    override suspend fun anchor(feedKey: FeedKey): FeedAnchor? = storedAnchor

    override suspend fun saveAnchor(
        feedKey: FeedKey,
        itemKey: String,
        offset: Int,
    ) {
        savedAnchors += itemKey to offset
    }

    override suspend fun clearAnchor(feedKey: FeedKey) {
        anchorCleared++
    }

    /** Faces the pill would show, and whether the reader dismissed them. */
    val newPosts = MutableStateFlow<ImmutableList<AuthorUi>>(persistentListOf())
    var dismissals = 0

    override fun newPostAuthors(feedKey: FeedKey): Flow<ImmutableList<AuthorUi>> = newPosts

    override suspend fun dismissNewPosts(feedKey: FeedKey) {
        dismissals++
    }

    override suspend fun trimToCap(
        feedKey: FeedKey,
        cap: Int,
        anchorItemPosition: Int?,
        ceiling: Int,
    ) = Unit

    override suspend fun clearAccount(accountDid: String) = Unit
}
