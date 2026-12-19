package net.kikin.nubecita.appfunctions

import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.XrpcError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.bookmarks.BookmarkRepository
import net.kikin.nubecita.core.bookmarks.BookmarksPage
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.DraftsPage
import net.kikin.nubecita.core.drafts.savedDraftFixture
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posts.PostNotFoundException
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ThreadItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

class NubecitaAppFunctionsTest {
    private val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.bsky.social", did = "did:plc:me"))
    private val sessionStateProvider =
        mockk<SessionStateProvider> {
            every { state } returns sessionState
            coEvery { refresh() } returns Unit
        }
    private val bookmarkRepository = mockk<BookmarkRepository>()
    private val postRepository = mockk<PostRepository>()
    private val postThreadRepository = mockk<PostThreadRepository>()
    private val draftRepository = mockk<DraftRepository>()

    private val functions =
        NubecitaAppFunctions(
            bookmarkRepository = bookmarkRepository,
            draftRepository = draftRepository,
            postRepository = postRepository,
            postThreadRepository = postThreadRepository,
            sessionStateProvider = sessionStateProvider,
        )

    private val didUri = "at://did:plc:alice/app.bsky.feed.post/3kxyz"
    private val handleUri = "at://alice.bsky.social/app.bsky.feed.post/3kxyz"
    private val webLink = "https://bsky.app/profile/alice.bsky.social/post/3kxyz"
    private val post =
        mockk<PostUi> {
            every { id } returns didUri
            every { cid } returns "bafyreialice"
        }
    private val strongRef = StrongRef(uri = AtUri(didUri), cid = Cid("bafyreialice"))

    // --- preparePost ---

    @Test
    fun preparePostWithDidBasedTargetsNeedsNoNetwork() =
        runTest {
            val didLink = "https://bsky.app/profile/did:plc:alice/post/3kxyz"

            val request = functions.preparePost(text = "hello", replyToPost = didLink, quotePost = didUri)

            assertEquals(PreparedPostRequest(text = "hello", replyToPostUri = didUri, quotePostUri = didUri), request)
            coVerify(exactly = 0) { postRepository.getPost(any()) }
            coVerify(exactly = 0) { postThreadRepository.getPostThread(any()) }
        }

    @Test
    fun preparePostResolvesAHandleBasedLinkToThePostsCanonicalUri() =
        runTest {
            // The composer matches replies to their parent by DID-based id, so a
            // handle-based target must never reach it.
            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.success(persistentListOf(ThreadItem.Focus(post)))

            val request = functions.preparePost(text = "hello", replyToPost = webLink, quotePost = null)

            assertEquals(PreparedPostRequest(text = "hello", replyToPostUri = didUri, quotePostUri = null), request)
        }

    @Test
    fun preparePostReportsAHandleBasedTargetThatDoesNotExist() =
        runTest {
            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.failure(XrpcError(errorName = "NotFound", errorMessage = "Post not found", status = 400))

            assertThrows<AppFunctionFailure.PostNotFound> { functions.preparePost("hello", null, quotePost = webLink) }
        }

    @Test
    fun preparePostRejectsBlankAndOversizedText() =
        runTest {
            assertThrows<AppFunctionFailure.InvalidArgument> { functions.preparePost(" ", null, null) }
            assertThrows<AppFunctionFailure.InvalidArgument> {
                functions.preparePost("a".repeat(PreparePostIntents.MAX_TEXT_LENGTH + 1), null, null)
            }
        }

    @Test
    fun preparePostNamesTheParameterThatIsNotAPost() =
        runTest {
            val failure =
                assertThrows<AppFunctionFailure.InvalidArgument> {
                    functions.preparePost("hello", replyToPost = null, quotePost = "https://example.com/x")
                }
            assertEquals(true, failure.message.startsWith("quotePostUri "))
        }

    // --- bookmarkPost ---

    @Test
    fun bookmarkPostWithDidUriReadsThePostAndBookmarksItsStrongRef() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.success(post)
            coEvery { bookmarkRepository.bookmark(strongRef) } returns Result.success(Unit)

            assertSame(post, functions.bookmarkPost(didUri))

