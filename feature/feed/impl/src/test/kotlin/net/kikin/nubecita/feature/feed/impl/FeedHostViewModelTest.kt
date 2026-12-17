package net.kikin.nubecita.feature.feed.impl

import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionEndNotice
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository.Companion.DISCOVER_FEED_URI
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository.Companion.FOLLOWING_FEED_URI
import net.kikin.nubecita.core.feeds.PinnedFeedsResult
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.profile.ActorProfile
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.profile.NubecitaAccount
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
internal class FeedHostViewModelTest {
    // Share the test dispatcher between Dispatchers.Main (set by the
    // extension) and runTest so the VM's init { observeAndRefresh() } coroutine —
    // launched on viewModelScope (Main) — is driven by the same scheduler
    // advanceUntilIdle() controls. Mirrors FeedViewModelTest's harness.
    @JvmField
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val following =
        PinnedFeedUi(
            id = "following",
            uri = FOLLOWING_FEED_URI,
            kind = FeedKind.Following,
            displayName = "Following",
            avatarUrl = null,
        )
    private val art =
        PinnedFeedUi(
            id = "art",
            uri = "at://did:plc:x/app.bsky.feed.generator/art",
            kind = FeedKind.Generator,
            displayName = "Art",
            avatarUrl = null,
        )
    private val discover =
        PinnedFeedUi(
            id = "discover",
            uri = "at://did:plc:x/app.bsky.feed.generator/whats-hot",
            kind = FeedKind.Generator,
            displayName = "Discover",
            avatarUrl = null,
        )
    private val bskyDiscover =
        PinnedFeedUi(
            id = "bsky-discover",
            uri = DISCOVER_FEED_URI,
            kind = FeedKind.Generator,
            displayName = "Discover",
            avatarUrl = null,
        )
    private val friendsList =
        PinnedFeedUi(
            id = "friends",
            uri = "at://did:plc:x/app.bsky.graph.list/friends",
            kind = FeedKind.List,
            displayName = "Friends",
            avatarUrl = null,
        )

    /**
     * Builds a VM with mocked repos.
     *
     * [pinnedFeedsRepository.observePinnedFeeds] emits a single [PinnedFeedsResult].
     * [pinnedFeedsRepository.refresh] returns [refreshResult] (default: success).
     * [pinnedFeedsRepository.validateSelectedFeedUri] mirrors the real validation.
     */
    private fun buildVm(
        feeds: List<PinnedFeedUi>,
        usedFallback: Boolean = false,
        persisted: String? = null,
        refreshResult: Result<Unit> = Result.success(Unit),
        account: MutableStateFlow<CurrentAccount?> = MutableStateFlow(null),
        nubecitaProfile: Result<ActorProfile> = Result.failure(IOException("not stubbed")),
        session: MutableStateFlow<SessionState> = MutableStateFlow(SIGNED_IN),
        notice: SessionEndNotice = SessionEndNotice(),
    ): Triple<FeedHostViewModel, PinnedFeedsRepository, UserPreferencesRepository> {
        val pinnedRepo = mockk<PinnedFeedsRepository>()
        every { pinnedRepo.observePinnedFeeds() } returns
            flowOf(PinnedFeedsResult(feeds = feeds.toImmutableList(), usedFallback = usedFallback))
        coEvery { pinnedRepo.refresh() } returns refreshResult
        every { pinnedRepo.validateSelectedFeedUri(any(), any()) } answers {
            val candidate = firstArg<String?>()
            val pinned = secondArg<List<PinnedFeedUi>>()
            if (candidate != null && pinned.any { it.uri == candidate }) candidate else FOLLOWING_FEED_URI
        }
        val prefs = mockk<UserPreferencesRepository>(relaxed = true)
        every { prefs.lastSelectedFeedUri } returns flowOf(persisted)
        val accounts = mockk<CurrentAccountRepository>()
        every { accounts.account } returns account
        val profiles = mockk<ActorProfileRepository>()
        coEvery { profiles.fetchProfile(NubecitaAccount.DID) } returns nubecitaProfile
        val vm = FeedHostViewModel(pinnedRepo, prefs, accounts, profiles, sessionOf(session), notice)
        return Triple(vm, pinnedRepo, prefs)
    }

