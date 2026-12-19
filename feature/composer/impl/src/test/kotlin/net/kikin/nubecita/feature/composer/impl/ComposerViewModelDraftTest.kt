package net.kikin.nubecita.feature.composer.impl

import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import app.cash.turbine.test
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.actors.ActorRepository
import net.kikin.nubecita.core.actors.ActorSearchPage
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.drafts.savedDraftFixture
import net.kikin.nubecita.core.moderation.PostAudienceDefaultRepository
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.core.videoupload.VideoUploadState
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.KlipyMediaUiFixtures
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.data.ParentFetchSource
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.internal.isUnchangedDraft
import net.kikin.nubecita.feature.composer.impl.internal.toDraftContent
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.FIRST_POST_ID
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Saving, loading, re-saving and posting a draft from [ComposerViewModel].
 * Same setup as [ComposerViewModelTest]: the real ViewModel, an unconfined
 * main dispatcher, and text driven through the snapshot system by hand.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerViewModelDraftTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val draftRepository = mockk<DraftRepository>()
    private val postingRepository = mockk<PostingRepository>(relaxed = true)
    private val outgoingPostStore = ForwardingOutgoingPostStore(postingRepository)
    private val quotePostFetcher = mockk<QuotePostFetcher>()
    private val sharedMediaStore = mockk<SharedMediaStore>(relaxed = true)
    private val externalLinkMetadataRepository = mockk<ExternalLinkMetadataRepository>(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.success("d-new")
        // A quote that never finishes loading unless a test says otherwise.
        coEvery { quotePostFetcher.fetchQuote(any()) } coAnswers { CompletableDeferred<Result<QuotePostUi>>().await() }
        coEvery { externalLinkMetadataRepository.fetch(any()) } returns null
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ---- saving ------------------------------------------------------------

    @Test
    fun `SaveDraft creates and emits DraftSaved`() =
        runTest {
            val saving = CompletableDeferred<Result<String>>()
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { saving.await() }
            val vm = newVm()
            setComposerText(vm, "a thought")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.SaveDraft)

                assertEquals(ComposerSubmitStatus.SavingDraft, vm.uiState.value.submitStatus)
                expectNoEvents()

                saving.complete(Result.success("d1"))

                assertEquals(ComposerEffect.DraftSaved, awaitItem())
            }
            coVerify(exactly = 1) {
                draftRepository.save(match { it.posts.single().text == "a thought" && it.audience == PostAudience.DEFAULT }, null, false, any())
            }
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            assertEquals("d1", vm.uiState.value.draftId)
        }

    @Test
    fun `SaveDraft from a loaded draft updates it`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "saved")))
            setComposerText(vm, "saved, then edited")

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(match { it.posts.single().text == "saved, then edited" }, "d1", false, any()) }
        }

    @Test
    fun `a second SaveDraft while saving is ignored`() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { CompletableDeferred<Result<String>>().await() }
            val vm = newVm()
            setComposerText(vm, "a thought")

            vm.handleEvent(ComposerEvent.SaveDraft)
            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(any(), any(), any(), any()) }
        }

    @Test
    fun `Submit while saving is ignored`() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { CompletableDeferred<Result<String>>().await() }
            val vm = newVm()
            setComposerText(vm, "a thought")

            vm.handleEvent(ComposerEvent.SaveDraft)
            vm.handleEvent(ComposerEvent.Submit)

            assertTrue(outgoingPostStore.threads.isEmpty())
            assertEquals(ComposerSubmitStatus.SavingDraft, vm.uiState.value.submitStatus)
        }

    @Test
    fun `edits while saving are ignored`() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { CompletableDeferred<Result<String>>().await() }
            val vm = newVm()
            setComposerText(vm, "a thought")

            vm.handleEvent(ComposerEvent.SaveDraft)
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))

            assertTrue(
                vm.uiState.value.activePost.attachments
                    .isEmpty(),
            )
        }

    @Test
    fun `SaveDraft is ignored in reply mode`() =
        runTest {
            val vm = newVm(replyToUri = "at://did:plc:alice/app.bsky.feed.post/parent")
            setComposerText(vm, "a reply")

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
        }

    @Test
    fun `SaveDraft with nothing to save is ignored`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "   ")

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
        }

    @Test
    fun `text over 1000 graphemes shows TooLong without calling the repository`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "a".repeat(1001))

            vm.effects.test {
                vm.handleEvent(ComposerEvent.SaveDraft)

                assertEquals(ComposerEffect.ShowDraftError(DraftError.TooLong), awaitItem())
            }
            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
        }

    @Test
    fun `a post between 300 and 1000 graphemes can still be saved`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "a".repeat(301))

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(any(), null, false, any()) }
        }

    @Test
    fun `a failed save keeps everything and reports the error`() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.failure(DraftError.LimitReached)
            val vm = newVm()
            setComposerText(vm, "a thought")
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))

            vm.effects.test {
                vm.handleEvent(ComposerEvent.SaveDraft)

                assertEquals(ComposerEffect.ShowDraftError(DraftError.LimitReached), awaitItem())
            }
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            assertEquals("a thought", vm.textFieldState.text.toString())
            assertEquals(1, vm.uiState.value.activePost.attachments.size)
            assertNull(vm.uiState.value.draftId)
        }

    // ---- loading -----------------------------------------------------------

    @Test
    fun `DraftPicked loads the content`() =
        runTest {
            val image = attachment(alt = "a cat")
            val audience = PostAudience(reply = ReplyAudience.Nobody, allowQuotes = false)
            val media = DraftMedia.OnThisDevice(imageCount = 1, missingCount = 0)
            val picked =
                draft(
                    id = "d1",
                    text = "saved text",
                    langs = listOf("es"),
                    audience = audience,
                    quote = QUOTE,
                    attachments = listOf(image),
                    media = media,
                )
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(picked))
            Snapshot.sendApplyNotifications()

            val state = vm.uiState.value
            assertEquals("saved text", vm.textFieldState.text.toString())
            assertEquals(listOf("es"), state.selectedLangs)
            assertEquals(audience, state.audience)
            assertEquals(listOf(image), state.activePost.attachments)
            assertEquals("d1", state.draftId)
            assertEquals(picked.content, state.loadedDraft)
            assertEquals(media, state.draftMedia)
            assertEquals(QUOTE.uri.raw, state.activePost.quotePostUri)
            assertEquals(QuoteLoadStatus.Loading, state.activePost.quotePostLoad)
            coVerify(exactly = 1) { quotePostFetcher.fetchQuote(QUOTE.uri) }
            assertEquals(10, state.activePost.graphemeCount)
        }

    @Test
    fun `a loaded draft is unchanged until it is edited`() =
        runTest {
            val picked = draft(id = "d1", text = "saved text", quote = QUOTE, linkUri = LINK)
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(picked))
            Snapshot.sendApplyNotifications()

            assertEquals(picked.content, vm.uiState.value.toDraftContent(vm.textFieldState.text.toString()))
        }

    @Test
    fun `DraftPicked for a readable thread draft is ignored until threads open`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "mine")

            vm.handleEvent(ComposerEvent.DraftPicked(savedDraftFixture(id = "t2", postCount = 3)))

            assertEquals("mine", vm.textFieldState.text.toString())
            assertNull(vm.uiState.value.draftId)
        }

    @Test
    fun `DraftPicked for a draft that can't be opened is ignored`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "mine")

            vm.handleEvent(ComposerEvent.DraftPicked(savedDraftFixture(id = "t1", blocker = DraftBlocker.TooManyPosts, postCount = 4)))

            assertEquals("mine", vm.textFieldState.text.toString())
            assertNull(vm.uiState.value.draftId)
        }

    @Test
    fun `DraftPicked is ignored in reply mode`() =
        runTest {
            val vm = newVm(replyToUri = "at://did:plc:alice/app.bsky.feed.post/parent")

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "saved")))

            assertNull(vm.uiState.value.draftId)
        }

    @Test
    fun `DraftPicked clears what the composer held`() =
        runTest {
            val sharedCopy = mockk<Uri>(relaxed = true)
            coEvery { sharedMediaStore.attachmentFor("file:///shared.jpg") } returns ComposerAttachment(sharedCopy, "image/jpeg")
            val vm = newVm(sharedImageUri = "file:///shared.jpg")
            setComposerText(vm, "mine")
            assertEquals(1, vm.uiState.value.activePost.attachments.size)

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "theirs")))

            val state = vm.uiState.value
            assertTrue(state.activePost.attachments.isEmpty())
            assertNull(state.activePost.pickedGif)
            assertNull(state.activePost.video)
            assertEquals(ExternalLinkStatus.Idle, state.activePost.externalLink)
            // The shared copy belonged to the composer; nothing references it now.
            coVerify { sharedMediaStore.delete(sharedCopy) }
        }

    @Test
    fun `DraftPicked replaces a picked gif and a video`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media()))
            assertTrue(vm.uiState.value.activePost.pickedGif != null)

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "theirs")))

            assertNull(vm.uiState.value.activePost.pickedGif)
            assertNull(vm.uiState.value.activePost.restoredLink)
        }

    @Test
    fun `a draft's attachments are not the composer's to delete`() =
        runTest {
            val image = attachment()
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "pics", attachments = listOf(image))))

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0))

            coVerify(exactly = 0) { sharedMediaStore.delete(any()) }
        }

    // ---- the restored link --------------------------------------------------

    @Test
    fun `a restored link survives a failed preview`() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(LINK) } returns null
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))

            assertEquals(RestoredLink(LINK, isGif = false), vm.uiState.value.activePost.restoredLink)
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
            assertEquals(
                LINK,
                vm.uiState.value
                    .toDraftContent("read this")
                    .posts
                    .single()
                    .linkUri,
            )
        }

    @Test
    fun `a restored link survives a rewritten preview`() =
        runTest {
            val rewritten = LinkPreview(uri = "https://example.com/canonical", title = "Title", description = "", imageUrl = null)
            coEvery { externalLinkMetadataRepository.fetch(LINK) } returns rewritten
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))
            vm.handleEvent(ComposerEvent.SaveDraft)

            assertEquals(ExternalLinkStatus.Loaded(rewritten), vm.uiState.value.activePost.externalLink)
            coVerify { draftRepository.save(match { it.posts.single().linkUri == LINK }, "d1", false, any()) }
        }

    @Test
    fun `a restored gif is not fetched`() =
        runTest {
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "lol", linkUri = GIF_LINK)))

            assertEquals(RestoredLink(GIF_LINK, isGif = true), vm.uiState.value.activePost.restoredLink)
            coVerify(exactly = 0) { externalLinkMetadataRepository.fetch(any()) }
        }

    @Test
    fun `the text scanner does not replace a restored link`() =
        runTest {
            val vm = newVm()

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "see https://other.example/page", linkUri = LINK)))
            Snapshot.sendApplyNotifications()
            setComposerText(vm, "see https://other.example/page and more")

            coVerify(exactly = 0) { externalLinkMetadataRepository.fetch("https://other.example/page") }
            assertEquals(
                LINK,
                vm.uiState.value.activePost.restoredLink
                    ?.uri,
            )
        }

    @Test
    fun `removing the card clears the restored link`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))

            vm.handleEvent(ComposerEvent.RemoveExternalLink(FIRST_POST_ID))

            assertNull(vm.uiState.value.activePost.restoredLink)
            assertNull(
                vm.uiState.value
                    .toDraftContent("read this")
                    .posts
                    .single()
                    .linkUri,
            )
        }

    @Test
    fun `removing a restored gif clears it`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "lol", linkUri = GIF_LINK)))

            vm.handleEvent(ComposerEvent.RemoveGif(FIRST_POST_ID))

            assertNull(vm.uiState.value.activePost.restoredLink)
        }

    @Test
    fun `adding images replaces a restored link`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))

            assertNull(vm.uiState.value.activePost.restoredLink)
            assertEquals(1, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun `images can't be added beside a restored gif`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "lol", linkUri = GIF_LINK)))

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))

            assertTrue(
                vm.uiState.value.activePost.attachments
                    .isEmpty(),
            )
            assertEquals(
                GIF_LINK,
                vm.uiState.value.activePost.restoredLink
                    ?.uri,
            )
        }

    // ---- posting -----------------------------------------------------------

    @Test
    fun `Submit from a draft passes its id`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "ready")))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals("d1", outgoingPostStore.threads.single().draftId)
        }

    @Test
    fun `Submit without a draft passes no id`() =
        runTest {
            val vm = newVm()
            setComposerText(vm, "fresh")

            vm.handleEvent(ComposerEvent.Submit)

            assertNull(outgoingPostStore.threads.single().draftId)
        }

    @Test
    fun `a restored link with no preview posts as a card titled with its url`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(
                LinkPreview(uri = LINK, title = LINK, description = "", imageUrl = null),
                outgoingPostStore.threads
                    .single()
                    .posts
                    .single()
                    .external,
            )
        }

    @Test
    fun `a restored link with a preview posts the preview`() =
        runTest {
            val preview = LinkPreview(uri = LINK, title = "Title", description = "About", imageUrl = "https://example.com/t.jpg")
            coEvery { externalLinkMetadataRepository.fetch(LINK) } returns preview
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "read this", linkUri = LINK)))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(
                preview,
                outgoingPostStore.threads
                    .single()
                    .posts
                    .single()
                    .external,
            )
        }

    @Test
    fun `a restored gif posts the way a picked gif does`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "", linkUri = GIF_LINK)))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(
                LinkPreview(uri = GIF_LINK, title = "GIF", description = "", imageUrl = GIF_LINK),
                outgoingPostStore.threads
                    .single()
                    .posts
                    .single()
                    .external,
            )
        }

    @Test
    fun `Post is off while the draft has media on another device`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(
                ComposerEvent.DraftPicked(
                    draft(id = "d1", text = "trip", media = DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 0, deviceName = "Google Pixel 8")),
                ),
            )
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.Submit)

            assertTrue(outgoingPostStore.threads.isEmpty())
        }

    // ---- the drafts list talking to the composer ----------------------------

    @Test
    fun `DraftDeleted for the loaded draft forgets it but keeps the content`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "still mine")))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.DraftDeleted("d1"))

            assertNull(vm.uiState.value.draftId)
            assertNull(vm.uiState.value.loadedDraft)
            assertEquals("still mine", vm.textFieldState.text.toString())
        }

    @Test
    fun `DraftDeleted for the loaded draft drops the images that were deleted with it`() =
        runTest {
            val fromDraft = attachment(alt = "saved with the draft")
            val addedHere = attachment(alt = "picked just now")
            val vm = newVm()
            vm.handleEvent(
                ComposerEvent.DraftPicked(
                    draft(id = "d1", text = "pics", attachments = listOf(fromDraft), media = DraftMedia.OnThisDevice(imageCount = 1, missingCount = 0)),
                ),
            )
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(addedHere)))

            vm.handleEvent(ComposerEvent.DraftDeleted("d1"))

            // The draft's file is gone from disk; an attachment pointing at it
            // could be neither saved nor posted.
            assertEquals(listOf(addedHere), vm.uiState.value.activePost.attachments)
            assertEquals(DraftMedia.None, vm.uiState.value.draftMedia)
        }

    @Test
    fun `a quote still loading when a draft is picked never attaches`() =
        runTest {
            val slowQuote = CompletableDeferred<Result<QuotePostUi>>()
            coEvery { quotePostFetcher.fetchQuote(QUOTE.uri) } coAnswers { slowQuote.await() }
            val vm = newVm(quotePostUri = QUOTE.uri.raw)
            assertEquals(QuoteLoadStatus.Loading, vm.uiState.value.activePost.quotePostLoad)

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "no quote in this one")))
            slowQuote.complete(Result.success(QuotePostUi(ref = QUOTE, authorHandle = "bob.test", authorDisplayName = "Bob", text = "quoted")))

            assertNull(vm.uiState.value.activePost.quotePostUri)
            assertNull(vm.uiState.value.activePost.quotePostLoad)
            assertNull(
                vm.uiState.value
                    .toDraftContent("no quote in this one")
                    .posts
                    .single()
                    .quote,
            )
        }

    @Test
    fun `DraftDeleted for another draft does nothing`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "mine")))

            vm.handleEvent(ComposerEvent.DraftDeleted("other"))

            assertEquals("d1", vm.uiState.value.draftId)
        }

    @Test
    fun `SaveDraftThenOpen saves then loads the picked draft`() =
        runTest {
            val saving = CompletableDeferred<Result<String>>()
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { saving.await() }
            val vm = newVm()
            setComposerText(vm, "in progress")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.SaveDraftThenOpen(draft(id = "d2", text = "the other one")))

                assertEquals(ComposerSubmitStatus.SavingDraft, vm.uiState.value.submitStatus)
                assertEquals("in progress", vm.textFieldState.text.toString())

                saving.complete(Result.success("d1"))

                // The composer stays open on the picked draft: no DraftSaved, which would close it.
                expectNoEvents()
            }
            coVerify(exactly = 1) { draftRepository.save(match { it.posts.single().text == "in progress" }, null, false, any()) }
            assertEquals("the other one", vm.textFieldState.text.toString())
            assertEquals("d2", vm.uiState.value.draftId)
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
        }

    @Test
    fun `SaveDraftThenOpen keeps the composer as it was when the save fails`() =
        runTest {
            coEvery { draftRepository.save(any(), any(), any(), any()) } returns Result.failure(DraftError.LimitReached)
            val vm = newVm()
            setComposerText(vm, "in progress")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.SaveDraftThenOpen(draft(id = "d2", text = "the other one")))

                assertEquals(ComposerEffect.ShowDraftError(DraftError.LimitReached), awaitItem())
            }
            assertEquals("in progress", vm.textFieldState.text.toString())
            assertNull(vm.uiState.value.draftId)
        }

    @Test
    fun `SaveDraftThenOpen with nothing to save just opens the draft`() =
        runTest {
            val vm = newVm()

            vm.handleEvent(ComposerEvent.SaveDraftThenOpen(draft(id = "d2", text = "the other one")))

            coVerify(exactly = 0) { draftRepository.save(any(), any(), any(), any()) }
            assertEquals("d2", vm.uiState.value.draftId)
        }

    // ---- where a draft's images are ------------------------------------------

    @Test
    fun `adding media is refused while the draft has media elsewhere`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media()))
            vm.handleEvent(ComposerEvent.VideoPicked(mockk(relaxed = true)))
            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(mockk(relaxed = true))))

            val state = vm.uiState.value
            assertTrue(state.activePost.attachments.isEmpty())
            assertNull(state.activePost.pickedGif)
            assertNull(state.activePost.video)
            assertEquals(ELSEWHERE, state.draftMedia)
            coVerify(exactly = 0) { sharedMediaStore.copyIn(any()) }
        }

    @Test
    fun `saving keeps the other device's media`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            setComposerText(vm, "trip, edited")

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(match { it.posts.single().text == "trip, edited" }, "d1", false, any()) }
        }

    @Test
    fun `RemoveDraftMedia makes the draft this device's`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            Snapshot.sendApplyNotifications()

            vm.handleEvent(ComposerEvent.RemoveDraftMedia)

            assertEquals(DraftMedia.None, vm.uiState.value.draftMedia)
            assertTrue(vm.uiState.value.dropOtherDeviceMedia)

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))
            assertEquals(1, vm.uiState.value.activePost.attachments.size)

            vm.handleEvent(ComposerEvent.Submit)
            assertEquals(1, outgoingPostStore.threads.size)
        }

    @Test
    fun `saving after RemoveDraftMedia drops it`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            Snapshot.sendApplyNotifications()
            vm.handleEvent(ComposerEvent.RemoveDraftMedia)

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(any(), "d1", true, any()) }
            assertFalse(vm.uiState.value.dropOtherDeviceMedia)
        }

    @Test
    fun `RemoveDraftMedia counts as a change`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            Snapshot.sendApplyNotifications()
            assertTrue(vm.uiState.value.isUnchangedDraft("trip"))

            vm.handleEvent(ComposerEvent.RemoveDraftMedia)

            assertFalse(vm.uiState.value.isUnchangedDraft("trip"))
        }

    @Test
    fun `RemoveDraftMedia does nothing for a draft whose media is here`() =
        runTest {
            val here = DraftMedia.OnThisDevice(imageCount = 1, missingCount = 0)
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "pics", attachments = listOf(attachment()), media = here)))

            vm.handleEvent(ComposerEvent.RemoveDraftMedia)

            assertEquals(here, vm.uiState.value.draftMedia)
            assertFalse(vm.uiState.value.dropOtherDeviceMedia)
        }

    @Test
    fun `missing images are dropped on the next save`() =
        runTest {
            val kept = attachment()
            val vm = newVm()
            vm.handleEvent(
                ComposerEvent.DraftPicked(
                    draft(id = "d1", text = "pics", attachments = listOf(kept), media = DraftMedia.OnThisDevice(imageCount = 1, missingCount = 2)),
                ),
            )
            Snapshot.sendApplyNotifications()
            // The draft still names files that are gone, so there is something to save.
            assertFalse(vm.uiState.value.isUnchangedDraft("pics"))

            vm.handleEvent(ComposerEvent.SaveDraft)

            coVerify(exactly = 1) { draftRepository.save(match { it.posts.single().attachments == listOf(kept) }, "d1", false, any()) }
            assertEquals(DraftMedia.OnThisDevice(imageCount = 1, missingCount = 0), vm.uiState.value.draftMedia)
        }

    @Test
    fun `loading another draft resets the choice to remove media`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d1", text = "trip", media = ELSEWHERE)))
            vm.handleEvent(ComposerEvent.RemoveDraftMedia)

            vm.handleEvent(ComposerEvent.DraftPicked(draft(id = "d2", text = "other", media = ELSEWHERE)))

            assertFalse(vm.uiState.value.dropOtherDeviceMedia)
            assertEquals(ELSEWHERE, vm.uiState.value.draftMedia)
        }

    // ---- helpers -----------------------------------------------------------

    private fun draft(
        id: String,
        text: String,
        langs: List<String>? = null,
        audience: PostAudience = PostAudience.DEFAULT,
        quote: StrongRef? = null,
        linkUri: String? = null,
        attachments: List<ComposerAttachment> = emptyList(),
        media: DraftMedia = DraftMedia.None,
    ): SavedDraft =
        savedDraftFixture(
            id = id,
            text = text,
            hasQuote = quote != null,
            linkUri = linkUri,
            media = media,
            content =
                DraftContent(
                    posts =
                        persistentListOf(
                            DraftPostContent(
                                text = text,
                                quote = quote,
                                linkUri = linkUri,
                                attachments = attachments.toImmutableList(),
                                origin = 0,
                            ),
                        ),
                    langs = langs?.toImmutableList(),
                    audience = audience,
                ),
        )

    private fun attachment(alt: String = "") = ComposerAttachment(uri = mockk(relaxed = true), mimeType = "image/jpeg", alt = alt)

    private fun TestScope.setComposerText(
        vm: ComposerViewModel,
        text: String,
    ) {
        vm.textFieldState.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
    }

    private fun newVm(
        replyToUri: String? = null,
        sharedImageUri: String? = null,
        quotePostUri: String? = null,
    ): ComposerViewModel =
        ComposerViewModel(
            route = ComposerRoute(replyToUri = replyToUri, sharedImageUri = sharedImageUri, quotePostUri = quotePostUri),
            outgoingPostStore = outgoingPostStore,
            // Reply mode fetches the parent on init; these tests never need it to land.
            parentFetchSource = mockk<ParentFetchSource> { coEvery { fetchParent(any()) } coAnswers { CompletableDeferred<Nothing>().await() } },
            quotePostFetcher = quotePostFetcher,
            actorRepository = NoActors,
            localeProvider =
                object : LocaleProvider {
                    override fun primaryLanguageTag(): String = "en-US"
                },
            postAudienceDefaultRepository =
                mockk<PostAudienceDefaultRepository>(relaxed = true) {
                    every { default } returns MutableStateFlow(PostAudience.DEFAULT)
                },
            externalLinkMetadataRepository = externalLinkMetadataRepository,
            videoUploadRepository =
                object : VideoUploadRepository {
                    override fun upload(uri: Uri) = emptyFlow<VideoUploadState>()
                },
            reviewManager = mockk(relaxed = true),
            sharedMediaStore = sharedMediaStore,
            applicationScope = CoroutineScope(testDispatcher),
            currentAccountRepository =
                mockk<CurrentAccountRepository> {
                    every { account } returns
                        MutableStateFlow<CurrentAccount?>(
                            CurrentAccount(did = "did:plc:me", handle = "me.test", displayName = "Me", avatarUrl = null),
                        )
                },
            draftRepository = draftRepository,
            postEditor = mockk(relaxed = true),
        )

    private object NoActors : ActorRepository {
        override suspend fun searchTypeahead(
            query: String,
            limit: Int,
        ): Result<List<ActorUi>> = Result.success(emptyList())

        override suspend fun searchActors(
            query: String,
            cursor: String?,
            limit: Int,
        ): Result<ActorSearchPage> = error("unused")

        override fun getActor(did: String): Flow<ActorUi?> = flowOf(null)

        override fun recentActors(
            selfDid: String?,
            limit: Int,
        ): Flow<List<ActorUi>> = flowOf(emptyList())
    }

    private companion object {
        const val LINK = "https://example.com/article"
        val ELSEWHERE = DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 0, deviceName = "Google Pixel 8")
        const val GIF_LINK = "https://static.klipy.com/ii/abc/wave.gif?ww=400&hh=300"
        val QUOTE = StrongRef(cid = Cid("bafyquote"), uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"))
    }
}