            coVerify(exactly = 1) { bookmarkRepository.bookmark(strongRef) }
            coVerify(exactly = 0) { postThreadRepository.getPostThread(any()) }
        }

    @Test
    fun bookmarkPostWithBskyAppLinkResolvesTheHandleThroughTheThreadRead() =
        runTest {
            // getPosts can't resolve a handle-based URI, so the link must not go to it.
            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.success(persistentListOf(ThreadItem.Ancestor(mockk()), ThreadItem.Focus(post)))
            coEvery { bookmarkRepository.bookmark(strongRef) } returns Result.success(Unit)

            assertSame(post, functions.bookmarkPost(webLink))

            coVerify(exactly = 1) { bookmarkRepository.bookmark(strongRef) }
            coVerify(exactly = 0) { postRepository.getPost(any()) }
        }

    @Test
    fun bookmarkPostRejectsSomethingThatIsNotAPost() =
        runTest {
            assertThrows<AppFunctionFailure.InvalidArgument> { functions.bookmarkPost("https://example.com/post/1") }
            coVerify(exactly = 0) { bookmarkRepository.bookmark(any()) }
        }

    @Test
    fun bookmarkPostReportsAMissingPostAsNotFound() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.failure(PostNotFoundException(didUri))
            assertThrows<AppFunctionFailure.PostNotFound> { functions.bookmarkPost(didUri) }

            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.failure(XrpcError(errorName = "NotFound", errorMessage = "Post not found", status = 400))
            assertThrows<AppFunctionFailure.PostNotFound> { functions.bookmarkPost(webLink) }

            // A thread that came back without its focus post has nothing to bookmark.
            coEvery { postThreadRepository.getPostThread(handleUri) } returns Result.success(persistentListOf())
            assertThrows<AppFunctionFailure.PostNotFound> { functions.bookmarkPost(webLink) }

            coVerify(exactly = 0) { bookmarkRepository.bookmark(any()) }
        }

    @Test
    fun bookmarkPostReportsANetworkFailureWithoutBookmarking() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.failure(IOException("offline"))

            val failure = assertThrows<AppFunctionFailure.Failed> { functions.bookmarkPost(didUri) }

            assertEquals("Couldn't load the post from Bluesky.", failure.message)
            coVerify(exactly = 0) { bookmarkRepository.bookmark(any()) }
        }

    @Test
    fun bookmarkPostReportsAFailedSave() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.success(post)
            coEvery { bookmarkRepository.bookmark(strongRef) } returns Result.failure(IOException("offline"))

            val failure = assertThrows<AppFunctionFailure.Failed> { functions.bookmarkPost(didUri) }

            assertEquals("Couldn't save the bookmark to Bluesky.", failure.message)
        }

    // --- unbookmarkPost ---

    @Test
    fun unbookmarkPostWithADidUriRemovesTheBookmarkWithoutLoadingThePost() =
        runTest {
            // A bookmark to a deleted post must stay removable, so the post is never read.
            coEvery { bookmarkRepository.unbookmark(any()) } returns Result.success(Unit)

            assertEquals(didUri, functions.unbookmarkPost(didUri))

            coVerify { bookmarkRepository.unbookmark(match { it.uri == AtUri(didUri) }) }
            coVerify(exactly = 0) { postRepository.getPost(any()) }
            coVerify(exactly = 0) { postThreadRepository.getPostThread(any()) }
        }

    @Test
    fun unbookmarkPostResolvesAHandleBasedLinkFirst() =
        runTest {
            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.success(persistentListOf(ThreadItem.Focus(post)))
            coEvery { bookmarkRepository.unbookmark(any()) } returns Result.success(Unit)

            assertEquals(didUri, functions.unbookmarkPost(webLink))

            coVerify { bookmarkRepository.unbookmark(match { it.uri == AtUri(didUri) }) }
        }

    @Test
    fun unbookmarkPostReportsAHandleBasedLinkThatDoesNotExist() =
        runTest {
            coEvery { postThreadRepository.getPostThread(handleUri) } returns
                Result.failure(XrpcError(errorName = "NotFound", errorMessage = "Post not found", status = 400))

            assertThrows<AppFunctionFailure.PostNotFound> { functions.unbookmarkPost(webLink) }
            coVerify(exactly = 0) { bookmarkRepository.unbookmark(any()) }
        }

    @Test
    fun unbookmarkPostRejectsSomethingThatIsNotAPost() =
        runTest {
            assertThrows<AppFunctionFailure.InvalidArgument> { functions.unbookmarkPost("hello") }
        }

    @Test
    fun unbookmarkPostReportsAFailedRemoval() =
        runTest {
            coEvery { bookmarkRepository.unbookmark(any()) } returns Result.failure(IOException("offline"))

            val failure = assertThrows<AppFunctionFailure.Failed> { functions.unbookmarkPost(didUri) }

            assertEquals("Couldn't remove the bookmark from Bluesky.", failure.message)
        }

    // --- listBookmarkedPosts ---

    @Test
    fun listBookmarkedPostsPassesTheCursorThroughBothWays() =
        runTest {
            val page = BookmarksPage(posts = persistentListOf(post), cursor = "next")
            coEvery { bookmarkRepository.getBookmarks(cursor = "prev") } returns Result.success(page)

            assertSame(page, functions.listBookmarkedPosts(cursor = "prev"))
        }

    @Test
    fun listBookmarkedPostsReportsAFailedLoad() =
        runTest {
            coEvery { bookmarkRepository.getBookmarks(cursor = null) } returns Result.failure(IOException("offline"))

            assertThrows<AppFunctionFailure.Failed> { functions.listBookmarkedPosts(cursor = null) }
        }

    // --- saveDraft ---

    private fun draftOf(
        text: String,
        quote: StrongRef? = null,
    ) = DraftContent(
        posts = persistentListOf(DraftPostContent(text = text, quote = quote)),
        langs = null,
        audience = PostAudience.DEFAULT,
    )

    @Test
    fun saveDraftAlwaysCreatesANewDraft() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.success("draft1")

            assertEquals("draft1", functions.saveDraft(text = "hi", quotePost = null))

            // No draftId: an agent must never overwrite a draft the user wrote.
            coVerify { draftRepository.save(draftOf("hi"), draftId = null, dropOtherDeviceMedia = false, openedPostCount = null) }
        }

    @Test
    fun saveDraftQuotesTheResolvedPost() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.success(post)
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.success("draft1")

            functions.saveDraft(text = "look", quotePost = didUri)

            coVerify { draftRepository.save(draftOf("look", quote = strongRef), draftId = null, dropOtherDeviceMedia = false, openedPostCount = null) }
        }

    @Test
    fun saveDraftReportsAQuoteTargetThatDoesNotExist() =
        runTest {
            coEvery { postRepository.getPost(didUri) } returns Result.failure(PostNotFoundException(didUri))

            assertThrows<AppFunctionFailure.PostNotFound> { functions.saveDraft(text = "look", quotePost = didUri) }
            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
        }

    @Test
    fun saveDraftRejectsBlankText() =
        runTest {
            assertThrows<AppFunctionFailure.InvalidArgument> { functions.saveDraft(text = "   ", quotePost = null) }
            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
        }

    @Test
    fun saveDraftReportsTextThatIsTooLong() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.failure(DraftError.TooLong)

            assertThrows<AppFunctionFailure.InvalidArgument> { functions.saveDraft(text = "hi", quotePost = null) }
        }

    @Test
    fun saveDraftReportsTheDraftLimit() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.failure(DraftError.LimitReached)

            val failure = assertThrows<AppFunctionFailure.Failed> { functions.saveDraft(text = "hi", quotePost = null) }

            assertEquals(
                "The Bluesky account already has as many drafts as Bluesky allows. Delete one to save another.",
                failure.message,
            )
        }

    @Test
    fun saveDraftReportsAnyOtherFailure() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.failure(DraftError.Failed(IOException("offline")))

            val failure = assertThrows<AppFunctionFailure.Failed> { functions.saveDraft(text = "hi", quotePost = null) }

            assertEquals("Couldn't save the draft to Bluesky.", failure.message)
        }

    // --- listDrafts ---

    @Test
    fun listDraftsReturnsEveryDraftIncludingOnesTheComposerCannotOpen() =
        runTest {
            val page =
                DraftsPage(
                    drafts =
                        persistentListOf(
                            savedDraftFixture(id = "a"),
                            savedDraftFixture(id = "b", postCount = 26, blocker = DraftBlocker.TooManyPosts),
                        ),
                    cursor = "next",
                )
            coEvery { draftRepository.getDrafts(cursor = "prev") } returns Result.success(page)

            assertSame(page, functions.listDrafts(cursor = "prev"))
        }

    @Test
    fun listDraftsReportsAFailedLoad() =
        runTest {
            coEvery { draftRepository.getDrafts(cursor = null) } returns Result.failure(DraftError.Failed(IOException("offline")))

            assertThrows<AppFunctionFailure.Failed> { functions.listDrafts(cursor = null) }
        }

    // --- session ---

    @Test
    fun everyFunctionRefusesWhileSignedOut() =
        runTest {
            sessionState.value = SessionState.SignedOut

            assertThrows<AppFunctionFailure.SignedOut> { functions.preparePost("hello", null, null) }
            assertThrows<AppFunctionFailure.SignedOut> { functions.bookmarkPost(didUri) }
            assertThrows<AppFunctionFailure.SignedOut> { functions.unbookmarkPost(didUri) }
            assertThrows<AppFunctionFailure.SignedOut> { functions.saveDraft("hello", null) }
            assertThrows<AppFunctionFailure.SignedOut> { functions.listDrafts(null) }
            assertThrows<AppFunctionFailure.SignedOut> { functions.listBookmarkedPosts(null) }
            coVerify(exactly = 0) { bookmarkRepository.bookmark(any()) }
            coVerify(exactly = 0) { bookmarkRepository.getBookmarks(any()) }
        }

    @Test
    fun aColdProcessReadsTheSessionBeforeDeciding() =
        runTest {
            // The service can start the process on its own, before anything has
            // asked for the session: Loading must trigger the read, not a refusal.
            sessionState.value = SessionState.Loading
            coEvery { sessionStateProvider.refresh() } answers {
                sessionState.value = SessionState.SignedIn(handle = "me.bsky.social", did = "did:plc:me")
            }
            coEvery { bookmarkRepository.getBookmarks(cursor = null) } returns
                Result.success(BookmarksPage(posts = persistentListOf(), cursor = null))

            functions.listBookmarkedPosts(cursor = null)

            coVerify(exactly = 1) { sessionStateProvider.refresh() }
        }

    @Test
    fun aSignedInProcessDoesNotReadTheSessionAgain() =
        runTest {
            coEvery { bookmarkRepository.getBookmarks(cursor = null) } returns
                Result.success(BookmarksPage(posts = persistentListOf(), cursor = null))

            functions.listBookmarkedPosts(cursor = null)

            coVerify(exactly = 0) { sessionStateProvider.refresh() }
        }
}