    @Test
    fun `load success splits feeds and lists and reaches Ready`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(feeds = listOf(following, art, friendsList))
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(state.status is FeedHostStatus.Ready)
            assertEquals(listOf(following, art), state.feedChips)
            assertEquals(listOf(friendsList), state.pinnedLists)
        }

    @Test
    fun `nothing pinned reaches Ready with the default chips and no ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            // usedFallback=true with a successful refresh is an account with nothing
            // pinned (every new account), not an error: no Retry chip, no toast.
            val (vm, _, _) =
                buildVm(feeds = listOf(following, discover), usedFallback = true)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.status is FeedHostStatus.Ready)
            assertEquals(listOf(following, discover), vm.uiState.value.feedChips)

            vm.effects.test {
                expectNoEvents()
                cancelAndConsumeRemainingEvents()
            }
        }

    @Test
    fun `fallback after a failed refresh reaches ErrorFallback and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            // The defaults are on screen because the pinned feeds couldn't be read.
            val (vm, _, _) =
                buildVm(
                    feeds = listOf(following, discover),
                    usedFallback = true,
                    refreshResult = Result.failure(IOException("network error")),
                )
            advanceUntilIdle()

            assertTrue(vm.uiState.value.status is FeedHostStatus.ErrorFallback)
            vm.effects.test {
                assertTrue(awaitItem() is FeedHostEffect.ShowError)
                cancelAndConsumeRemainingEvents()
            }
        }

    @Test
    fun `a Retry that succeeds clears ErrorFallback`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, pinnedRepo, _) =
                buildVm(
                    feeds = listOf(following, discover),
                    usedFallback = true,
                    refreshResult = Result.failure(IOException("network error")),
                )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.status is FeedHostStatus.ErrorFallback)

            coEvery { pinnedRepo.refresh() } returns Result.success(Unit)
            vm.handleEvent(FeedHostEvent.Retry)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.status is FeedHostStatus.Ready)
        }

    @Test
    fun `a collector failure stays ErrorFallback after a successful Retry`() =
        runTest(mainDispatcher.dispatcher) {
            val pinnedRepo = mockk<PinnedFeedsRepository>()
            every { pinnedRepo.observePinnedFeeds() } returns
                flow {
                    emit(PinnedFeedsResult(feeds = listOf(following, discover).toImmutableList(), usedFallback = true))
                    throw IllegalStateException("room closed")
                }
            coEvery { pinnedRepo.refresh() } returns Result.success(Unit)
            every { pinnedRepo.validateSelectedFeedUri(any(), any()) } returns FOLLOWING_FEED_URI
            val prefs = mockk<UserPreferencesRepository>(relaxed = true)
            every { prefs.lastSelectedFeedUri } returns flowOf(null)
            val accounts = mockk<CurrentAccountRepository>()
            every { accounts.account } returns MutableStateFlow(null)
            val vm =
                FeedHostViewModel(
                    pinnedRepo,
                    prefs,
                    accounts,
                    mockk<ActorProfileRepository>(),
                    sessionOf(MutableStateFlow(SIGNED_IN)),
                    SessionEndNotice(),
                )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.status is FeedHostStatus.ErrorFallback)

            vm.handleEvent(FeedHostEvent.Retry)
            advanceUntilIdle()

            // The cache observer is dead; a good refresh can't show anything new.
            assertTrue(vm.uiState.value.status is FeedHostStatus.ErrorFallback)
        }

    @Test
    fun `failed refresh emits ShowError even when cache is usable`() =
        runTest(mainDispatcher.dispatcher) {
            // observePinnedFeeds() succeeds (Ready), but refresh() fails → ShowError.
            val (vm, _, _) =
                buildVm(
                    feeds = listOf(following, discover),
                    usedFallback = false,
                    refreshResult = Result.failure(IOException("network error")),
                )
            advanceUntilIdle()

            assertTrue(vm.uiState.value.status is FeedHostStatus.Ready)

            vm.effects.test {
                assertTrue(awaitItem() is FeedHostEffect.ShowError)
                cancelAndConsumeRemainingEvents()
            }
        }

    @Test
    fun `restore uses persisted uri when still pinned`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) =
                buildVm(feeds = listOf(following, art), persisted = art.uri)
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `restore falls back to Following when persisted uri is stale`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) =
                buildVm(
                    feeds = listOf(following, art),
                    persisted = "at://did:plc:x/app.bsky.feed.generator/gone",
                )
            advanceUntilIdle()

            assertEquals(FOLLOWING_FEED_URI, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `SelectFeed updates selection and persists it`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, prefs) = buildVm(feeds = listOf(following, art))
            advanceUntilIdle()

            vm.handleEvent(FeedHostEvent.SelectFeed(art.uri))
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
            coVerify { prefs.setLastSelectedFeedUri(art.uri) }
        }

    @Test
    fun `SelectList activates the list and persists it`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, prefs) = buildVm(feeds = listOf(following, friendsList))
            advanceUntilIdle()

            vm.handleEvent(FeedHostEvent.SelectList(friendsList.uri))
            advanceUntilIdle()

            assertEquals(friendsList.uri, vm.uiState.value.selectedFeedUri)
            coVerify { prefs.setLastSelectedFeedUri(friendsList.uri) }
        }

    @Test
    fun `re-selecting the active feed does not re-persist`() =
        runTest(mainDispatcher.dispatcher) {
            // art is restored as the active feed; re-selecting it is a no-op.
            val (vm, _, prefs) = buildVm(feeds = listOf(following, art), persisted = art.uri)
            advanceUntilIdle()

            vm.handleEvent(FeedHostEvent.SelectFeed(art.uri))
            advanceUntilIdle()

            coVerify(exactly = 0) { prefs.setLastSelectedFeedUri(any()) }
        }

    @Test
    fun `SelectFeed with unpinned uri does not update selection or persist it`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, prefs) = buildVm(feeds = listOf(following, art))
            advanceUntilIdle()

            val unpinnedUri = "at://did:plc:x/app.bsky.feed.generator/unpinned"
            vm.handleEvent(FeedHostEvent.SelectFeed(unpinnedUri))
            advanceUntilIdle()

            assertEquals(FOLLOWING_FEED_URI, vm.uiState.value.selectedFeedUri)
            coVerify(exactly = 0) { prefs.setLastSelectedFeedUri(any()) }
        }

    @Test
    fun `Retry triggers a new refresh without resetting selected feed`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, pinnedRepo, _) = buildVm(feeds = listOf(following, art), persisted = art.uri)
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)

            vm.handleEvent(FeedHostEvent.Retry)
            advanceUntilIdle()

            // refresh() is called a second time on Retry.
            coVerify(atLeast = 2) { pinnedRepo.refresh() }
            // Selection is preserved.
            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    private fun accountFollowing(count: Long?) = MutableStateFlow<CurrentAccount?>(CurrentAccount("did:plc:me", "me.test", "Me", null, followsCount = count))

    private fun nubecita(followUri: String?) = Result.success(ActorProfile(NubecitaAccount.DID, NubecitaAccount.HANDLE, null, null, viewerFollowingUri = followUri))

    @Test
    fun `zero follows opens Discover ignoring persisted selection`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(listOf(following, art, bskyDiscover), persisted = art.uri, account = accountFollowing(0))
            advanceUntilIdle()

            assertEquals(DISCOVER_FEED_URI, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `follows only nubecita opens Discover`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) =
                buildVm(
                    listOf(following, bskyDiscover),
                    account = accountFollowing(1),
                    nubecitaProfile = nubecita("at://did:plc:me/app.bsky.graph.follow/1"),
                )
            advanceUntilIdle()

            assertEquals(DISCOVER_FEED_URI, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `one non-nubecita follow uses persisted selection`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) =
                buildVm(listOf(following, art, bskyDiscover), persisted = art.uri, account = accountFollowing(1), nubecitaProfile = nubecita(null))
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `nubecita lookup failure with one follow uses persisted selection`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(listOf(following, art, bskyDiscover), persisted = art.uri, account = accountFollowing(1))
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `null followsCount uses persisted selection`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(listOf(following, art, bskyDiscover), persisted = art.uri, account = accountFollowing(null))
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `discover not pinned falls back to first pinned feed`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(listOf(following, art), persisted = art.uri, account = accountFollowing(0))
            advanceUntilIdle()

            assertEquals(FOLLOWING_FEED_URI, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `count rising restores persisted selection`() =
        runTest(mainDispatcher.dispatcher) {
            val account = accountFollowing(0)
            val (vm, _, _) = buildVm(listOf(following, art, bskyDiscover), persisted = art.uri, account = account)
            advanceUntilIdle()
            assertEquals(DISCOVER_FEED_URI, vm.uiState.value.selectedFeedUri)

            account.value = account.value?.copy(followsCount = 5)
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `user tap during fallback is kept and persisted`() =
        runTest(mainDispatcher.dispatcher) {
            val account = accountFollowing(0)
            val (vm, _, prefs) = buildVm(listOf(following, art, bskyDiscover), account = account)
            advanceUntilIdle()

            vm.handleEvent(FeedHostEvent.SelectFeed(art.uri))
            advanceUntilIdle()
            account.value = account.value?.copy(followsCount = 5)
            advanceUntilIdle()

            assertEquals(art.uri, vm.uiState.value.selectedFeedUri)
            coVerify { prefs.setLastSelectedFeedUri(art.uri) }
            coVerify(exactly = 0) { prefs.setLastSelectedFeedUri(DISCOVER_FEED_URI) }
        }

    // ---------- a signed-out reader ----------

    @Test
    fun `a signed-out reader gets Discover alone and the pinned feeds are never read`() =
        runTest(mainDispatcher.dispatcher) {
            // saved_feeds is not keyed by account: after a sign-out it can
            // still hold the last account's pins. Seeded here to prove the
            // guest pager ignores it rather than happening to be empty.
            val (vm, pinnedRepo, prefs) =
                buildVm(
                    listOf(following, art, friendsList),
                    persisted = art.uri,
                    session = MutableStateFlow(SessionState.SignedOut),
                )
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(FeedHostStatus.Ready, state.status)
            assertEquals(listOf(DISCOVER_FEED_URI), state.feedChips.map { it.uri })
            assertEquals(emptyList<PinnedFeedUi>(), state.pinnedLists)
            assertEquals(DISCOVER_FEED_URI, state.selectedFeedUri)
            verify(exactly = 0) { pinnedRepo.observePinnedFeeds() }
            coVerify(exactly = 0) { pinnedRepo.refresh() }
            verify(exactly = 0) { prefs.lastSelectedFeedUri }
        }

    @Test
    fun `retry does nothing for a signed-out reader`() =
        runTest(mainDispatcher.dispatcher) {
            // The refresh reads the account's preferences; for a guest it
            // could only fail and raise an error snackbar about nothing.
            val (vm, pinnedRepo, _) = buildVm(listOf(following), session = MutableStateFlow(SessionState.SignedOut))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(FeedHostEvent.Retry)
                advanceUntilIdle()
                expectNoEvents()
            }
            coVerify(exactly = 0) { pinnedRepo.refresh() }
        }

    @Test
    fun `nothing is shown or read while the session is still loading`() =
        runTest(mainDispatcher.dispatcher) {
            val session = MutableStateFlow<SessionState>(SessionState.Loading)
            val (vm, pinnedRepo, _) = buildVm(listOf(following, art), session = session)
            advanceUntilIdle()
            assertEquals(FeedHostStatus.Loading, vm.uiState.value.status)
            verify(exactly = 0) { pinnedRepo.observePinnedFeeds() }

            session.value = SIGNED_IN
            advanceUntilIdle()

            assertEquals(
                listOf(FOLLOWING_FEED_URI, art.uri),
                vm.uiState.value.feedChips
                    .map { it.uri },
            )
        }

    @Test
    fun `signing in keeps a guest on Discover while the account's feeds appear beside it`() =
        runTest(mainDispatcher.dispatcher) {
            // The account's persisted choice is Art, which would otherwise pull
            // the pager off the feed the reader was in the middle of.
            val session = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val (vm, _, _) = buildVm(listOf(following, bskyDiscover, art), persisted = art.uri, session = session)
            advanceUntilIdle()

            session.value = SIGNED_IN
            advanceUntilIdle()

            assertEquals(
                listOf(FOLLOWING_FEED_URI, DISCOVER_FEED_URI, art.uri),
                vm.uiState.value.feedChips
                    .map { it.uri },
            )
            assertEquals(DISCOVER_FEED_URI, vm.uiState.value.selectedFeedUri)
        }

    @Test
    fun `a guest is flagged for the chip row's sign-in action, and not once signed in`() =
        runTest(mainDispatcher.dispatcher) {
            val session = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val (vm, _, _) = buildVm(listOf(following), session = session)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isGuest)

            session.value = SIGNED_IN
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isGuest)
        }

    @Test
    fun `a signed-in reader is never flagged as a guest`() =
        runTest(mainDispatcher.dispatcher) {
            val (vm, _, _) = buildVm(listOf(following))
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isGuest)
        }

    // ---------- the session-ended notice ----------

    @Test
    fun `a session that ended on its own shows the notice until it is dismissed`() =
        runTest(mainDispatcher.dispatcher) {
            val notice = SessionEndNotice()
            notice.onSessionEnded()
            val (vm, _, _) = buildVm(listOf(following), session = MutableStateFlow(SessionState.SignedOut), notice = notice)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.showSessionEnded)

            vm.handleEvent(FeedHostEvent.DismissSessionEnded)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.showSessionEnded)
            assertFalse(notice.pending.value)
        }

    @Test
    fun `a deliberate sign-out shows no notice`() =
        runTest(mainDispatcher.dispatcher) {
            val notice = SessionEndNotice()
            notice.onSignOutRequested()
            notice.onSessionEnded()
            val (vm, _, _) = buildVm(listOf(following), session = MutableStateFlow(SessionState.SignedOut), notice = notice)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.showSessionEnded)
        }

    private fun sessionOf(state: MutableStateFlow<SessionState>): SessionStateProvider =
        object : SessionStateProvider {
            override val state = state

            override suspend fun refresh() = Unit
        }

    private companion object {
        val SIGNED_IN = SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer")
    }
}
