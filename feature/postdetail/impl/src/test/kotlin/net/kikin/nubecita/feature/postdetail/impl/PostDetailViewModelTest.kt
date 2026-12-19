package net.kikin.nubecita.feature.postdetail.impl

import app.cash.turbine.test
import io.github.kikin81.atproto.runtime.XrpcError
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.actors.MuteRepository
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.postinteractions.InteractionEffect
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ThreadItem
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.FocusFollowState
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.search.api.Hashtag
import net.kikin.nubecita.feature.settings.api.ContentFilters
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PostDetailViewModelTest {
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    @Test
    fun `follow toggle is hidden while the thread shows from cache`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeRepo(producer = { kotlinx.coroutines.awaitCancellation() }, cached = focusBy())
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(FocusFollowState.Hidden, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `follow toggle shows Follow for an author the viewer does not follow`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))))
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(FocusFollowState.NotFollowing, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `follow toggle is hidden for an already-followed author, an own post, and a blocked author`() =
        runTest(mainDispatcher.dispatcher) {
            for (items in listOf(focusBy(followUri = "at://f"), focusBy(isOwnPost = true), focusBy(blocked = true))) {
                val vm = newVm(FakeRepo(results = listOf(Result.success(items))))
                vm.handleEvent(PostDetailEvent.Load)
                advanceUntilIdle()
                assertEquals(FocusFollowState.Hidden, vm.uiState.value.focusFollow.state)
            }
        }

    @Test
    fun `tapping Follow flips optimistically, then stores the follow uri`() =
        runTest(mainDispatcher.dispatcher) {
            val follows = FakeFollowRepository().apply { gate = kotlinx.coroutines.CompletableDeferred() }
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))), followRepository = follows)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()
            assertEquals(FocusFollowState.Following, vm.uiState.value.focusFollow.state)
            assertTrue(vm.uiState.value.focusFollow.isPending)

            follows.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("did:plc:author"), follows.followed)
            assertEquals("at://did:plc:me/app.bsky.graph.follow/new", vm.uiState.value.focusFollow.followUri)
            assertEquals(false, vm.uiState.value.focusFollow.isPending)
        }

    @Test
    fun `a guest's Follow asks for sign-in for the author and writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            val follows = FakeFollowRepository()
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))), followRepository = follows, session = SessionState.SignedOut)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.FocusFollowTapped)
                advanceUntilIdle()
                assertEquals(PostDetailEffect.RequireSignIn(PendingAction.Follow("did:plc:author"), SignInTrigger.Follow), awaitItem())
            }
            assertTrue(follows.followed.isEmpty())
            assertEquals(FocusFollowState.NotFollowing, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `a guest's mute from a post menu goes to the handler, not the mute repository`() =
        runTest(mainDispatcher.dispatcher) {
            val muteRepo = FakeMuteRepository()
            val handler = FakePostInteractionHandler().apply { guest = true }
            val focusPost = samplePost("at://focus", authorDid = "did:plc:alice")
            val repo = FakeRepo(results = listOf(Result.success(persistentListOf<ThreadItem>(ThreadItem.Focus(focusPost)))))
            val vm = newVm(repo, handler = handler, muteRepository = muteRepo, session = SessionState.SignedOut)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOverflowAction(post = focusPost, action = PostOverflowAction.MuteAuthor))
            advanceUntilIdle()

            assertEquals(listOf(PostOverflowAction.MuteAuthor), handler.overflowActions)
            assertTrue(muteRepo.muteActorCalls.isEmpty())
        }

    @Test
    fun `a failed follow rolls back and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val follows = FakeFollowRepository(followResult = Result.failure(java.io.IOException("offline")))
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))), followRepository = follows)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.FocusFollowTapped)
                advanceUntilIdle()
                assertTrue(awaitItem() is PostDetailEffect.ShowError)
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(FocusFollowState.NotFollowing, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `a tap while a follow is pending is ignored`() =
        runTest(mainDispatcher.dispatcher) {
            val follows = FakeFollowRepository().apply { gate = kotlinx.coroutines.CompletableDeferred() }
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))), followRepository = follows)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()

            assertEquals(1, follows.followed.size)
            assertTrue(follows.unfollowed.isEmpty())
        }

    @Test
    fun `tapping Following unfollows`() =
        runTest(mainDispatcher.dispatcher) {
            val follows = FakeFollowRepository()
            val vm = newVm(FakeRepo(results = listOf(Result.success(focusBy()))), followRepository = follows)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()

            assertEquals(listOf("at://did:plc:me/app.bsky.graph.follow/new"), follows.unfollowed)
            assertEquals(FocusFollowState.NotFollowing, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `after an in-session follow a refresh keeps the toggle visible as Following`() =
        runTest(mainDispatcher.dispatcher) {
            val vm =
                newVm(
                    FakeRepo(
                        results =
                            listOf(
                                Result.success(focusBy()),
                                Result.success(focusBy(followUri = "at://did:plc:me/app.bsky.graph.follow/new")),
                            ),
                    ),
                )
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.FocusFollowTapped)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            assertEquals(FocusFollowState.Following, vm.uiState.value.focusFollow.state)
        }

    @Test
    fun `Load renders the cached thread, then replaces it with the fresh one`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus", text = "cached")))
            val fresh = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus", text = "fresh")))
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val repo =
                FakeRepo(
                    producer = {
                        gate.await()
                        Result.success(fresh)
                    },
                    cached = cached,
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(cached, vm.uiState.value.items, "cached thread MUST render while the fetch is in flight")
            assertTrue(vm.uiState.value.isShowingCache)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(fresh, vm.uiState.value.items)
            assertEquals(false, vm.uiState.value.isShowingCache)
            assertEquals(PostDetailLoadStatus.Idle, vm.uiState.value.loadStatus)
        }

    @Test
    fun `a transient failure after a cached thread keeps it and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo = FakeRepo(results = listOf(Result.failure(java.io.IOException("offline"))), cached = cached)
            val vm = newVm(repo)

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.Load)
                advanceUntilIdle()
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.ShowError, "expected ShowError, got $effect")
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(cached, vm.uiState.value.items)
            assertEquals(PostDetailLoadStatus.Idle, vm.uiState.value.loadStatus)
        }

    @Test
    fun `a NotFound failure after a cached thread shows the NotFound state`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.failure(
                                io.github.kikin81.atproto.runtime
                                    .XrpcError("NotFound", "Post not found", 400),
                            ),
                        ),
                    cached = cached,
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(PostDetailLoadStatus.InitialError(PostDetailError.NotFound), vm.uiState.value.loadStatus)
            assertTrue(
                vm.uiState.value.items
                    .isEmpty(),
                "a gone thread MUST NOT stay up from cache",
            )
        }

    @Test
    fun `a refresh that finds a cached thread's post gone clears it and shows NotFound`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.failure(java.io.IOException("offline")),
                            Result.failure(
                                io.github.kikin81.atproto.runtime
                                    .XrpcError("NotFound", "Post not found", 400),
                            ),
                        ),
                    cached = cached,
                )
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.items
                    .isEmpty(),
                "a deleted post MUST NOT stay readable from cache",
            )
            assertEquals(PostDetailLoadStatus.InitialError(PostDetailError.NotFound), vm.uiState.value.loadStatus)
        }

    @Test
    fun `a successful refresh after a cached thread clears isShowingCache`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results = listOf(Result.failure(java.io.IOException("offline")), Result.success(cached)),
                    cached = cached,
                )
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            assertEquals(false, vm.uiState.value.isShowingCache)
        }

    @Test
    fun `a focus-only cache renders the focus alone`() =
        runTest(mainDispatcher.dispatcher) {
            val focusOnly = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo = FakeRepo(producer = { kotlinx.coroutines.awaitCancellation() }, cached = focusOnly)
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(focusOnly, vm.uiState.value.items)
        }

    @Test
    fun `initial Load success populates items and returns to Idle`() =
        runTest(mainDispatcher.dispatcher) {
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(items, state.items)
            assertEquals(PostDetailLoadStatus.Idle, state.loadStatus)
            assertEquals(listOf("at://focus"), repo.invocations)
        }

    @Test
    fun `initial Load success with empty thread surfaces InitialError(NotFound)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeRepo(results = listOf(Result.success(persistentListOf())))
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            assertEquals(PostDetailError.NotFound, (status as PostDetailLoadStatus.InitialError).error)
        }

    @Test
    fun `IOException maps to InitialError(Network)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeRepo(results = listOf(Result.failure(IOException("network down"))))
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            assertEquals(PostDetailError.Network, (status as PostDetailLoadStatus.InitialError).error)
        }

    @Test
    fun `NoSessionException maps to InitialError(Unauthenticated)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeRepo(results = listOf(Result.failure(NoSessionException())))
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            assertEquals(PostDetailError.Unauthenticated, (status as PostDetailLoadStatus.InitialError).error)
        }

    @Test
    fun `XrpcError with errorName=NotFound maps to InitialError(NotFound)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeRepo(
                    results = listOf(Result.failure(XrpcError.Unknown(name = "NotFound", message = null, status = 400))),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            assertEquals(PostDetailError.NotFound, (status as PostDetailLoadStatus.InitialError).error)
        }

    @Test
    fun `XrpcError with status=404 maps to InitialError(NotFound)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeRepo(
                    results = listOf(Result.failure(XrpcError.Unknown(name = "Other", message = null, status = 404))),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            assertEquals(PostDetailError.NotFound, (status as PostDetailLoadStatus.InitialError).error)
        }

    @Test
    fun `unknown XrpcError maps to InitialError(Unknown) carrying errorName`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeRepo(
                    results = listOf(Result.failure(XrpcError.Unknown(name = "ServerError", message = null, status = 500))),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val status = vm.uiState.value.loadStatus
            assertTrue(status is PostDetailLoadStatus.InitialError)
            val error = (status as PostDetailLoadStatus.InitialError).error
            assertTrue(error is PostDetailError.Unknown)
            assertEquals("ServerError", (error as PostDetailError.Unknown).cause)
        }

    @Test
    fun `Retry after InitialError re-runs the initial load`() =
        runTest(mainDispatcher.dispatcher) {
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.failure(IOException("transient")),
                            Result.success(items),
                        ),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.loadStatus is PostDetailLoadStatus.InitialError)

            vm.handleEvent(PostDetailEvent.Retry)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(items, state.items)
            assertEquals(PostDetailLoadStatus.Idle, state.loadStatus)
            assertEquals(2, repo.invocations.size)
        }

    @Test
    fun `Refresh success replaces items`() =
        runTest(mainDispatcher.dispatcher) {
            val firstItems = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus", text = "v1")))
            val refreshedItems =
                persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus", text = "v2")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.success(firstItems),
                            Result.success(refreshedItems),
                        ),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(refreshedItems, state.items)
            assertEquals(PostDetailLoadStatus.Idle, state.loadStatus)
        }

    @Test
    fun `Refresh failure preserves items and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val firstItems = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.success(firstItems),
                            Result.failure(IOException("refresh failed")),
                        ),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.Refresh)
                advanceUntilIdle()
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.ShowError)
                assertEquals(PostDetailError.Network, (effect as PostDetailEffect.ShowError).error)
            }

            val state = vm.uiState.value
            assertEquals(firstItems, state.items)
            assertEquals(PostDetailLoadStatus.Idle, state.loadStatus)
        }

    @Test
    fun `Refresh with empty result preserves prior items`() =
        runTest(mainDispatcher.dispatcher) {
            val firstItems = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo =
                FakeRepo(
                    results =
                        listOf(
                            Result.success(firstItems),
                            Result.success(persistentListOf()),
                        ),
                )
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            val state = vm.uiState.value
            // Empty refresh response keeps the prior items and stays Idle
            // — better than wiping the screen mid-read.
            assertEquals(firstItems, state.items)
            assertEquals(PostDetailLoadStatus.Idle, state.loadStatus)
        }

    @Test
    fun `Load while InitialLoading is idempotent (no second repo call)`() =
        runTest(mainDispatcher.dispatcher) {
            val deferred = CompletableDeferred<Result<ImmutableList<ThreadItem>>>()
            val repo = FakeRepo(producer = { deferred.await() })
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            // Don't yet complete the deferred; while it's pending the second
            // Load must be a no-op.
            vm.handleEvent(PostDetailEvent.Load)
            vm.handleEvent(PostDetailEvent.Load)

            deferred.complete(
                Result.success(persistentListOf(ThreadItem.Focus(samplePost("at://focus")))),
            )
            advanceUntilIdle()

            assertEquals(1, repo.invocations.size)
        }

    @Test
    fun `Refresh while InitialLoading is a no-op`() =
        runTest(mainDispatcher.dispatcher) {
            val deferred = CompletableDeferred<Result<ImmutableList<ThreadItem>>>()
            val repo = FakeRepo(producer = { deferred.await() })
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            // VM is now in InitialLoading; Refresh must be dropped.
            vm.handleEvent(PostDetailEvent.Refresh)

            deferred.complete(
                Result.success(persistentListOf(ThreadItem.Focus(samplePost("at://focus")))),
            )
            advanceUntilIdle()

            assertEquals(1, repo.invocations.size)
        }

    @Test
    fun `OnPostTapped emits NavigateToPost with the URI`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnPostTapped("at://target"))

                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToPost)
                assertEquals("at://target", (effect as PostDetailEffect.NavigateToPost).postUri)
            }
        }

    @Test
    fun `OnAuthorTapped emits NavigateToAuthor with the DID`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnAuthorTapped("did:plc:alice"))

                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToAuthor)
                assertEquals("did:plc:alice", (effect as PostDetailEffect.NavigateToAuthor).authorDid)
            }
        }

    @Test
    fun `TagTapped emits NavigateTo the Hashtag route with the author`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.TagTapped("Kotlin", "alice.bsky.social"))

                assertEquals(PostDetailEffect.NavigateTo(Hashtag("Kotlin", "alice.bsky.social")), awaitItem())
            }
        }

    @Test
    fun `OnContentFiltersTapped emits NavigateTo the Content filters settings route`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnContentFiltersTapped)

                assertEquals(PostDetailEffect.NavigateTo(ContentFilters), awaitItem())
            }
        }

    @Test
    fun `changing content filters re-fetches the thread so media covers follow the new prefs`() =
        runTest(mainDispatcher.dispatcher) {
            val prefs = MutableStateFlow(ModerationPrefs.DEFAULT)
            val repo =
                OrderedRepo(ordered = listOf(Result.success(orderedThread()), Result.success(orderedThread())))
            val vm = newVm(repo, moderationPrefs = prefs)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            assertEquals(1, repo.orderedCalls)

            prefs.value = ModerationPrefs.DEFAULT.copy(adultContentEnabled = true)
            advanceUntilIdle()

            assertEquals(2, repo.orderedCalls)
            assertEquals(PostDetailLoadStatus.Idle, vm.uiState.value.loadStatus)
        }

    @Test
    fun `signing in re-reads the thread and keeps it on screen until the new one arrives`() =
        runTest(mainDispatcher.dispatcher) {
            val session = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val reread = CompletableDeferred<Result<ImmutableList<ThreadItem>>>()
            val asAccount = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())))
            val gated =
                object : PostThreadRepository by repo {
                    override suspend fun getOrderedThread(uri: String): Result<ImmutableList<ThreadItem>> = if (repo.orderedCalls == 0) repo.getOrderedThread(uri) else reread.await()
                }
            val vm = newVm(gated, sessionState = session)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            session.value = SessionState.SignedIn(handle = "me.test", did = "did:plc:me")
            advanceUntilIdle()
            assertEquals(orderedThread().map { it.key }, vm.rowKeys())

            reread.complete(Result.success(asAccount))
            advanceUntilIdle()
            assertEquals(asAccount.map { it.key }, vm.rowKeys())
            assertEquals(PostDetailLoadStatus.Idle, vm.uiState.value.loadStatus)
        }

    @Test
    fun `the current content filters at creation do not trigger a re-fetch`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())))
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(1, repo.orderedCalls)
        }

    @Test
    fun `OnQuotedPostTapped emits NavigateToPost with the quoted post's URI`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnQuotedPostTapped("at://quoted-target"))

                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToPost)
                assertEquals("at://quoted-target", (effect as PostDetailEffect.NavigateToPost).postUri)
            }
        }

    @Test
    fun `tapping the same focus URI emits NavigateToPost (no special-case)`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo(), focusUri = "at://focus")

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnPostTapped("at://focus"))
                val effect = awaitItem()
                // VM doesn't dedupe — re-entering the same focus is harmless
                // (the new NavEntry's state holder picks up at the same scroll
                // position) and keeping it dumb keeps the contract small.
                assertTrue(effect is PostDetailEffect.NavigateToPost)
                assertEquals("at://focus", (effect as PostDetailEffect.NavigateToPost).postUri)
            }
        }

    @Test
    fun `OnReplyClicked emits NavigateToComposer with the focus post's canonical URI, not the route URI`() =
        runTest(mainDispatcher.dispatcher) {
            // Deep links open post-detail with a handle-based route URI
            // (PostDeepLinkKey.toPostDetailRoute), while the appview returns the
            // canonical DID-based URI as the focus post's id. The reply target
            // must be the canonical id so the composer's reply-ref resolution
            // doesn't choke on a handle URI — assert the two differ and we emit
            // the canonical one.
            val canonicalUri = "at://did:plc:abcdefghijklmnopqrstuvwx/app.bsky.feed.post/3lkb"
            val routeUri = "at://alice.bsky.social/app.bsky.feed.post/3lkb"
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost(canonicalUri)))
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, focusUri = routeUri)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnReplyClicked)
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToComposer)
                assertEquals(canonicalUri, (effect as PostDetailEffect.NavigateToComposer).parentPostUri)
            }
        }

    @Test
    fun `OnReplyClicked while no Focus is loaded is a no-op`() =
        runTest(mainDispatcher.dispatcher) {
            // VM is in default Idle state with no items — the FAB should
            // still be visible (it lives in Scaffold's slot regardless of
            // load status), but tapping it before a Focus resolves is a
            // silent drop, not an arbitrary effect.
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnReplyClicked)
                expectNoEvents()
            }
        }

    @Test
    fun `OnReplyClicked on a reply-gated focus is a no-op`() =
        runTest(mainDispatcher.dispatcher) {
            // Focus post's threadgate disallows this viewer (canViewerReply
            // = false). The FAB is hidden, but defend the handler too: a
            // gated reply must never open the composer.
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(samplePost("at://focus", canViewerReply = false)),
                )
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, focusUri = "at://focus")

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnReplyClicked)
                expectNoEvents()
            }
        }

    @Test
    fun `showReplyFab tracks the focus post's canViewerReply`() =
        runTest(mainDispatcher.dispatcher) {
            // Allowed focus → FAB shows.
            val allowed =
                persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val allowedVm = newVm(FakeRepo(results = listOf(Result.success(allowed))), focusUri = "at://focus")
            allowedVm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            assertTrue(allowedVm.uiState.value.showReplyFab)

            // Reply-gated focus → FAB hidden.
            val gated =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(samplePost("at://focus", canViewerReply = false)),
                )
            val gatedVm = newVm(FakeRepo(results = listOf(Result.success(gated))), focusUri = "at://focus")
            gatedVm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            assertFalse(gatedVm.uiState.value.showReplyFab)

            // No focus resolved yet → FAB hidden.
            assertFalse(newVm(FakeRepo()).uiState.value.showReplyFab)
        }

    @Test
    fun `OnPostImageClicked emits NavigateToMediaViewer with the tapped post's URI`() =
        runTest(mainDispatcher.dispatcher) {
            // The screen supplies the tapped post's canonical (DID-based) id —
            // item.post.id from the loaded thread — for ancestor / focus / reply
            // alike, so the media viewer's getPost always resolves (a handle-based
            // route.postUri would 404). The VM forwards that URI verbatim.
            val ancestorUri = "at://did:plc:abcdefghijklmnopqrstuvwx/app.bsky.feed.post/anc"
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnPostImageClicked(postUri = ancestorUri, imageIndex = 2))
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToMediaViewer)
                val nav = effect as PostDetailEffect.NavigateToMediaViewer
                assertEquals(ancestorUri, nav.postUri)
                assertEquals(2, nav.imageIndex)
            }
        }

    @Test
    fun `OnQuotedImageClicked emits NavigateToMediaViewer with the quoted post's URI`() =
        runTest(mainDispatcher.dispatcher) {
            // A tap on a quoted post's own image opens the media viewer for the
            // QUOTED post (not the quoted-post detail — that's OnQuotedPostTapped).
            val quotedUri = "at://did:plc:zzzzzzzzzzzzzzzzzzzzzzzz/app.bsky.feed.post/quo"
            val vm = newVm(FakeRepo())

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnQuotedImageClicked(quotedPostUri = quotedUri, imageIndex = 1))
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.NavigateToMediaViewer)
                val nav = effect as PostDetailEffect.NavigateToMediaViewer
                assertEquals(quotedUri, nav.postUri)
                assertEquals(1, nav.imageIndex)
            }
        }

    @Test
    fun `OnVideoTapped emits NavigateToVideoPlayer with the tapped URI`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(FakeRepo())

            vm.effects.test {
                // Per-PostCard videoEmbedSlot dispatches with the URI of
                // the post whose embed carries the video (or, when the
                // tap lands inside a quoted-record video, the quoted
                // post's URI). The VM forwards it verbatim.
                vm.handleEvent(PostDetailEvent.OnVideoTapped(postUri = "at://video"))
                val effect = awaitItem()
                assertEquals(
                    PostDetailEffect.NavigateToVideoPlayer(postUri = "at://video"),
                    effect,
                )
            }
        }

    // ---------- overflow-menu delegation tests ----------

    @Test
    fun `OnOverflowAction emits ShowComingSoon on interactionEffects for stubbed variants`() =
        // Block graduated to real in PR4 (block→real). The four remaining coming-soon
        // variants (UnblockAuthor/MuteThread/UnmuteThread/CopyPostText) delegate to the
        // handler which emits InteractionEffect.ShowComingSoon on interactionEffects.
        // ReportPost/BlockAuthor now emit navigate effects (covered by separate tests).
        // MuteAuthor/UnmuteAuthor are intercepted by the VM's onOverflowAction override.
        runTest(mainDispatcher.dispatcher) {
            val handler = FakePostInteractionHandler()
            val vm = newVm(FakeRepo(), handler = handler)
            val post = samplePost("at://post-overflow")
            val stubbedVariants =
                listOf(
                    net.kikin.nubecita.designsystem.component.PostOverflowAction.UnblockAuthor,
                    net.kikin.nubecita.designsystem.component.PostOverflowAction.MuteThread,
                    net.kikin.nubecita.designsystem.component.PostOverflowAction.UnmuteThread,
                    net.kikin.nubecita.designsystem.component.PostOverflowAction.CopyPostText,
                )

            vm.interactionEffects.test {
                for (action in stubbedVariants) {
                    vm.handleEvent(PostDetailEvent.OnOverflowAction(post = post, action = action))
                    assertEquals(
                        InteractionEffect.ShowComingSoon(action),
                        awaitItem(),
                    )
                }
            }
        }

    @Test
    fun `OnOverflowAction(BlockAuthor) emits NavigateToBlock on interactionEffects`() =
        // Block→real in PR4: BlockAuthor delegates to the handler which emits
        // NavigateToBlock (real Block dialog), not ShowComingSoon.
        runTest(mainDispatcher.dispatcher) {
            val handler = FakePostInteractionHandler()
            val vm = newVm(FakeRepo(), handler = handler)
            val authorDid = "did:plc:blockme"
            val authorHandle = "blockme.bsky.social"
            val post = samplePost("at://did:plc:fake/app.bsky.feed.post/blk1", authorDid = authorDid, handle = authorHandle)

            vm.interactionEffects.test {
                vm.handleEvent(
                    PostDetailEvent.OnOverflowAction(
                        post = post,
                        action = net.kikin.nubecita.designsystem.component.PostOverflowAction.BlockAuthor,
                    ),
                )
                val effect = awaitItem()
                assertEquals(
                    InteractionEffect.NavigateToBlock(did = authorDid, handle = authorHandle),
                    effect,
                )
            }
        }

    @Test
    fun `OnOverflowAction(ReportPost) emits NavigateToReport on interactionEffects`() =
        // ReportPost delegates to the handler → InteractionEffect.NavigateToReport on
        // vm.interactionEffects. The screen's rememberPostInteractions then constructs
        // Report.forPost(post) and pushes it onto MainShell's inner back stack.
        runTest(mainDispatcher.dispatcher) {
            val handler = FakePostInteractionHandler()
            val vm = newVm(FakeRepo(), handler = handler)
            val post =
                samplePost(
                    id = "at://did:plc:author/app.bsky.feed.post/rprt1",
                    cid = "bafyreitestreportcid",
                )

            vm.interactionEffects.test {
                vm.handleEvent(
                    PostDetailEvent.OnOverflowAction(
                        post = post,
                        action = net.kikin.nubecita.designsystem.component.PostOverflowAction.ReportPost,
                    ),
                )
                val effect = awaitItem()
                assertTrue(
                    effect is InteractionEffect.NavigateToReport,
                    "expected NavigateToReport, got $effect",
                )
                assertEquals(
                    post,
                    (effect as InteractionEffect.NavigateToReport).post,
                )
            }
        }

    // ---------- cache merge test ----------

    @Test
    fun `cache emission projects onto Focus and Reply thread items`() =
        // Pin: after a thread loads, emitting a cache snapshot updates the liked-state
        // and counts on Ancestor / Focus / Reply items atomically. This tests the VM's
        // own cache.state → items merge (NOT covered by DefaultPostInteractionHandlerTest,
        // which only tests the write side). Blocked / NotFound / Fold pass through unchanged.
        runTest(mainDispatcher.dispatcher) {
            val ancestorPost = samplePost("at://ancestor", cid = "cidAncestor")
            val focusPost = samplePost("at://focus", cid = "cidFocus")
            val replyPost = samplePost("at://reply", cid = "cidReply")
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Ancestor(ancestorPost),
                    ThreadItem.Focus(focusPost),
                    ThreadItem.Reply(replyPost, depth = 1),
                )
            val cache = FakePostInteractionsCache()
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, postInteractionsCache = cache)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            // Emit a cache snapshot: reply post is liked (count 5), focus post is reposted (count 10).
            cache.emit(
                persistentMapOf(
                    "at://reply" to
                        PostInteractionState(
                            viewerLikeUri = "at://did:plc:viewer/app.bsky.feed.like/1",
                            likeCount = 5,
                        ),
                    "at://focus" to
                        PostInteractionState(
                            viewerRepostUri = "at://did:plc:viewer/app.bsky.feed.repost/1",
                            repostCount = 10,
                        ),
                ),
            )
            advanceUntilIdle()

            val state = vm.uiState.value
            val ancestor = state.items.filterIsInstance<ThreadItem.Ancestor>().first()
            val focus = state.items.filterIsInstance<ThreadItem.Focus>().first()
            val reply = state.items.filterIsInstance<ThreadItem.Reply>().first()

            // Ancestor is not in the cache snapshot — its state should be unchanged.
            assertFalse(ancestor.post.viewer.isLikedByViewer, "ancestor post should be unchanged")

            // Reply is liked per the cache snapshot.
            assertTrue(reply.post.viewer.isLikedByViewer, "reply post should show as liked after cache emission")
            assertEquals(5, reply.post.stats.likeCount, "reply like count should reflect cache value")

            // Focus is reposted per the cache snapshot.
            assertTrue(focus.post.viewer.isRepostedByViewer, "focus post should show as reposted after cache emission")
            assertEquals(10, focus.post.stats.repostCount, "focus repost count should reflect cache value")
        }

    // ---------- tap-marker mirror test ----------

    @Test
    fun `handler tapMarkers are mirrored into PostDetailState`() =
        // Pin: when onLike/onRepost is called (delegated to the handler), the handler
        // updates tapMarkers synchronously; the VM's tapMarkers collector mirrors those
        // into lastLikeTapPostUri / lastRepostTapPostUri for the count ±1 animation.
        runTest(mainDispatcher.dispatcher) {
            val handler = FakePostInteractionHandler()
            val vm = newVm(FakeRepo(), handler = handler)
            val likePost = samplePost("at://like-me")
            val repostPost = samplePost("at://repost-me")

            assertNull(vm.uiState.value.lastLikeTapPostUri, "initially null")
            assertNull(vm.uiState.value.lastRepostTapPostUri, "initially null")

            vm.onLike(likePost)
            advanceUntilIdle()
            assertEquals("at://like-me", vm.uiState.value.lastLikeTapPostUri)

            vm.onRepost(repostPost)
            advanceUntilIdle()
            assertEquals("at://repost-me", vm.uiState.value.lastRepostTapPostUri)
        }

    @Test
    fun `handler bind is called with PostDetail surface on init`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = FakePostInteractionHandler()
            newVm(FakeRepo(), handler = handler)
            advanceUntilIdle()
            assertEquals(
                net.kikin.nubecita.core.analytics.PostSurface.PostDetail,
                handler.boundSurface,
            )
        }

    // ---------- oftc.5 mute/unmute tests ----------

    @Test
    fun `OnOverflowAction(MuteAuthor) flips isAuthorMutedByViewer=true on thread posts by that author and calls muteActor`() =
        // Pin (a): MuteAuthor resolves the author DID, optimistically flips
        // isAuthorMutedByViewer to true on every post by that author in the
        // thread, then calls muteRepository.muteActor(did). Unlike the feed
        // surface, posts are NOT removed — the thread view keeps the author's
        // posts visible but marked muted.
        runTest(mainDispatcher.dispatcher) {
            val authorDid = "did:plc:alice"
            val muteRepo = FakeMuteRepository()
            val focusPost = samplePost("at://focus", authorDid = authorDid)
            val replyPost = samplePost("at://reply", authorDid = authorDid)
            val otherPost = samplePost("at://other", authorDid = "did:plc:other")
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(focusPost),
                    ThreadItem.Reply(replyPost, depth = 1),
                    ThreadItem.Reply(otherPost, depth = 1),
                )
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, muteRepository = muteRepo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOverflowAction(post = focusPost, action = net.kikin.nubecita.designsystem.component.PostOverflowAction.MuteAuthor))
            advanceUntilIdle()

            val state = vm.uiState.value
            val focusItem = state.items.filterIsInstance<ThreadItem.Focus>().first()
            val replyItems = state.items.filterIsInstance<ThreadItem.Reply>()
            assertTrue(focusItem.post.viewer.isAuthorMutedByViewer, "focus post should be muted")
            assertTrue(
                replyItems
                    .first { it.post.id == "at://reply" }
                    .post.viewer.isAuthorMutedByViewer,
                "reply by alice should be muted",
            )
            assertFalse(
                replyItems
                    .first { it.post.id == "at://other" }
                    .post.viewer.isAuthorMutedByViewer,
                "reply by other author should not be muted",
            )

            assertEquals(1, muteRepo.muteActorCalls.size)
            assertEquals(authorDid, muteRepo.muteActorCalls.first())
        }

    @Test
    fun `OnOverflowAction(MuteAuthor) failure rolls back items and emits ShowError`() =
        // Pin (b): when muteActor returns failure, the optimistically-flipped
        // items are restored to their previous state and ShowError is emitted.
        runTest(mainDispatcher.dispatcher) {
            val authorDid = "did:plc:alice"
            val muteRepo =
                FakeMuteRepository().apply {
                    nextMuteResult = Result.failure(java.io.IOException("network error"))
                }
            val focusPost = samplePost("at://focus", authorDid = authorDid)
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(focusPost))
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, muteRepository = muteRepo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnOverflowAction(post = focusPost, action = net.kikin.nubecita.designsystem.component.PostOverflowAction.MuteAuthor))
                advanceUntilIdle()

                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.ShowError, "expected ShowError, got $effect")
                assertEquals(PostDetailError.Network, (effect as PostDetailEffect.ShowError).error)
            }

            val focusItem =
                vm.uiState.value.items
                    .filterIsInstance<ThreadItem.Focus>()
                    .first()
            assertFalse(focusItem.post.viewer.isAuthorMutedByViewer, "flag should be rolled back on failure")
        }

    @Test
    fun `OnOverflowAction(UnmuteAuthor) flips isAuthorMutedByViewer=false on thread posts by that author and calls unmuteActor`() =
        // Pin (c): UnmuteAuthor resolves the author DID, optimistically flips
        // isAuthorMutedByViewer to false on every post by that author in the
        // thread, then calls muteRepository.unmuteActor(did).
        runTest(mainDispatcher.dispatcher) {
            val authorDid = "did:plc:alice"
            val muteRepo = FakeMuteRepository()
            val focusPost = samplePost("at://focus", authorDid = authorDid, isAuthorMutedByViewer = true)
            val replyPost = samplePost("at://reply", authorDid = authorDid, isAuthorMutedByViewer = true)
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(focusPost),
                    ThreadItem.Reply(replyPost, depth = 1),
                )
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, muteRepository = muteRepo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOverflowAction(post = focusPost, action = net.kikin.nubecita.designsystem.component.PostOverflowAction.UnmuteAuthor))
            advanceUntilIdle()

            val state = vm.uiState.value
            val focusItem = state.items.filterIsInstance<ThreadItem.Focus>().first()
            val replyItem = state.items.filterIsInstance<ThreadItem.Reply>().first()
            assertFalse(focusItem.post.viewer.isAuthorMutedByViewer, "focus post mute flag should be false after unmute")
            assertFalse(replyItem.post.viewer.isAuthorMutedByViewer, "reply post mute flag should be false after unmute")

            assertEquals(1, muteRepo.unmuteActorCalls.size)
            assertEquals(authorDid, muteRepo.unmuteActorCalls.first())
        }

    /**
     * Deleting the FOCUS leaves this screen with nothing to render, so it
     * closes rather than showing a thread built around a hole.
     */
    @Test
    fun `deleting the focus post closes the screen`() =
        runTest {
            val cache = FakePostInteractionsCache()
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Ancestor(samplePost("at://ancestor")),
                    ThreadItem.Focus(samplePost("at://focus")),
                    ThreadItem.Reply(samplePost("at://reply"), depth = 1),
                )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), postInteractionsCache = cache)
            vm.handleEvent(PostDetailEvent.Load)
            runCurrent()

            vm.effects.test {
                cache.markDeleted("at://focus")
                runCurrent()

                assertEquals(PostDetailEffect.CloseAfterDelete, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    /**
     * Deleting a REPLY must not close the screen — popping would eject the
     * reader from a thread they are still reading. The reply is dropped and
     * everything else stays.
     */
    @Test
    fun `deleting a reply removes it without closing the screen`() =
        runTest {
            val cache = FakePostInteractionsCache()
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(samplePost("at://focus")),
                    ThreadItem.Reply(samplePost("at://reply"), depth = 1),
                )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), postInteractionsCache = cache)
            vm.handleEvent(PostDetailEvent.Load)
            runCurrent()

            cache.markDeleted("at://reply")
            runCurrent()

            val remaining = vm.uiState.value.items
            assertEquals(1, remaining.size, "the reply should be gone")
            assertEquals(true, remaining.single() is ThreadItem.Focus, "the focus must remain")
        }

    /**
     * The gap the collector alone cannot cover, and which my first version of
     * this slice shipped with.
     *
     * If the post was already deleted before this screen loaded — deleted from
     * the feed, then opened from a notification, say — `seed()` produces an
     * identical cache entry (deletion outranks wire data), so the StateFlow
     * does NOT emit and the collector never runs. Relying on it would render
     * the deleted focus post and leave the screen open.
     */
    @Test
    fun `loading a thread whose focus is already deleted closes the screen`() =
        runTest {
            val cache = FakePostInteractionsCache()
            cache.markDeleted("at://focus")
            val items =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(samplePost("at://focus")),
                    ThreadItem.Reply(samplePost("at://reply"), depth = 1),
                )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), postInteractionsCache = cache)

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.Load)
                runCurrent()

                assertEquals(PostDetailEffect.CloseAfterDelete, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    /** The same hole on the refresh path. */
    @Test
    fun `refreshing into an already-deleted focus closes the screen`() =
        runTest {
            val cache = FakePostInteractionsCache()
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val vm =
                newVm(
                    FakeRepo(results = listOf(Result.success(items), Result.success(items))),
                    postInteractionsCache = cache,
                )
            vm.handleEvent(PostDetailEvent.Load)
            runCurrent()
            cache.markDeleted("at://focus")

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.Refresh)
                runCurrent()

                assertEquals(PostDetailEffect.CloseAfterDelete, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnOverflowAction(UnmuteAuthor) failure rolls back items and emits ShowError`() =
        // Pin (d): when unmuteActor returns failure, items are restored to
        // their pre-optimistic state (isAuthorMutedByViewer back to true)
        // and ShowError is emitted.
        runTest(mainDispatcher.dispatcher) {
            val authorDid = "did:plc:alice"
            val muteRepo =
                FakeMuteRepository().apply {
                    nextUnmuteResult = Result.failure(java.io.IOException("network error"))
                }
            val focusPost = samplePost("at://focus", authorDid = authorDid, isAuthorMutedByViewer = true)
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(focusPost))
            val repo = FakeRepo(results = listOf(Result.success(items)))
            val vm = newVm(repo, muteRepository = muteRepo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnOverflowAction(post = focusPost, action = net.kikin.nubecita.designsystem.component.PostOverflowAction.UnmuteAuthor))
                advanceUntilIdle()

                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.ShowError, "expected ShowError, got $effect")
                assertEquals(PostDetailError.Network, (effect as PostDetailEffect.ShowError).error)
            }

            val focusItem =
                vm.uiState.value.items
                    .filterIsInstance<ThreadItem.Focus>()
                    .first()
            assertTrue(focusItem.post.viewer.isAuthorMutedByViewer, "flag should be rolled back to true on unmute failure")
        }

    @Test
    fun `outgoing replies to the focus or a reply show, but not replies to ancestors or loaded ones`() =
        runTest(mainDispatcher.dispatcher) {
            val items =
                persistentListOf(
                    ThreadItem.Ancestor(samplePost("at://ancestor")),
                    ThreadItem.Focus(samplePost("at://focus")),
                    ThreadItem.Reply(samplePost("at://reply"), depth = 1),
                )
            val store = FakeOutgoingPostStore()
            store.set(
                outgoingReply("to-focus", replyToUri = "at://focus"),
                outgoingReply("to-reply", replyToUri = "at://reply"),
                outgoingReply("to-ancestor", replyToUri = "at://ancestor"),
                outgoingReply("loaded", replyToUri = "at://focus", postId = "at://reply"),
            )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), outgoingPostStore = store)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val shown = vm.uiState.value.outgoingReplies
            assertEquals(listOf("to-focus", "to-reply"), shown.map { it.localId })
            assertEquals(listOf("at://focus", "at://reply"), shown.map { it.replyToUri })
        }

    @Test
    fun `outgoing chain shows under the focus at once`() =
        runTest(mainDispatcher.dispatcher) {
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val store = FakeOutgoingPostStore()
            // A thread of three sent as a reply to the focus: only A replies to a
            // post the loaded thread holds; B and C reply to the entry before them.
            store.set(
                outgoingReply("a", replyToUri = "at://focus", threadId = "chain", threadIndex = 0, threadSize = 3),
                outgoingReply("b", replyToUri = "local:a", threadId = "chain", threadIndex = 1, threadSize = 3),
                outgoingReply("c", replyToUri = "local:b", threadId = "chain", threadIndex = 2, threadSize = 3),
                outgoingReply("elsewhere", replyToUri = "at://ancestor"),
            )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), outgoingPostStore = store)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            val shown = vm.uiState.value.outgoingReplies
            assertEquals(listOf("a", "b", "c"), shown.map { it.localId })
            assertEquals(listOf("at://focus", "local:a", "local:b"), shown.map { it.replyToUri })
        }

    @Test
    fun `an outgoing chain whose first post is not shown stays hidden`() =
        runTest(mainDispatcher.dispatcher) {
            val items = persistentListOf<ThreadItem>(ThreadItem.Focus(samplePost("at://focus")))
            val store = FakeOutgoingPostStore()
            store.set(
                outgoingReply("b", replyToUri = "local:a"),
                outgoingReply("a", replyToUri = "at://ancestor"),
            )
            val vm = newVm(FakeRepo(results = listOf(Result.success(items))), outgoingPostStore = store)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            assertEquals(
                emptyList<String>(),
                vm.uiState.value.outgoingReplies
                    .map { it.localId },
            )
        }

    @Test
    fun `retry and discard in post detail go to the outgoing-post store`() =
        runTest(mainDispatcher.dispatcher) {
            val store = FakeOutgoingPostStore()
            val vm = newVm(FakeRepo(), outgoingPostStore = store)

            vm.handleEvent(PostDetailEvent.RetryOutgoing("a"))
            vm.handleEvent(PostDetailEvent.DiscardOutgoing("b"))

            assertEquals(listOf("a"), store.retried)
            assertEquals(listOf("b"), store.discarded)
        }

    // ---------- helpers ----------

    // ---------- the ordered thread read ----------

    private fun orderedThread(): ImmutableList<ThreadItem> =
        persistentListOf(
            ThreadItem.Focus(samplePost("at://focus")),
            ThreadItem.Reply(samplePost("at://r1"), depth = 1),
            ThreadItem.MoreReplies(postUri = "at://r1", count = 3, depth = 1),
            ThreadItem.OtherReplies,
        )

    private fun otherReplies(vararg ids: String): Result<ImmutableList<ThreadItem>> = Result.success(ids.map { ThreadItem.Reply(samplePost(it), depth = 1) }.toImmutableList())

    private fun PostDetailViewModel.rowKeys(): List<String> = uiState.value.items.map { it.key }

    @Test
    fun `load and refresh read the ordered thread, never the older read`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread()), Result.success(orderedThread())))
            val vm = newVm(repo)

            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            assertEquals(2, repo.orderedCalls)
            assertEquals(orderedThread().map { it.key }, vm.rowKeys())
        }

    @Test
    fun `tapping a read-more row opens the post it names`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(OrderedRepo(ordered = listOf(Result.success(orderedThread()))))

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnMoreRepliesTapped(postUri = "at://r1"))
                assertEquals(PostDetailEffect.NavigateToPost("at://r1"), awaitItem())
                vm.handleEvent(PostDetailEvent.OnMoreParentsTapped(postUri = "at://top"))
                assertEquals(PostDetailEffect.NavigateToPost("at://top"), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `show more replies puts the loaded replies where the row was`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())), others = { otherReplies("at://o1", "at://o2") })
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
            advanceUntilIdle()

            assertEquals(listOf("focus:at://focus", "reply:at://r1", "morereplies:at://r1", "reply:at://o1", "reply:at://o2"), vm.rowKeys())
            assertEquals(false, vm.uiState.value.isLoadingOtherReplies)
            assertEquals(listOf("at://focus"), repo.otherCalls)
        }

    @Test
    fun `a left-out reply that is already on screen is not added twice`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())), others = { otherReplies("at://r1", "at://o1", "at://o1") })
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
            advanceUntilIdle()

            val keys = vm.rowKeys()
            assertEquals(listOf("focus:at://focus", "reply:at://r1", "morereplies:at://r1", "reply:at://o1"), keys)
            assertEquals(keys.size, keys.toSet().size)
        }

    @Test
    fun `a failed load of the left-out replies keeps the row and reports the error`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())), others = { Result.failure(java.io.IOException("offline")) })
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
                advanceUntilIdle()
                val effect = awaitItem()
                assertTrue(effect is PostDetailEffect.ShowError, "expected ShowError, got $effect")
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(orderedThread().map { it.key }, vm.rowKeys())
            assertEquals(false, vm.uiState.value.isLoadingOtherReplies)
        }

    @Test
    fun `the row shows as loading while the left-out replies are fetched, and a second tap asks once`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = OrderedRepo(ordered = listOf(Result.success(orderedThread())), others = { kotlinx.coroutines.awaitCancellation() })
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
            vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
            advanceUntilIdle()

            assertEquals(true, vm.uiState.value.isLoadingOtherReplies)
            assertEquals(1, repo.otherCalls.size)
        }

    @Test
    fun `a refresh brings the show-more-replies row back`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                OrderedRepo(
                    ordered = listOf(Result.success(orderedThread()), Result.success(orderedThread())),
                    others = { otherReplies("at://o1") },
                )
            val vm = newVm(repo)
            vm.handleEvent(PostDetailEvent.Load)
            advanceUntilIdle()
            vm.handleEvent(PostDetailEvent.OnOtherRepliesTapped)
            advanceUntilIdle()

            vm.handleEvent(PostDetailEvent.Refresh)
            advanceUntilIdle()

            assertEquals(orderedThread().map { it.key }, vm.rowKeys())
        }

    /** A repository whose ordered read is the only one that may be called. */
    private class OrderedRepo(
        ordered: List<Result<ImmutableList<ThreadItem>>>,
        private val others: suspend () -> Result<ImmutableList<ThreadItem>> = { error("unexpected getOtherReplies call") },
    ) : PostThreadRepository {
        private val queue = ArrayDeque(ordered)
        var orderedCalls = 0
        val otherCalls = mutableListOf<String>()

        override suspend fun getPostThread(uri: String): Result<ImmutableList<ThreadItem>> = error("post detail must not call the older getPostThread($uri)")

        override suspend fun getOrderedThread(uri: String): Result<ImmutableList<ThreadItem>> {
            orderedCalls += 1
            return queue.removeFirstOrNull() ?: error("unexpected getOrderedThread($uri) call")
        }

        override suspend fun getOtherReplies(uri: String): Result<ImmutableList<ThreadItem>> {
            otherCalls += uri
            return others()
        }
    }

    private fun newVm(
        repo: PostThreadRepository,
        focusUri: String = "at://focus",
        handler: FakePostInteractionHandler = FakePostInteractionHandler(),
        muteRepository: MuteRepository = FakeMuteRepository(),
        postInteractionsCache: PostInteractionsCache = FakePostInteractionsCache(),
        outgoingPostStore: OutgoingPostStore = FakeOutgoingPostStore(),
        followRepository: FollowRepository = FakeFollowRepository(),
        moderationPrefs: MutableStateFlow<ModerationPrefs> = MutableStateFlow(ModerationPrefs.DEFAULT),
        session: SessionState = SessionState.SignedIn(handle = "me.test", did = "did:plc:me"),
        sessionState: MutableStateFlow<SessionState> = MutableStateFlow(session),
    ): PostDetailViewModel =
        PostDetailViewModel(
            route = PostDetailRoute(postUri = focusUri),
            postThreadRepository = repo,
            postInteractionsCache = postInteractionsCache,
            handler = handler,
            muteRepository = muteRepository,
            outgoingPostStore = outgoingPostStore,
            followRepository = followRepository,
            moderationPreferences =
                mockk<ModerationPreferencesRepository> { every { prefs } returns moderationPrefs },
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state = sessionState

                    override suspend fun refresh() = Unit
                },
            // The ViewModel only exposes the store to the screen; nothing here
            // reads it, so a relaxed mock is the whole contract.
            translations = mockk(relaxed = true),
        )

    private fun outgoingReply(
        localId: String,
        replyToUri: String,
        postId: String = "local:$localId",
        threadId: String = "thread-$localId",
        threadIndex: Int = 0,
        threadSize: Int = 1,
    ): OutgoingPost =
        OutgoingPost(
            localId = localId,
            draft = PostDraft(text = "hi", attachments = emptyList(), replyTo = null, replyToUri = replyToUri),
            post = samplePost(postId),
            status = OutgoingPostStatus.Sending,
            threadId = threadId,
            threadIndex = threadIndex,
            threadSize = threadSize,
        )

    private fun samplePost(
        id: String,
        text: String = "sample text",
        cid: String = "bafyreifakefakefakefakefakefakefakefakefakefake",
        handle: String = "test.bsky.social",
        authorDid: String = "did:plc:test",
        canViewerReply: Boolean = true,
        isAuthorMutedByViewer: Boolean = false,
    ): PostUi =
        PostUi(
            id = id,
            cid = cid,
            author =
                AuthorUi(
                    did = authorDid,
                    handle = handle,
                    displayName = "Test",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2026-04-25T12:00:00Z"),
            text = text,
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(canViewerReply = canViewerReply, isAuthorMutedByViewer = isAuthorMutedByViewer),
            repostedBy = null,
        )

    private class FakeFollowRepository(
        var followResult: Result<String> = Result.success("at://did:plc:me/app.bsky.graph.follow/new"),
        var unfollowResult: Result<Unit> = Result.success(Unit),
    ) : FollowRepository {
        var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        val followed = mutableListOf<String>()
        val unfollowed = mutableListOf<String>()

        override suspend fun follow(subjectDid: String): Result<String> {
            followed += subjectDid
            gate?.await()
            return followResult
        }

        override suspend fun unfollow(followUri: String): Result<Unit> {
            unfollowed += followUri
            gate?.await()
            return unfollowResult
        }
    }

    private fun focusBy(
        followUri: String? = null,
        isOwnPost: Boolean = false,
        blocked: Boolean = false,
    ): ImmutableList<ThreadItem> {
        val base = samplePost("at://focus", authorDid = "did:plc:author")
        return persistentListOf(
            ThreadItem.Focus(
                base.copy(
                    author = base.author.copy(viewerFollowUri = followUri),
                    viewer = base.viewer.copy(isOwnPost = isOwnPost, isAuthorBlockedByViewer = blocked),
                ),
            ),
        )
    }

    private class FakeRepo(
        results: List<Result<ImmutableList<ThreadItem>>> = emptyList(),
        private val producer: (suspend (uri: String) -> Result<ImmutableList<ThreadItem>>)? = null,
        private val cached: ImmutableList<ThreadItem>? = null,
    ) : PostThreadRepository {
        override suspend fun cachedPostThread(uri: String): ImmutableList<ThreadItem>? = cached

        private val queue = ArrayDeque(results)
        val invocations = mutableListOf<String>()

        override suspend fun getPostThread(uri: String): Result<ImmutableList<ThreadItem>> {
            invocations += uri
            return producer?.invoke(uri)
                ?: queue.removeFirstOrNull()
                ?: error("FakeRepo got an unexpected getPostThread($uri) call")
        }
    }
}
