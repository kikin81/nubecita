package net.kikin.nubecita.core.posts.internal

import android.net.Uri
import io.github.kikin81.atproto.runtime.AtUri
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.posting.ThreadDraft
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.posting.ThreadSubmission
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import javax.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultOutgoingPostStoreTest {
    private val did = "did:plc:me"
    private val postingRepository = mockk<PostingRepository>()
    private val postRepository = mockk<PostRepository>()
    private val sharedMediaStore = mockk<SharedMediaStore>(relaxed = true)
    private val postInteractionsCache = mockk<PostInteractionsCache>(relaxed = true)
    private val draftRepository = mockk<DraftRepository> { coEvery { delete(any()) } returns Result.success(Unit) }

    // Seeded with the handle, as the real repository is before the profile loads.
    private val accountFlow =
        MutableStateFlow<CurrentAccount?>(CurrentAccount(did = did, handle = "me.test", displayName = "me.test", avatarUrl = null))
    private val currentAccountRepository =
        mockk<CurrentAccountRepository> {
            every { account } returns accountFlow
        }
    private var rkeyCounter = 0

    init {
        // Strictly increasing across calls, as real TIDs are.
        every { postingRepository.newRkeys(any()) } answers { List(firstArg()) { "rkey${(++rkeyCounter).toString().padStart(4, '0')}" } }
    }

    private val now = Instant.parse("2026-10-30T12:00:00Z")
    private val clock =
        object : Clock {
            override fun now(): Instant = now
        }

    @Test
    fun `submit shows a sending local post at the top, then marks it sent with the real uri`() =
        runTest {
            val created = CompletableDeferred<Result<List<AtUri>>>()
            coEvery { postingRepository.publishThread(any()) } coAnswers { created.await() }
            noProfile()
            noServerCopy()
            val store = store()

            val localId = store.submit(draft("hello"))
            runCurrent()

            val sending = store.only()
            assertEquals(localId, sending.localId)
            assertEquals(OutgoingPostStatus.Sending, sending.status)
            assertEquals("hello", sending.post.text)
            assertEquals(now, sending.post.createdAt)
            assertTrue(sending.post.viewer.isOwnPost)
            assertEquals("me.test", sending.post.author.handle)

            created.complete(Result.success(listOf(AtUri(POST_URI))))
            advanceUntilIdle()

            val sent = store.only()
            assertEquals(OutgoingPostStatus.Sent(POST_URI), sent.status)
            assertEquals(POST_URI, sent.post.id)
            assertEquals(localId, sent.localId)
        }

    @Test
    fun `a reply counts on its parent right away and is uncounted if discarded after failing`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns
                Result.failure(ComposerError.Network(RuntimeException()))
            noProfile()
            val store = store()

            val localId = store.submit(draft("reply").copy(replyToUri = PARENT_URI))
            verify { postInteractionsCache.noteReplySent(PARENT_URI) }
            advanceUntilIdle()
            store.discard(localId)

            verify { postInteractionsCache.noteReplyDiscarded(PARENT_URI) }
        }

    @Test
    fun `newest submit comes first`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val store = store()

            store.submit(draft("first"))
            store.submit(draft("second"))

            assertEquals(listOf("second", "first"), store.posts.value.map { it.post.text })
        }

    @Test
    fun `a failed send is kept with its error and can be retried`() =
        runTest {
            val error = ComposerError.Network(RuntimeException("offline"))
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(error)
            noProfile()
            noServerCopy()
            val store = store()

            val localId = store.submit(draft("hello"))
            advanceUntilIdle()
            assertEquals(OutgoingPostStatus.Failed(error), store.only().status)

            createSucceeds()
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            store.retry(localId)
            assertEquals(OutgoingPostStatus.Sending, store.only().status)
            advanceUntilIdle()

            assertEquals(OutgoingPostStatus.Sent(POST_URI), store.only().status)
        }

    @Test
    fun `an untyped failure becomes RecordCreationFailed`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns
                Result.failure(IllegalStateException("boom"))
            noProfile()
            val store = store()

            store.submit(draft("hello"))
            advanceUntilIdle()

            val status = store.only().status as OutgoingPostStatus.Failed
            assertTrue(status.error is ComposerError.RecordCreationFailed)
        }

    @Test
    fun `discard drops a failed post and deletes its owned media copies`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns
                Result.failure(ComposerError.Network(RuntimeException()))
            noProfile()
            val copy = mockk<Uri>()
            val store = store()

            val localId = store.submit(draft("hello").copy(ownedCopyUris = listOf(copy)))
            advanceUntilIdle()
            store.discard(localId)
            advanceUntilIdle()

            assertTrue(store.posts.value.isEmpty())
            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun `discard leaves a sent post in place`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val store = store()

            val localId = store.submit(draft("hello"))
            advanceUntilIdle()
            store.discard(localId)

            assertEquals(1, store.posts.value.size)
        }

    @Test
    fun `a sent post deletes its owned media copies`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val copy = mockk<Uri>()
            val store = store()

            store.submit(draft("hello").copy(ownedCopyUris = listOf(copy)))
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun `the server copy replaces the local post once the AppView has indexed it`() =
        runTest {
            createSucceeds()
            noProfile()
            val server = serverPost()
            // The AppView hasn't indexed the record on the first read.
            coEvery { postRepository.getPost(POST_URI) } returnsMany
                listOf(Result.failure(RuntimeException("not found")), Result.success(server))
            val store = store()

            store.submit(draft("hello"))
            advanceUntilIdle()

            assertEquals(server, store.only().post)
            coVerify(exactly = 2) { postRepository.getPost(POST_URI) }
        }

    @Test
    fun `a server copy of a different post is ignored`() =
        runTest {
            createSucceeds()
            noProfile()
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(serverPost().copy(id = "at://someone/else"))
            val store = store()

            store.submit(draft("hello"))
            advanceUntilIdle()

            val post = store.only().post
            assertEquals(POST_URI, post.id)
            assertEquals("", post.cid)
        }

    /**
     * Surfaces render a sent post from here until their own load includes it,
     * so an edit made before then has to land here or it never shows.
     */
    @Test
    fun `an edited sent post shows the edited version`() =
        runTest {
            createSucceeds()
            noProfile()
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(serverPost())
            val store = store()
            store.submit(draft("hello"))
            advanceUntilIdle()

            val edited = serverPost().copy(cid = "bafyedited", text = "hello, edited")
            store.onPostEdited(edited)

            assertEquals(edited, store.only().post)
        }

    @Test
    fun `an edit of a post the store doesn't hold changes nothing`() =
        runTest {
            createSucceeds()
            noProfile()
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(serverPost())
            val store = store()
            store.submit(draft("hello"))
            advanceUntilIdle()
            val before = store.posts.value

            store.onPostEdited(serverPost().copy(id = "at://someone/else", text = "elsewhere"))

            assertEquals(before, store.posts.value)
        }

    @Test
    fun `the local post picks up the viewer's avatar and display name`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } coAnswers
                { CompletableDeferred<Result<List<AtUri>>>().await() }
            // The shared account was enriched at sign-in, before the post is written.
            accountFlow.value = CurrentAccount(did = did, handle = "me.test", displayName = "Me", avatarUrl = "https://cdn/avatar")
            val store = store(backgroundScope)

            store.submit(draft("hello"))
            runCurrent()

            val author = store.only().post.author
            assertEquals("Me", author.displayName)
            assertEquals("https://cdn/avatar", author.avatarUrl)
        }

    @Test
    fun `images render from their local uris while sending`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } coAnswers
                { CompletableDeferred<Result<List<AtUri>>>().await() }
            noProfile()
            val image = mockk<Uri> { every { this@mockk.toString() } returns "content://media/1" }
            val store = store(backgroundScope)

            store.submit(draft("hello").copy(attachments = listOf(ComposerAttachment(uri = image, mimeType = "image/jpeg", alt = "a cat"))))
            runCurrent()

            val embed = store.only().post.embed as EmbedUi.Images
            assertEquals("content://media/1", embed.items.single().fullsizeUrl)
            assertEquals("a cat", embed.items.single().altText)
        }

    /**
     * Surfaces hide a sent entry only while their list holds the same URI, so a
     * deleted post left in here reappears the moment its real row goes.
     */
    @Test
    fun `a deleted post leaves the store`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val store = store()
            store.submit(draft("hello"))
            advanceUntilIdle()

            store.onPostDeleted(POST_URI)

            assertTrue(store.posts.value.isEmpty())
        }

    @Test
    fun `a deleted reply stops counting on its parent`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val store = store()
            store.submit(draft("reply").copy(replyToUri = PARENT_URI))
            advanceUntilIdle()

            store.onPostDeleted(POST_URI)

            verify(exactly = 1) { postInteractionsCache.noteReplyDiscarded(PARENT_URI) }
        }

    @Test
    fun `deleting a post the store never held changes nothing`() =
        runTest {
            createSucceeds()
            noProfile()
            noServerCopy()
            val store = store()
            store.submit(draft("reply").copy(replyToUri = PARENT_URI))
            advanceUntilIdle()

            store.onPostDeleted("at://did:plc:me/app.bsky.feed.post/other")

            assertEquals(POST_URI, store.only().post.id)
            verify(exactly = 0) { postInteractionsCache.noteReplyDiscarded(any()) }
        }

    /**
     * Hilt builds a separate instance for the deletion-listener set unless the
     * class itself is scoped, and that instance would hold no posts. Nothing
     * else fails if the annotation goes: the fix would just silently stop working.
     */
    @Test
    fun `the store is one instance for every binding`() {
        assertNotNull(DefaultOutgoingPostStore::class.java.getAnnotation(Singleton::class.java))
    }

    @Test
    fun `only the newest sent posts are kept`() =
        runTest {
            var n = 0
            coEvery { postingRepository.publishThread(any()) } answers
                { Result.success(listOf(AtUri("at://$did/app.bsky.feed.post/${n++}"))) }
            noProfile()
            coEvery { postRepository.getPost(any()) } returns Result.failure(RuntimeException())
            val store = store()

            repeat(OutgoingPostStore.MAX_SENT + 3) {
                store.submit(draft("post $it"))
                advanceUntilIdle()
            }

            assertEquals(OutgoingPostStore.MAX_SENT, store.posts.value.size)
            assertEquals(
                "post ${OutgoingPostStore.MAX_SENT + 2}",
                store.posts.value
                    .first()
                    .post.text,
            )
        }

    /** [scope] is the test scope; pass `backgroundScope` when a send never completes. */
    @Test
    fun `a sent post deletes its draft`() =
        runTest {
            val created = CompletableDeferred<Result<List<AtUri>>>()
            coEvery { postingRepository.publishThread(any()) } coAnswers { created.await() }
            noServerCopy()
            val store = store()

            store.submit(draft("from a draft").copy(draftId = "d1"))
            runCurrent()
            // Still uploading: the draft is the only copy if the send fails.
            coVerify(exactly = 0) { draftRepository.delete(any()) }

            created.complete(Result.success(listOf(AtUri(POST_URI))))
            advanceUntilIdle()

            coVerify(exactly = 1) { draftRepository.delete("d1") }
        }

    @Test
    fun `a failed post keeps its draft, and so does discarding it`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns
                Result.failure(ComposerError.Network(RuntimeException()))
            val store = store()

            val localId = store.submit(draft("from a draft").copy(draftId = "d1"))
            advanceUntilIdle()
            store.discard(localId)
            advanceUntilIdle()

            coVerify(exactly = 0) { draftRepository.delete(any()) }
        }

    @Test
    fun `a failed draft delete leaves the post sent`() =
        runTest {
            createSucceeds()
            noServerCopy()
            coEvery { draftRepository.delete("d1") } returns Result.failure(DraftError.Failed(RuntimeException("offline")))
            val store = store()

            store.submit(draft("from a draft").copy(draftId = "d1"))
            advanceUntilIdle()

            assertEquals(OutgoingPostStatus.Sent(POST_URI), store.only().status)
        }

    @Test
    fun `a post that did not come from a draft deletes nothing`() =
        runTest {
            createSucceeds()
            noServerCopy()
            val store = store()

            store.submit(draft("plain"))
            advanceUntilIdle()

            coVerify(exactly = 0) { draftRepository.delete(any()) }
        }

    @Test
    fun `retrying a failed post from a draft deletes the draft once it sends`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns
                Result.failure(ComposerError.Network(RuntimeException()))
            noServerCopy()
            val store = store()
            val localId = store.submit(draft("from a draft").copy(draftId = "d1"))
            advanceUntilIdle()

            createSucceeds()
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            store.retry(localId)
            advanceUntilIdle()

            coVerify(exactly = 1) { draftRepository.delete("d1") }
        }

    @Test
    fun `a thread adds one entry per post, newest thread first, in post order`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)

            val first = store.submitThread(thread("a1", "a2"))
            val second = store.submitThread(thread("b1", "b2", "b3"))
            runCurrent()

            val entries = store.posts.value
            assertEquals(listOf("b1", "b2", "b3", "a1", "a2"), entries.map { it.post.text })
            assertEquals(listOf(second, second, second, first, first), entries.map { it.threadId })
            assertEquals(listOf(0, 1, 2, 0, 1), entries.map { it.threadIndex })
            assertEquals(listOf(3, 3, 3, 2, 2), entries.map { it.threadSize })
            assertTrue(entries.all { it.status == OutgoingPostStatus.Sending })
            assertEquals(5, entries.map { it.localId }.toSet().size)
        }

    @Test
    fun `entries of a thread chain by reply uri`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)

            store.submitThread(thread("one", "two", "three").copy(replyToUri = PARENT_URI))
            runCurrent()

            val entries = store.posts.value
            assertEquals(
                listOf(PARENT_URI, entries[0].post.id, entries[1].post.id),
                entries.map { it.draft.replyToUri },
            )
            assertTrue(entries[0].post.id.startsWith("local:"))
            assertEquals("local:${entries[0].localId}", entries[0].post.id)
            assertEquals("local:${entries[1].localId}", entries[1].post.id)
        }

    @Test
    fun `rkeys are requested once and reused on retry`() =
        runTest {
            val submissions = mutableListOf<ThreadSubmission>()
            coEvery { postingRepository.publishThread(capture(submissions)) } returnsMany
                listOf(Result.failure(ComposerError.Network(RuntimeException())), Result.success(threadUris(2)))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            noServerCopy()
            val store = store()

            val threadId = store.submitThread(thread("one", "two"))
            advanceUntilIdle()
            store.retry(
                store.posts.value
                    .first { it.threadId == threadId }
                    .localId,
            )
            advanceUntilIdle()

            assertEquals(2, submissions.size)
            assertEquals(submissions[0].rkeys, submissions[1].rkeys)
            assertEquals(listOf("rkey0001", "rkey0002"), submissions[0].rkeys)
            verify(exactly = 1) { postingRepository.newRkeys(2) }
        }

    @Test
    fun `all entries move to Sent together and take the server uris, reply uris included`() =
        runTest {
            val published = CompletableDeferred<Result<List<AtUri>>>()
            coEvery { postingRepository.publishThread(any()) } coAnswers { published.await() }
            noServerCopy()
            val store = store()

            store.submitThread(thread("one", "two", "three").copy(replyToUri = PARENT_URI))
            runCurrent()
            assertTrue(store.posts.value.all { it.status == OutgoingPostStatus.Sending })

            published.complete(Result.success(threadUris(3)))
            advanceUntilIdle()

            val entries = store.posts.value
            val uris = (0..2).map { threadUri(it) }
            assertEquals(uris.map { OutgoingPostStatus.Sent(it) }, entries.map { it.status })
            assertEquals(uris, entries.map { it.post.id })
            assertEquals(listOf(PARENT_URI, uris[0], uris[1]), entries.map { it.draft.replyToUri })
        }

    @Test
    fun `all entries move to Failed together`() =
        runTest {
            val error = ComposerError.Network(RuntimeException("offline"))
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(error)
            val store = store()

            store.submitThread(thread("one", "two", "three"))
            advanceUntilIdle()

            assertEquals(List(3) { OutgoingPostStatus.Failed(error) }, store.posts.value.map { it.status })
        }

    @Test
    fun `retry finds a landed thread and does not resend`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(ComposerError.Network(RuntimeException()))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(threadUris(2))
            noServerCopy()
            val store = store()
            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            store.retry(
                store.posts.value
                    .last()
                    .localId,
            )
            advanceUntilIdle()

            assertEquals(
                listOf(OutgoingPostStatus.Sent(threadUri(0)), OutgoingPostStatus.Sent(threadUri(1))),
                store.posts.value.map { it.status },
            )
            assertEquals(listOf(threadUri(0), threadUri(1)), store.posts.value.map { it.post.id })
            coVerify(exactly = 1) { postingRepository.publishThread(any()) }
            coVerify(exactly = 1) { postingRepository.confirmPublished(any()) }
        }

    @Test
    fun `retry stays failed when the lookup fails`() =
        runTest {
            val error = ComposerError.Network(RuntimeException("offline"))
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(error)
            val lookupError = ComposerError.Network(RuntimeException("lookup offline"))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.failure(lookupError)
            val store = store()
            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            store.retry(
                store.posts.value
                    .first()
                    .localId,
            )
            assertEquals(List(2) { OutgoingPostStatus.Sending }, store.posts.value.map { it.status })
            advanceUntilIdle()

            assertEquals(List(2) { OutgoingPostStatus.Failed(lookupError) }, store.posts.value.map { it.status })
            coVerify(exactly = 1) { postingRepository.publishThread(any()) }
        }

    @Test
    fun `retry resends when the thread is not there`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returnsMany
                listOf(Result.failure(ComposerError.Network(RuntimeException())), Result.success(threadUris(2)))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            noServerCopy()
            val store = store()
            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            store.retry(
                store.posts.value
                    .first()
                    .localId,
            )
            advanceUntilIdle()

            assertEquals(
                listOf(OutgoingPostStatus.Sent(threadUri(0)), OutgoingPostStatus.Sent(threadUri(1))),
                store.posts.value.map { it.status },
            )
            coVerify(exactly = 2) { postingRepository.publishThread(any()) }
            coVerify(exactly = 1) { postingRepository.confirmPublished(any()) }
        }

    @Test
    fun `the first send does not look the thread up`() =
        runTest {
            createSucceeds()
            noServerCopy()
            val store = store()

            store.submit(draft("hello"))
            advanceUntilIdle()

            coVerify(exactly = 0) { postingRepository.confirmPublished(any()) }
        }

    @Test
    fun `retry while the thread is still sending sends nothing more`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)
            store.submitThread(thread("one", "two"))
            runCurrent()

            store.retry(
                store.posts.value
                    .first()
                    .localId,
            )
            runCurrent()

            coVerify(exactly = 1) { postingRepository.publishThread(any()) }
            coVerify(exactly = 0) { postingRepository.confirmPublished(any()) }
        }

    @Test
    fun `two retries of one failed thread send it once`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returnsMany
                listOf(Result.failure(ComposerError.Network(RuntimeException())), Result.success(threadUris(2)))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            noServerCopy()
            val store = store()
            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            store.retry(store.posts.value[0].localId)
            store.retry(store.posts.value[1].localId)
            advanceUntilIdle()

            coVerify(exactly = 2) { postingRepository.publishThread(any()) }
            coVerify(exactly = 1) { postingRepository.confirmPublished(any()) }
        }

    @Test
    fun `discard while the thread is still sending does nothing`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)
            store.submitThread(thread("one", "two"))
            runCurrent()

            store.discard(
                store.posts.value
                    .first()
                    .localId,
            )

            assertEquals(2, store.posts.value.size)
        }

    @Test
    fun `discard removes the whole thread and deletes its copies once`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(ComposerError.Network(RuntimeException()))
            val copy = mockk<Uri>()
            val store = store()
            store.submitThread(thread("one", "two", "three").copy(replyToUri = PARENT_URI, ownedCopyUris = listOf(copy), draftId = "d1"))
            advanceUntilIdle()

            store.discard(store.posts.value[1].localId)
            advanceUntilIdle()

            assertTrue(store.posts.value.isEmpty())
            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
            verify(exactly = 1) { postInteractionsCache.noteReplyDiscarded(PARENT_URI) }
            coVerify(exactly = 0) { draftRepository.delete(any()) }
        }

    @Test
    fun `owned copies and the source draft are deleted once per thread on Sent`() =
        runTest {
            createSucceeds(count = 3)
            noServerCopy()
            val copy = mockk<Uri>()
            val store = store()

            store.submitThread(thread("one", "two", "three").copy(ownedCopyUris = listOf(copy), draftId = "d1"))
            advanceUntilIdle()

            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
            coVerify(exactly = 1) { draftRepository.delete("d1") }
        }

    @Test
    fun `a thread found on retry also deletes its copies and draft`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns Result.failure(ComposerError.Network(RuntimeException()))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(threadUris(2))
            noServerCopy()
            val copy = mockk<Uri>()
            val store = store()
            store.submitThread(thread("one", "two").copy(ownedCopyUris = listOf(copy), draftId = "d1"))
            advanceUntilIdle()

            store.retry(
                store.posts.value
                    .first()
                    .localId,
            )
            advanceUntilIdle()

            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
            coVerify(exactly = 1) { draftRepository.delete("d1") }
        }

    @Test
    fun `every sent post gets its own server copy`() =
        runTest {
            createSucceeds(count = 2)
            val servers = (0..1).associate { threadUri(it) to serverPost().copy(id = threadUri(it), cid = "bafy$it") }
            coEvery { postRepository.getPost(any()) } answers { Result.success(servers.getValue(firstArg())) }
            val store = store()

            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            assertEquals(listOf("bafy0", "bafy1"), store.posts.value.map { it.post.cid })
        }

    @Test
    fun `reply count is noted only for the thread's own reply target`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)

            store.submitThread(thread("one", "two", "three").copy(replyToUri = PARENT_URI))
            runCurrent()

            verify(exactly = 1) { postInteractionsCache.noteReplySent(any()) }
            verify(exactly = 1) { postInteractionsCache.noteReplySent(PARENT_URI) }
        }

    @Test
    fun `a thread that is not a reply notes no reply`() =
        runTest {
            publishNeverCompletes()
            val store = store(backgroundScope)

            store.submitThread(thread("one", "two"))
            runCurrent()

            verify(exactly = 0) { postInteractionsCache.noteReplySent(any()) }
        }

    @Test
    fun `deleting a sent thread's first post stops counting on the reply target, deleting a later one does not`() =
        runTest {
            createSucceeds(count = 2)
            noServerCopy()
            val store = store()
            store.submitThread(thread("one", "two").copy(replyToUri = PARENT_URI))
            advanceUntilIdle()

            store.onPostDeleted(threadUri(1))
            verify(exactly = 0) { postInteractionsCache.noteReplyDiscarded(any()) }
            assertEquals(listOf(threadUri(0)), store.posts.value.map { it.post.id })

            store.onPostDeleted(threadUri(0))
            verify(exactly = 1) { postInteractionsCache.noteReplyDiscarded(PARENT_URI) }
            assertTrue(store.posts.value.isEmpty())
        }

    @Test
    fun `trimming keeps the newest 20 sent threads and never part of one`() =
        runTest {
            var n = 0
            coEvery { postingRepository.publishThread(any()) } answers
                {
                    val base = n
                    n += 2
                    Result.success(listOf(AtUri("at://$did/app.bsky.feed.post/$base"), AtUri("at://$did/app.bsky.feed.post/${base + 1}")))
                }
            coEvery { postRepository.getPost(any()) } returns Result.failure(RuntimeException())
            val store = store()

            repeat(OutgoingPostStore.MAX_SENT + 1) {
                store.submitThread(thread("t$it a", "t$it b"))
                advanceUntilIdle()
            }

            val entries = store.posts.value
            assertEquals(2 * OutgoingPostStore.MAX_SENT, entries.size)
            assertEquals(listOf("t20 a", "t20 b"), entries.take(2).map { it.post.text })
            assertEquals(listOf("t1 a", "t1 b"), entries.takeLast(2).map { it.post.text })
            assertEquals(OutgoingPostStore.MAX_SENT, entries.map { it.threadId }.toSet().size)
        }

    @Test
    fun `a single post still works through submit`() =
        runTest {
            val submissions = mutableListOf<ThreadSubmission>()
            coEvery { postingRepository.publishThread(capture(submissions)) } returns Result.success(threadUris(1))
            noServerCopy()
            val store = store()

            val localId = store.submit(draft("hello").copy(replyToUri = PARENT_URI, langs = listOf("es")))
            advanceUntilIdle()

            val entry = store.only()
            assertEquals(localId, entry.localId)
            assertEquals(0, entry.threadIndex)
            assertEquals(1, entry.threadSize)
            assertEquals(OutgoingPostStatus.Sent(threadUri(0)), entry.status)
            assertEquals(PARENT_URI, entry.replyToUri)
            assertEquals(listOf("hello"), submissions.single().posts.map { it.text })
            assertEquals(listOf("es"), submissions.single().langs)
        }

    @Test
    fun `a result with the wrong number of uris fails the thread`() =
        runTest {
            coEvery { postingRepository.publishThread(any()) } returns Result.success(threadUris(1))
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(threadUris(3))
            val store = store()
            store.submitThread(thread("one", "two"))
            advanceUntilIdle()

            assertTrue(store.posts.value.all { (it.status as? OutgoingPostStatus.Failed)?.error is ComposerError.RecordCreationFailed })
            assertEquals(2, store.posts.value.size)

            store.retry(
                store.posts.value
                    .first()
                    .localId,
            )
            advanceUntilIdle()

            assertTrue(store.posts.value.all { it.status is OutgoingPostStatus.Failed })
        }

    @Test
    fun `trimming forgets only the threads it removed`() =
        runTest {
            var calls = 0
            coEvery { postingRepository.publishThread(any()) } answers
                {
                    val n = calls++
                    if (n == 0) Result.failure(ComposerError.Network(RuntimeException())) else Result.success(listOf(AtUri("at://$did/app.bsky.feed.post/$n")))
                }
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            coEvery { postRepository.getPost(any()) } returns Result.failure(RuntimeException())
            val store = store()
            // A failed thread stays in the list while 21 sent ones push the oldest out.
            store.submitThread(thread("failed"))
            advanceUntilIdle()
            repeat(OutgoingPostStore.MAX_SENT + 1) {
                store.submitThread(thread("sent $it"))
                advanceUntilIdle()
            }
            assertEquals(OutgoingPostStore.MAX_SENT + 1, store.posts.value.size)

            store.retry(
                store.posts.value
                    .last()
                    .localId,
            )
            advanceUntilIdle()

            assertTrue(
                store.posts.value
                    .last()
                    .status is OutgoingPostStatus.Sent,
            )
            coVerify(exactly = OutgoingPostStore.MAX_SENT + 3) { postingRepository.publishThread(any()) }
        }

    @Test
    fun `a thread submitted while another finishes keeps working`() =
        runTest {
            val first = CompletableDeferred<Result<List<AtUri>>>()
            var calls = 0
            coEvery { postingRepository.publishThread(any()) } coAnswers
                {
                    when (calls++) {
                        0 -> first.await()
                        1 -> Result.failure(ComposerError.Network(RuntimeException()))
                        else -> Result.success(threadUris(1))
                    }
                }
            coEvery { postingRepository.confirmPublished(any()) } returns Result.success(null)
            noServerCopy()
            val store = store()
            store.submitThread(thread("a"))
            runCurrent()
            store.submitThread(thread("b"))
            runCurrent()

            first.complete(Result.success(listOf(AtUri("at://$did/app.bsky.feed.post/a"))))
            advanceUntilIdle()

            val b = store.posts.value.first { it.post.text == "b" }
            assertTrue(b.status is OutgoingPostStatus.Failed)
            store.retry(b.localId)
            advanceUntilIdle()
            assertEquals(
                OutgoingPostStatus.Sent(threadUri(0)),
                store.posts.value
                    .first { it.post.text == "b" }
                    .status,
            )
        }

    private fun TestScope.store(scope: CoroutineScope = this) =
        DefaultOutgoingPostStore(
            postingRepository = postingRepository,
            postRepository = postRepository,
            currentAccountRepository = currentAccountRepository,
            sharedMediaStore = sharedMediaStore,
            postInteractionsCache = postInteractionsCache,
            draftRepository = draftRepository,
            scope = scope,
            clock = clock,
        )

    private fun OutgoingPostStore.only(): OutgoingPost = posts.value.single()

    private fun createSucceeds(count: Int = 1) {
        coEvery { postingRepository.publishThread(any()) } returns
            if (count == 1) Result.success(listOf(AtUri(POST_URI))) else Result.success(threadUris(count))
    }

    private fun publishNeverCompletes() {
        coEvery { postingRepository.publishThread(any()) } coAnswers { CompletableDeferred<Result<List<AtUri>>>().await() }
    }

    private fun thread(vararg texts: String) = ThreadDraft(posts = texts.map { ThreadPostContent(text = it) })

    private fun threadUri(index: Int) = "at://$did/app.bsky.feed.post/thread$index"

    private fun threadUris(count: Int) = List(count) { AtUri(threadUri(it)) }

    /** The account stays at its handle-only seed (profile never loaded). */
    private fun noProfile() = Unit

    private fun noServerCopy() {
        coEvery { postRepository.getPost(any()) } returns Result.failure(RuntimeException("not indexed"))
    }

    private fun draft(text: String) = PostDraft(text = text, attachments = emptyList(), replyTo = null, replyToUri = null)

    private fun serverPost() =
        PostUi(
            id = POST_URI,
            cid = "bafyserver",
            author = AuthorUi(did = did, handle = "me.test", displayName = "Me", avatarUrl = null),
            createdAt = now,
            text = "hello",
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(isOwnPost = true),
            repostedBy = null,
        )

    private companion object {
        const val POST_URI = "at://did:plc:me/app.bsky.feed.post/3abc"
        const val PARENT_URI = "at://did:plc:alice/app.bsky.feed.post/parent"
    }
}
