package net.kikin.nubecita.core.postinteractions.ui.comments

import app.cash.turbine.test
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.PostDraft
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PostCommentsViewModelTest {
    private val outgoingStore = FakeOutgoingPostStore()
    private val session =
        object : SessionStateProvider {
            override val state = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.test", did = "did:plc:me"))

            override suspend fun refresh() = Unit
        }

    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    @Test
    fun `initial state is Hidden and Idle`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val state = viewModel.uiState.value
            assertNull(state.postUri)
            assertEquals(PostCommentsDetent.Hidden, state.detent)
            assertEquals(PostCommentsStatus.Idle, state.status)
            assertTrue(state.comments.isEmpty())
            assertFalse(state.isVisible)
        }

    @Test
    fun `OpenComments with replies projects ThreadItem Reply into comments and seeds cache`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val focusPost = samplePost("at://focus", text = "Video Post")
            val reply1 = samplePost("at://reply1", text = "First reply!", likeCount = 5)
            val reply2 = samplePost("at://reply2", text = "Second reply!", likeCount = 10)

            val threadItems =
                persistentListOf<ThreadItem>(
                    ThreadItem.Focus(focusPost),
                    ThreadItem.Reply(post = reply1, depth = 1),
                    ThreadItem.Reply(post = reply2, depth = 2),
                )
            repo.nextResult = Result.success(threadItems)

            viewModel.handleEvent(
                PostCommentsEvent.OpenComments(
                    postUri = "at://focus",
                    initialDetent = PostCommentsDetent.PartiallyExpanded,
                ),
            )
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals("at://focus", state.postUri)
            assertEquals(PostCommentsDetent.PartiallyExpanded, state.detent)
            assertTrue(state.isVisible)
            assertFalse(state.isRefreshing)
            assertEquals(2, state.comments.size)

            val firstComment = state.comments[0]
            assertEquals("at://reply1", firstComment.id)
            assertEquals("First reply!", firstComment.text)
            assertEquals(5L, firstComment.likeCount)
            assertEquals(1, firstComment.depth)

            val secondComment = state.comments[1]
            assertEquals("at://reply2", secondComment.id)
            assertEquals("Second reply!", secondComment.text)
            assertEquals(10L, secondComment.likeCount)
            assertEquals(2, secondComment.depth)

            assertTrue(state.status is PostCommentsStatus.Loaded)
            assertEquals(listOf("at://focus"), repo.requestedUris)
            assertEquals(listOf(listOf(reply1, reply2)), cache.seededPosts)
        }

    @Test
    fun `OpenComments with zero replies transitions to Empty state`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val focusPost = samplePost("at://focus", text = "Video with no replies")
            repo.nextResult = Result.success(persistentListOf(ThreadItem.Focus(focusPost)))

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.comments.isEmpty())
            assertTrue(state.isEmpty)
            assertEquals(PostCommentsStatus.Empty, state.status)
        }

    @Test
    fun `OpenComments failure transitions to Error state when empty`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            repo.nextResult = Result.failure(IOException("Server error"))

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.isError)
            val error = state.status as PostCommentsStatus.Error
            assertEquals("Server error", error.message)
            assertTrue(state.comments.isEmpty())
        }

    @Test
    fun `SWR background revalidation preserves existing comments and reconciles updates`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val reply1 = samplePost("at://reply1", text = "Initial comment", likeCount = 1)
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = reply1, depth = 1),
                    ),
                )

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.comments.size)

            // Setup fresh background data with a new reply added
            val reply2 = samplePost("at://reply2", text = "Fresh comment", likeCount = 0)
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = reply1, depth = 1),
                        ThreadItem.Reply(post = reply2, depth = 1),
                    ),
                )

            // Re-open/refresh the same post
            viewModel.handleEvent(
                PostCommentsEvent.OpenComments(
                    postUri = "at://focus",
                    initialDetent = PostCommentsDetent.Expanded,
                ),
            )

            // While revalidating in background, comments remain visible
            assertTrue(viewModel.uiState.value.isRefreshing)
            assertEquals(1, viewModel.uiState.value.comments.size)

            advanceUntilIdle()

            val refreshedState = viewModel.uiState.value
            assertFalse(refreshedState.isRefreshing)
            assertEquals(2, refreshedState.comments.size)
            assertEquals(PostCommentsDetent.Expanded, refreshedState.detent)
            assertTrue(refreshedState.status is PostCommentsStatus.Loaded)
        }

    @Test
    fun `SWR background revalidation failure preserves comments and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val reply = samplePost("at://reply1", text = "Existing comment")
            repo.nextResult =
                Result.success(
                    persistentListOf(ThreadItem.Reply(post = reply, depth = 1)),
                )

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.comments.size)

            // Background fetch fails
            repo.nextResult = Result.failure(IOException("Network dropped"))

            viewModel.effects.test {
                viewModel.handleEvent(PostCommentsEvent.Refresh)
                advanceUntilIdle()

                val effect = awaitItem()
                assertTrue(effect is PostCommentsEffect.ShowError)
                assertEquals("Network dropped", (effect as PostCommentsEffect.ShowError).message)

                // Existing comments are still preserved
                val state = viewModel.uiState.value
                assertEquals(1, state.comments.size)
                assertFalse(state.isRefreshing)
                assertFalse(state.isError)
            }
        }

    @Test
    fun `DismissComments and SetDetent update detent state`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            viewModel.handleEvent(
                PostCommentsEvent.OpenComments(
                    postUri = "at://focus",
                    initialDetent = PostCommentsDetent.PartiallyExpanded,
                ),
            )
            assertEquals(PostCommentsDetent.PartiallyExpanded, viewModel.uiState.value.detent)

            viewModel.handleEvent(PostCommentsEvent.SetDetent(PostCommentsDetent.Expanded))
            assertEquals(PostCommentsDetent.Expanded, viewModel.uiState.value.detent)

            viewModel.handleEvent(PostCommentsEvent.DismissComments)
            assertEquals(PostCommentsDetent.Hidden, viewModel.uiState.value.detent)
            assertFalse(viewModel.uiState.value.isVisible)
        }

    @Test
    fun `LikeComment invokes cache toggleLike and surfaces error on failure`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val reply = samplePost("at://reply1", cid = "cid1", text = "Like me")
            repo.nextResult =
                Result.success(
                    persistentListOf(ThreadItem.Reply(post = reply, depth = 1)),
                )
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            viewModel.handleEvent(PostCommentsEvent.LikeComment("at://reply1"))
            advanceUntilIdle()

            assertEquals(listOf("at://reply1" to "cid1"), cache.toggleLikeCalls)

            // Failure test
            cache.nextToggleLikeResult = Result.failure(IOException("Like failed"))
            viewModel.effects.test {
                viewModel.handleEvent(PostCommentsEvent.LikeComment("at://reply1"))
                advanceUntilIdle()

                val effect = awaitItem()
                assertTrue(effect is PostCommentsEffect.ShowError)
                assertEquals("Like failed", (effect as PostCommentsEffect.ShowError).message)
            }
        }

    @Test
    fun `cache interactions state updates propagate to loaded comments`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val reply = samplePost("at://reply1", cid = "cid1", text = "Check like")
            repo.nextResult =
                Result.success(
                    persistentListOf(ThreadItem.Reply(post = reply, depth = 1)),
                )
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            assertFalse(
                viewModel.uiState.value.comments[0]
                    .isLiked,
            )
            assertEquals(
                0L,
                viewModel.uiState.value.comments[0]
                    .likeCount,
            )

            // Emit updated like state from cache
            cache.emit(
                persistentMapOf(
                    "at://reply1" to
                        PostInteractionState(
                            viewerLikeUri = "at://like/123",
                            likeCount = 1,
                        ),
                ),
            )
            advanceUntilIdle()

            val updatedComment = viewModel.uiState.value.comments[0]
            assertTrue(updatedComment.isLiked)
            assertEquals(1L, updatedComment.likeCount)
        }

    @Test
    fun `optimistic like toggle and undo update comment state in loaded thread`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val reply = samplePost("at://reply1", cid = "cid1", text = "Toggle and undo like", likeCount = 3, isLiked = false)
            repo.nextResult =
                Result.success(
                    persistentListOf(ThreadItem.Reply(post = reply, depth = 1)),
                )
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            // 1. Initial state
            assertFalse(
                viewModel.uiState.value.comments[0]
                    .isLiked,
            )
            assertEquals(
                3L,
                viewModel.uiState.value.comments[0]
                    .likeCount,
            )

            // 2. Viewer taps like
            viewModel.handleEvent(PostCommentsEvent.LikeComment("at://reply1"))
            advanceUntilIdle()
            assertEquals(listOf("at://reply1" to "cid1"), cache.toggleLikeCalls)

            // Cache emits optimistic liked state
            cache.emit(
                persistentMapOf(
                    "at://reply1" to
                        PostInteractionState(
                            viewerLikeUri = "at://like/new_uri",
                            likeCount = 4,
                        ),
                ),
            )
            advanceUntilIdle()

            val likedComment = viewModel.uiState.value.comments[0]
            assertTrue(likedComment.isLiked)
            assertEquals(4L, likedComment.likeCount)

            // 3. Viewer taps unlike (undo)
            viewModel.handleEvent(PostCommentsEvent.LikeComment("at://reply1"))
            advanceUntilIdle()
            assertEquals(listOf("at://reply1" to "cid1", "at://reply1" to "cid1"), cache.toggleLikeCalls)

            // Cache emits reverted (undo) state
            cache.emit(
                persistentMapOf(
                    "at://reply1" to
                        PostInteractionState(
                            viewerLikeUri = null,
                            likeCount = 3,
                        ),
                ),
            )
            advanceUntilIdle()

            val revertedComment = viewModel.uiState.value.comments[0]
            assertFalse(revertedComment.isLiked)
            assertEquals(3L, revertedComment.likeCount)
        }

    @Test
    fun `RetryLoad re-triggers fetch for current postUri`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            repo.nextResult = Result.failure(IOException("Initial failure"))
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.isError)

            val reply = samplePost("at://reply1", text = "Recovered comment")
            repo.nextResult =
                Result.success(
                    persistentListOf(ThreadItem.Reply(post = reply, depth = 1)),
                )

            viewModel.handleEvent(PostCommentsEvent.RetryLoad)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isError)
            assertEquals(1, viewModel.uiState.value.comments.size)
            assertEquals(listOf("at://focus", "at://focus"), repo.requestedUris)
        }

    @Test
    fun `a guest's comment like asks for sign-in and writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            session.state.value = SessionState.SignedOut
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = samplePost("at://reply1", cid = "cid1"), depth = 1),
                    ),
                )
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            viewModel.effects.test {
                viewModel.handleEvent(PostCommentsEvent.LikeComment("at://reply1"))
                advanceUntilIdle()
                assertEquals(PostCommentsEffect.RequireSignIn(PendingAction.Like("at://reply1", "cid1"), SignInTrigger.Like), awaitItem())
            }
            assertTrue(cache.toggleLikeCalls.isEmpty())
        }

    @Test
    fun `a guest's composer tap closes the sheet before the push`() =
        runTest(mainDispatcher.dispatcher) {
            session.state.value = SessionState.SignedOut
            val viewModel = PostCommentsViewModel(FakePostThreadRepository(), FakePostInteractionsCache(), outgoingStore, session)
            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            viewModel.effects.test {
                viewModel.handleEvent(PostCommentsEvent.OpenComposer)
                advanceUntilIdle()
                assertEquals(PostCommentsEffect.NavigateToComposer("at://focus", closeSheet = true), awaitItem())
            }
        }

    @Test
    fun `OpenComposer emits NavigateToComposer effect with current postUri`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()

            viewModel.effects.test {
                viewModel.handleEvent(PostCommentsEvent.OpenComposer)
                advanceUntilIdle()

                val effect = awaitItem()
                assertTrue(effect is PostCommentsEffect.NavigateToComposer)
                assertEquals("at://focus", (effect as PostCommentsEffect.NavigateToComposer).parentPostUri)
            }
        }

    @Test
    fun `a sent reply to the open thread reloads it and shows the new comment`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val initialReply = samplePost("at://reply1", text = "First comment")
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = initialReply, depth = 1),
                    ),
                )

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.comments.size)

            // Setup new reply submitted by user
            val newReply = samplePost("at://reply2", text = "Brand new user comment")
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = initialReply, depth = 1),
                        ThreadItem.Reply(post = newReply, depth = 1),
                    ),
                )

            outgoingStore.set(sentReply(replyToUri = "at://focus", uri = "at://reply2"))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isRefreshing)
            assertEquals(2, state.comments.size)
            assertEquals("at://reply2", state.comments[1].id)
            assertEquals("Brand new user comment", state.comments[1].text)
            assertEquals(listOf("at://focus", "at://focus"), repo.requestedUris)
        }

    @Test
    fun `a sent reply to another post does not reload the thread`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakePostThreadRepository()
            val cache = FakePostInteractionsCache()
            val viewModel = PostCommentsViewModel(repo, cache, outgoingStore, session)

            val initialReply = samplePost("at://reply1", text = "First comment")
            repo.nextResult =
                Result.success(
                    persistentListOf(
                        ThreadItem.Focus(samplePost("at://focus")),
                        ThreadItem.Reply(post = initialReply, depth = 1),
                    ),
                )

            viewModel.handleEvent(PostCommentsEvent.OpenComments("at://focus"))
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.comments.size)

            outgoingStore.set(sentReply(replyToUri = "at://other_parent", uri = "at://other_reply"))
            advanceUntilIdle()

            // Requested URIs remain only the initial one
            assertEquals(listOf("at://focus"), repo.requestedUris)
            assertEquals(1, viewModel.uiState.value.comments.size)
        }

    private fun sentReply(
        replyToUri: String,
        uri: String,
    ): OutgoingPost =
        OutgoingPost(
            localId = uri,
            draft = PostDraft(text = "hi", attachments = emptyList(), replyTo = null, replyToUri = replyToUri),
            post = samplePost(uri),
            status = OutgoingPostStatus.Sent(uri),
            threadId = uri,
            threadIndex = 0,
            threadSize = 1,
        )

    private fun samplePost(
        id: String,
        cid: String = "cid_$id",
        text: String = "Post text",
        likeCount: Int = 0,
        isLiked: Boolean = false,
    ): PostUi =
        PostUi(
            id = id,
            cid = cid,
            author =
                AuthorUi(
                    did = "did:plc:author",
                    handle = "author.bsky.social",
                    displayName = "Author",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2026-10-20T12:00:00Z"),
            text = text,
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(likeCount = likeCount),
            viewer =
                ViewerStateUi(
                    isLikedByViewer = isLiked,
                    likeUri = if (isLiked) "at://like" else null,
                ),
            repostedBy = null,
        )

    private class FakePostThreadRepository : PostThreadRepository {
        var nextResult: Result<ImmutableList<ThreadItem>> = Result.success(persistentListOf())
        val requestedUris = mutableListOf<String>()

        override suspend fun getPostThread(uri: String): Result<ImmutableList<ThreadItem>> {
            requestedUris += uri
            return nextResult
        }
    }

    private class FakePostInteractionsCache : PostInteractionsCache {
        private val _state = MutableStateFlow<PersistentMap<String, PostInteractionState>>(persistentMapOf())
        override val state: StateFlow<PersistentMap<String, PostInteractionState>> = _state.asStateFlow()

        val seededPosts = mutableListOf<List<PostUi>>()
        val toggleLikeCalls = mutableListOf<Pair<String, String>>()
        var nextToggleLikeResult: Result<Unit> = Result.success(Unit)

        override fun seed(posts: List<PostUi>) {
            seededPosts += posts
        }

        override suspend fun toggleLike(
            postUri: String,
            postCid: String,
        ): Result<Unit> {
            toggleLikeCalls += (postUri to postCid)
            return nextToggleLikeResult
        }

        override suspend fun toggleRepost(
            postUri: String,
            postCid: String,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun toggleBookmark(
            postUri: String,
            postCid: String,
        ): Result<Unit> = Result.success(Unit)

        override fun markDeleted(postUri: String) {}

        override fun clear() {}

        fun emit(map: PersistentMap<String, PostInteractionState>) {
            _state.value = map
        }
    }
}
