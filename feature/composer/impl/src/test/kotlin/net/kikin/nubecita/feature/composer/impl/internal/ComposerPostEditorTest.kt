package net.kikin.nubecita.feature.composer.impl.internal

import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.core.videoupload.VideoUploadState
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideo
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * One post's editor on its own, driven through a fake [ComposerPostEditor.Host].
 *
 * There is no recomposer in a unit test, so every text change is followed by
 * `Snapshot.sendApplyNotifications()` + `runCurrent()` to deliver the snapshot
 * to the editor's collector.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerPostEditorTest {
    private val quotePostFetcher = mockk<QuotePostFetcher>()
    private val externalLinkMetadataRepository = mockk<ExternalLinkMetadataRepository>(relaxed = true)
    private val sharedMediaStore = mockk<SharedMediaStore>(relaxed = true)
    private var uploadCancelled = false
    private val videoUploadRepository =
        object : VideoUploadRepository {
            override fun upload(uri: Uri): Flow<VideoUploadState> =
                flow {
                    try {
                        awaitCancellation()
                    } finally {
                        uploadCancelled = true
                    }
                }
        }

    private class FakeHost(
        var post: ComposerPostState?,
    ) : ComposerPostEditor.Host {
        var updates = 0
        val effects = mutableListOf<ComposerEffect>()
        val mentionQueries = mutableListOf<String?>()

        override fun state(): ComposerPostState? = post

        override fun update(transform: (ComposerPostState) -> ComposerPostState) {
            updates++
            post = post?.let(transform)
        }

        override val isEditing: Boolean = false
        override val isSubmitting: Boolean = false

        override fun sendEffect(effect: ComposerEffect) {
            effects += effect
        }

        override fun onMentionQuery(query: String?) {
            mentionQueries += query
        }
    }

    private val scopes = mutableListOf<CoroutineScope>()

    @AfterEach
    fun cancelHarnessScopes() {
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private class Harness(
        val editor: ComposerPostEditor,
        val host: FakeHost,
        val scope: CoroutineScope,
    )

    private fun TestScope.newEditor(initial: ComposerPostState = ComposerPostState(id = "p1")): Harness {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        scopes += scope
        val host = FakeHost(initial)
        val editor =
            ComposerPostEditor(
                id = "p1",
                initialText = "",
                scope = scope,
                deps =
                    ComposerPostEditor.Deps(
                        quotePostFetcher = quotePostFetcher,
                        externalLinkMetadataRepository = externalLinkMetadataRepository,
                        videoUploadRepository = videoUploadRepository,
                        sharedMediaStore = sharedMediaStore,
                        applicationScope = CoroutineScope(dispatcher),
                    ),
                host = host,
            )
        editor.start()
        testScheduler.runCurrent()
        return Harness(editor, host, scope)
    }

    private fun TestScope.type(
        harness: Harness,
        text: String,
    ) {
        harness.editor.textFieldState.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
    }

    @Test
    fun `typing updates the grapheme count`() =
        runTest {
            val harness = newEditor()

            type(harness, "hello, world")

            assertEquals(12, harness.host.post?.graphemeCount)
            assertEquals(false, harness.host.post?.isOverLimit)

            type(harness, "a".repeat(301))

            assertEquals(301, harness.host.post?.graphemeCount)
            assertEquals(true, harness.host.post?.isOverLimit)
        }

    @Test
    fun `emoji text within 300 graphemes but over 3000 bytes is over limit`() =
        runTest {
            val harness = newEditor()

            // Not the family emoji: the JVM BreakIterator splits ZWJ sequences (see MANY_BYTE_GRAPHEME).
            type(harness, MANY_BYTE_GRAPHEME.repeat(300))

            assertEquals(300, harness.host.post?.graphemeCount)
            assertEquals(3300, harness.host.post?.byteCount)
            assertEquals(true, harness.host.post?.isOverLimit)
        }

    @Test
    fun `ascii text at 300 graphemes is within limit`() =
        runTest {
            val harness = newEditor()

            type(harness, "a".repeat(300))

            assertEquals(300, harness.host.post?.graphemeCount)
            assertEquals(300, harness.host.post?.byteCount)
            assertEquals(false, harness.host.post?.isOverLimit)
        }

    @Test
    fun `a pasted post link starts a quote fetch and strips the link once loaded`() =
        runTest {
            val quote = aQuotePostUi()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(quote)
            val harness = newEditor()

            type(harness, "look $QUOTE_WEB_URL nice")

            coVerify(exactly = 1) { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) }
            assertEquals(QUOTE_URI, harness.host.post?.quotePostUri)
            assertEquals(QuoteLoadStatus.Loaded(quote), harness.host.post?.quotePostLoad)
            assertEquals(
                "look nice",
                harness.editor.textFieldState.text
                    .toString(),
            )
        }

    @Test
    fun `a pasted url starts a link-card fetch`() =
        runTest {
            val preview = LinkPreview(uri = EXTERNAL_URL, title = "Title", description = "", imageUrl = null)
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns preview
            val harness = newEditor()

            type(harness, "read $EXTERNAL_URL")

            coVerify(exactly = 1) { externalLinkMetadataRepository.fetch(EXTERNAL_URL) }
            assertEquals(ExternalLinkStatus.Loaded(preview), harness.host.post?.externalLink)
        }

    @Test
    fun `close cancels a running video upload`() =
        runTest {
            val video = mockk<Uri>(relaxed = true)
            val harness = newEditor(ComposerPostState(id = "p1", video = ComposerVideo(uri = video)))
            harness.editor.startVideoUpload(video)
            testScheduler.runCurrent()
            assertFalse(uploadCancelled)

            harness.editor.close()
            testScheduler.runCurrent()

            assertTrue(uploadCancelled)
        }

    @Test
    fun `close deletes owned copies`() =
        runTest {
            val copy = mockk<Uri>(relaxed = true)
            coEvery { sharedMediaStore.attachmentFor(SHARED_URI) } returns ComposerAttachment(uri = copy, mimeType = "image/jpeg")
            val harness = newEditor()
            harness.editor.attachSharedImage(SHARED_URI)
            testScheduler.runCurrent()
            assertEquals(
                listOf(copy),
                harness.host.post
                    ?.attachments
                    ?.map { it.uri },
            )
            coVerify(exactly = 0) { sharedMediaStore.delete(any()) }

            harness.editor.close()
            testScheduler.runCurrent()

            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
        }

    @Test
    fun `an update after close is ignored`() =
        runTest {
            val harness = newEditor()
            type(harness, "before")
            val updatesBeforeClose = harness.host.updates

            harness.editor.close()
            type(harness, "after $EXTERNAL_URL")
            harness.editor.removeVideo()
            harness.editor.removeQuote()
            testScheduler.runCurrent()

            assertEquals(updatesBeforeClose, harness.host.updates)
            assertEquals(6, harness.host.post?.graphemeCount)
            assertFalse(harness.scope.isActive)
        }

    @Test
    fun `a quote fetch that finishes after close leaves the text alone`() =
        runTest {
            var pending: Continuation<Result<QuotePostUi>>? = null
            // Not cancellable: the result arrives even though the editor's scope is gone.
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { suspendCoroutine { pending = it } }
            val harness = newEditor()
            type(harness, "look $QUOTE_WEB_URL nice")

            harness.editor.close()
            pending?.resume(Result.success(aQuotePostUi()))
            testScheduler.runCurrent()

            assertEquals(
                "look $QUOTE_WEB_URL nice",
                harness.editor.textFieldState.text
                    .toString(),
            )
            assertTrue(harness.host.effects.isEmpty())
        }

    @Test
    fun `a quote fetch that finishes after close reports nothing`() =
        runTest {
            var pending: Continuation<Result<QuotePostUi>>? = null
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { suspendCoroutine { pending = it } }
            val harness = newEditor()
            type(harness, "look $QUOTE_WEB_URL")

            harness.editor.close()
            pending?.resume(Result.success(aQuotePostUi(canViewerQuote = false)))
            testScheduler.runCurrent()

            assertTrue(harness.host.effects.isEmpty())
        }

    @Test
    fun `a pasted copy that finishes after close is deleted, not kept`() =
        runTest {
            val source = mockk<Uri>(relaxed = true)
            val copy = mockk<Uri>(relaxed = true)
            var pending: Continuation<Uri?>? = null
            coEvery { sharedMediaStore.copyIn(source) } coAnswers { suspendCoroutine { pending = it } }
            coEvery { sharedMediaStore.attachmentFor(any()) } returns ComposerAttachment(uri = copy, mimeType = "image/jpeg")
            val harness = newEditor()
            harness.editor.pasteImages(ComposerEvent.PasteImages(postId = "p1", uris = listOf(source)))
            testScheduler.runCurrent()

            harness.editor.close()
            pending?.resume(copy)
            testScheduler.runCurrent()

            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
            assertTrue(harness.editor.takeOwnedCopies().isEmpty())
            assertTrue(
                harness.host.post
                    ?.attachments
                    .orEmpty()
                    .isEmpty(),
            )
        }

    private fun aQuotePostUi(canViewerQuote: Boolean = true): QuotePostUi =
        QuotePostUi(
            ref = StrongRef(uri = AtUri(QUOTE_URI), cid = Cid("bafquote")),
            authorHandle = "bob.test",
            authorDisplayName = "Bob",
            text = "quoted post body",
            canViewerQuote = canViewerQuote,
        )

    private companion object {
        /**
         * One grapheme of 11 UTF-8 bytes: "a" plus five combining acute accents.
         * Stands in for a ZWJ emoji family (1 grapheme, 25 bytes on a device) because
         * the JVM's `BreakIterator` splits ZWJ sequences, so a unit test cannot count
         * them as one grapheme; combining marks it does cluster.
         */
        const val MANY_BYTE_GRAPHEME = "a\u0301\u0301\u0301\u0301\u0301"
        const val QUOTE_URI = "at://did:plc:bob/app.bsky.feed.post/quoted"
        const val QUOTE_WEB_URL = "https://bsky.app/profile/did:plc:bob/post/quoted"
        const val EXTERNAL_URL = "https://example.com/article"
        const val SHARED_URI = "content://net.kikin.nubecita.shared/image.jpg"
    }
}
