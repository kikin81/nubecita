package net.kikin.nubecita.feature.composer.impl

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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.actors.ActorRepository
import net.kikin.nubecita.core.actors.ActorSearchPage
import net.kikin.nubecita.core.moderation.PostAudienceDefaultRepository
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.data.models.KlipyMediaUiFixtures
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.data.ParentFetchSource
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.FIRST_POST_ID
import net.kikin.nubecita.feature.composer.impl.state.ParentLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ParentPostUi
import net.kikin.nubecita.feature.composer.impl.state.PasteRejection
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [ComposerViewModel] covering every scenario from
 * the unified-composer spec's "Unit-test coverage for the composer
 * state machine" requirement, **plus** the new
 * `add-composer-mention-typeahead` shape: text mutations now flow
 * through `vm.textFieldState`, not through `ComposerEvent.TextChanged`.
 *
 * Strategy: real VM, fake [PostingRepository] + [ParentFetchSource]
 * + [ActorRepository] via mockk, assert state transitions
 * via Turbine on `uiState` and effects via Turbine on `effects`. No
 * Compose harness needed — the VM is the unit under test, and
 * `TextFieldState` is JVM-friendly so we can mutate it directly.
 *
 * Coroutine setup: Dispatchers.Main is set to
 * UnconfinedTestDispatcher so `viewModelScope.launch { ... }` runs
 * inline up to the first true suspend, making state transitions
 * observable in test-time without `advanceUntilIdle()` ceremony.
 *
 * The dedicated typeahead pipeline tests (mapLatest cancellation,
 * debounce, distinctUntilChanged, NoResults vs Suggestions, error
 * collapses to Idle) live in `ComposerViewModelTypeaheadTest` (next
 * commit).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    // Shared-image (slice C): the VM resolves route.sharedImageUri through the
    // store into a ComposerAttachment, and deletes the app-owned copy on remove /
    // publish / dismiss. relaxed so delete/sweepOrphans are no-op; attachmentFor
    // is stubbed per test.
    private val sharedMediaStore = mockk<net.kikin.nubecita.core.posting.SharedMediaStore>(relaxed = true)
    private val sharedImageMockUri = mockk<android.net.Uri>(relaxed = true)

    private val postingRepository = mockk<PostingRepository>()
    private val outgoingPostStore = ForwardingOutgoingPostStore(postingRepository)
    private val parentFetchSource = mockk<ParentFetchSource>()
    private val quotePostFetcher = mockk<QuotePostFetcher>()

    // The posting identity: seeded with the handle, enriched later by the tests
    // that care.
    private val accountFlow =
        MutableStateFlow<CurrentAccount?>(
            CurrentAccount(did = "did:plc:me", handle = "me.test", displayName = "me.test", avatarUrl = null),
        )
    private val currentAccountRepository =
        mockk<CurrentAccountRepository> {
            every { account } returns accountFlow
        }

    // Default: no link preview (relaxed → fetch/downloadThumb return null). The
    // link-card tests override `fetch` per case.
    private val externalLinkMetadataRepository = mockk<ExternalLinkMetadataRepository>(relaxed = true)

    // Seeds the composer's audience from PostAudience.DEFAULT; setDefault is a
    // relaxed no-op (the save-as-default path is exercised separately).
    private val postAudienceDefaultRepository =
        mockk<PostAudienceDefaultRepository>(relaxed = true) {
            every { default } returns MutableStateFlow(PostAudience.DEFAULT)
        }

    // The typeahead repo is exercised by ComposerViewModelTypeaheadTest;
    // here we install a fake that returns empty so the snapshot
    // collector's typeahead pipeline does not interfere with the
    // assertions in this suite.
    private val actorRepository =
        object : ActorRepository {
            override suspend fun searchTypeahead(
                query: String,
                limit: Int,
            ): Result<List<net.kikin.nubecita.data.models.ActorUi>> = Result.success(emptyList())

            override suspend fun searchActors(
                query: String,
                cursor: String?,
                limit: Int,
            ): Result<ActorSearchPage> = error("unused")

            override fun getActor(did: String): kotlinx.coroutines.flow.Flow<net.kikin.nubecita.data.models.ActorUi?> = kotlinx.coroutines.flow.flowOf(null)

            override fun recentActors(
                selfDid: String?,
                limit: Int,
            ): kotlinx.coroutines.flow.Flow<List<net.kikin.nubecita.data.models.ActorUi>> = kotlinx.coroutines.flow.flowOf(emptyList())
        }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun newPostMode_initialState_isEmptyAndIdle() =
        runTest {
            val vm = newVm(replyToUri = null)

            val state = vm.uiState.value
            assertEquals("", vm.textFieldState.text.toString())
            assertEquals(0, state.activePost.graphemeCount)
            assertEquals(false, state.activePost.isOverLimit)
            assertTrue(state.activePost.attachments.isEmpty())
            assertNull(state.replyToUri)
            assertNull(state.replyParentLoad)
            assertEquals(ComposerSubmitStatus.Idle, state.submitStatus)
        }

    @Test
    fun author_isTheCurrentAccountFromTheFirstState() =
        runTest {
            val vm = newVm()

            val author = vm.uiState.value.author
            assertEquals("did:plc:me", author?.did)
            assertEquals("me.test", author?.displayName)
            assertNull(author?.avatarUrl)
        }

    @Test
    fun author_followsTheAccountWhenItsProfileLoads() =
        runTest {
            val vm = newVm()

            accountFlow.value =
                CurrentAccount(did = "did:plc:me", handle = "me.test", displayName = "Me", avatarUrl = "https://cdn/avatar")

            val author = vm.uiState.value.author
            assertEquals("Me", author?.displayName)
            assertEquals("https://cdn/avatar", author?.avatarUrl)
        }

    @Test
    fun mentionHandle_seedsTextFieldWithAtMention() =
        runTest {
            // Composing from another user's profile prefills "@handle " so the
            // FacetExtractor resolves it to a mention on submit; the cursor sits
            // after the trailing space, ready for the post body.
            val vm = newVm(mentionHandle = "alice.bsky.social")

            // Text + cursor are seeded synchronously at TextFieldState
            // construction (no snapshot flush needed to read them).
            assertEquals("@alice.bsky.social ", vm.textFieldState.text.toString())
            assertEquals("@alice.bsky.social ".length, vm.textFieldState.selection.start)
        }

    @Test
    fun mentionHandle_normalizesLeadingAtAndWhitespace() =
        runTest {
            // A caller that hands over an already-`@`-prefixed / padded handle
            // must not produce "@@alice " (which FacetExtractor wouldn't resolve).
            val vm = newVm(mentionHandle = " @alice.bsky.social ")

            assertEquals("@alice.bsky.social ", vm.textFieldState.text.toString())
        }

    @Test
    fun sharedText_seedsTextFieldVerbatim() =
        runTest {
            // A "share to Nubecita" of plain text (or a URL) seeds the composer
            // text field verbatim. (The seeded-URL → link-card path is asserted
            // separately in sharedText_url_autoLoadsLinkCardFromInitialScan.)
            val vm = newVm(sharedText = "https://example.com/article")

            assertEquals("https://example.com/article", vm.textFieldState.text.toString())
        }

    @Test
    fun sharedText_url_autoLoadsLinkCardFromInitialScan() =
        runTest {
            // The feature's payoff: a URL shared into the composer (seeded at
            // construction, NOT typed) is picked up by the existing scanner's
            // INITIAL snapshotFlow emission and resolves to a Loaded link card
            // with no user typing — the "share a link → composer with card" flow.
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()

            val vm = newVm(sharedText = EXTERNAL_URL)
            // Drive the snapshot system + scheduler so the init-launched scanner
            // collector processes the seeded text's first emission (past debounce).
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(ExternalLinkStatus.Loaded(aLinkPreview()), vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun sharedText_blankSeedsEmpty() =
        runTest {
            // A blank shared text is treated as no prefill.
            val vm = newVm(sharedText = "   ")

            assertEquals("", vm.textFieldState.text.toString())
        }

    @Test
    fun mentionHandle_takesPrecedenceOverSharedText() =
        runTest {
            // Composing from a profile (mentionHandle) is an explicit action and
            // wins over an incidental shared text if somehow both are present.
            val vm = newVm(mentionHandle = "alice.bsky.social", sharedText = "https://example.com")

            assertEquals("@alice.bsky.social ", vm.textFieldState.text.toString())
        }

    @Test
    fun mentionHandle_blank_seedsEmptyComposer() =
        runTest {
            val vm = newVm(mentionHandle = "   ")

            assertEquals("", vm.textFieldState.text.toString())
        }

    @Test
    fun replyMode_loadingPath_transitionsToLoaded() =
        runTest {
            // Gate the fetch with a CompletableDeferred so we can
            // observe the intermediate Loading state before completing
            // it. Without this, UnconfinedTestDispatcher resolves the
            // mockk return synchronously and the test would skip
            // straight to Loaded — failing to assert the spec's
            // Loading → Loaded transition.
            val parentPost = aParentPostUi()
            val gate = CompletableDeferred<Result<ParentPostUi>>()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = PARENT_URI)

            assertEquals(PARENT_URI, vm.uiState.value.replyToUri)
            assertEquals(ParentLoadStatus.Loading, vm.uiState.value.replyParentLoad)

            gate.complete(Result.success(parentPost))

            assertEquals(ParentLoadStatus.Loaded(parentPost), vm.uiState.value.replyParentLoad)
        }

    @Test
    fun replyMode_failedPath_transitionsToFailed() =
        runTest {
            val cause = ComposerError.Network(RuntimeException("dns"))
            val gate = CompletableDeferred<Result<ParentPostUi>>()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = PARENT_URI)

            assertEquals(ParentLoadStatus.Loading, vm.uiState.value.replyParentLoad)

            gate.complete(Result.failure(cause))

            assertEquals(ParentLoadStatus.Failed(cause), vm.uiState.value.replyParentLoad)
        }

    @Test
    fun replyMode_parentNotReplyable_emitsShowError() =
        runTest {
            // Threadgate defence: the parent resolved but the appview says this
            // viewer can't reply (gate changed since the user tapped reply).
            val gate = CompletableDeferred<Result<ParentPostUi>>()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = PARENT_URI)

            vm.effects.test {
                gate.complete(Result.success(aParentPostUi(canViewerReply = false)))
                assertEquals(ComposerEffect.ShowError(ComposerError.ReplyNotAllowed), awaitItem())
                cancelAndConsumeRemainingEvents()
            }
        }

    @Test
    fun replyMode_parentNotReplyable_blocksSubmit() =
        runTest {
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns
                Result.success(aParentPostUi(canViewerReply = false))

            val vm = newVm(replyToUri = PARENT_URI)
            setComposerText(vm, "a reply that should never be sent")

            vm.handleEvent(ComposerEvent.Submit)

            // The gate blocks submit: no network create, status stays Idle.
            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
        }

    @Test
    fun textChange_updatesGraphemeCountAndOverLimitFlag() =
        runTest {
            val vm = newVm(replyToUri = null)

            setComposerText(vm, "hello")
            assertEquals("hello", vm.textFieldState.text.toString())
            assertEquals(5, vm.uiState.value.activePost.graphemeCount)
            assertEquals(false, vm.uiState.value.activePost.isOverLimit)

            setComposerText(vm, "a".repeat(301))
            assertEquals(301, vm.uiState.value.activePost.graphemeCount)
            assertEquals(true, vm.uiState.value.activePost.isOverLimit)
        }

    @Test
    fun graphemeCounting_bmpEmojiCountsAsOneGrapheme() =
        runTest {
            // 🎉 — single BMP codepoint, 2 UTF-16 code units. text.length
            // would say 2; graphemeCount must say 1. (ZWJ sequences are
            // platform-Unicode-version-dependent and tested separately
            // in GraphemeCounterTest with a comment about the JVM/Android
            // skew. This test exercises the integration through the
            // VM's snapshotFlow collector using a platform-stable emoji.)
            val vm = newVm(replyToUri = null)

            setComposerText(vm, "🎉")

            assertEquals(1, vm.uiState.value.activePost.graphemeCount)
        }

    @Test
    fun addAttachments_capsAtTen() =
        runTest {
            val vm = newVm(replyToUri = null)

            vm.handleEvent(ComposerEvent.AddAttachments(List(6) { att() }))
            assertEquals(6, vm.uiState.value.activePost.attachments.size)

            // 6 + 6 = 12 requested, but the reducer caps at MAX_ATTACHMENTS (10).
            vm.handleEvent(ComposerEvent.AddAttachments(List(6) { att() }))
            assertEquals(10, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun moveAttachment_reordersPreservingOthers_andIgnoresOutOfRangeOrNoOp() =
        runTest {
            val vm = newVm(replyToUri = null)
            val a = att()
            val b = att()
            val c = att()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(a, b, c)))

            // Move first to last: [a, b, c] -> [b, c, a].
            vm.handleEvent(ComposerEvent.MoveAttachment(FIRST_POST_ID, from = 0, to = 2))
            assertEquals(
                listOf(b, c, a),
                vm.uiState.value.activePost.attachments
                    .toList(),
            )

            // Out-of-range and no-op moves are silently ignored.
            vm.handleEvent(ComposerEvent.MoveAttachment(FIRST_POST_ID, from = 0, to = 99))
            vm.handleEvent(ComposerEvent.MoveAttachment(FIRST_POST_ID, from = 1, to = 1))
            assertEquals(
                listOf(b, c, a),
                vm.uiState.value.activePost.attachments
                    .toList(),
            )
        }

    @Test
    fun openAltEditor_setsTarget_closeClears_andOutOfRangeIgnored() =
        runTest {
            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att(), att(), att())))

            vm.handleEvent(ComposerEvent.OpenAltEditor(FIRST_POST_ID, 2))
            assertEquals(
                2,
                vm.uiState.value.altEditTarget
                    ?.index,
            )

            vm.handleEvent(ComposerEvent.CloseAltEditor)
            assertNull(vm.uiState.value.altEditTarget)

            vm.handleEvent(ComposerEvent.OpenAltEditor(FIRST_POST_ID, 99))
            assertNull(vm.uiState.value.altEditTarget)
        }

    @Test
    fun setAltText_updatesOnlyThatPhoto_andPersistsAcrossReorder() =
        runTest {
            val vm = newVm(replyToUri = null)
            val a = att()
            val b = att()
            val c = att()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(a, b, c)))

            vm.handleEvent(ComposerEvent.SetAltText(FIRST_POST_ID, index = 1, text = "the middle one"))
            assertEquals(
                listOf("", "the middle one", ""),
                vm.uiState.value.activePost.attachments
                    .map { it.alt },
            )

            // Reorder the described photo to the front — its alt rides along.
            vm.handleEvent(ComposerEvent.MoveAttachment(FIRST_POST_ID, from = 1, to = 0))
            assertEquals(
                "the middle one",
                vm.uiState.value.activePost.attachments[0]
                    .alt,
            )
        }

    @Test
    fun galleryRequiresAltOnEveryPhoto_butImagesDoNot() =
        runTest {
            val vm = newVm(replyToUri = null)

            // 4 images, all blank alt — an images embed, not gated.
            vm.handleEvent(ComposerEvent.AddAttachments(List(4) { att() }))
            assertFalse(vm.uiState.value.activePost.isGalleryMissingAlt)

            // 5th image promotes to a gallery → now every photo needs alt.
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))
            assertTrue(vm.uiState.value.activePost.isGalleryMissingAlt)

            // Submit is gated: with a blank-alt gallery, Submit is a no-op.
            vm.handleEvent(ComposerEvent.Submit)
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)

            // Describe all 5 → gate lifts.
            repeat(5) { i -> vm.handleEvent(ComposerEvent.SetAltText(FIRST_POST_ID, index = i, text = "desc $i")) }
            assertFalse(vm.uiState.value.activePost.isGalleryMissingAlt)
        }

    @Test
    fun demotingGalleryBelowFive_liftsTheAltGate() =
        runTest {
            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.AddAttachments(List(5) { att() }))
            assertTrue(vm.uiState.value.activePost.isGalleryMissingAlt)

            // Remove one → 4 images (images embed) → no longer gated, even blank.
            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0))
            assertFalse(vm.uiState.value.activePost.isGalleryMissingAlt)
        }

    @Test
    fun removeAttachment_removesAtIndex_andSilentlyIgnoresInvalidIndex() =
        runTest {
            val vm = newVm(replyToUri = null)
            val first = att()
            val second = att()
            val third = att()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(first, second, third)))

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 1))

            assertEquals(2, vm.uiState.value.activePost.attachments.size)
            assertEquals(
                listOf(first, third),
                vm.uiState.value.activePost.attachments
                    .toList(),
            )

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 99))
            assertEquals(2, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun submit_handsTheDraftToTheStore_andEmitsSubmitted() =
        runTest {
            coEvery {
                postingRepository.createPost(text = "hello", attachments = emptyList(), replyTo = null)
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/new"))

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "hello")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.Submit)
                assertEquals(ComposerEffect.Submitted, awaitItem())
                cancelAndConsumeRemainingEvents()
            }
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            val thread = outgoingPostStore.threads.single()
            assertEquals("hello", thread.posts.single().text)
            assertEquals(null, thread.replyToUri)
        }

    @Test
    fun submit_closesWithoutWaitingForTheServer() =
        runTest {
            // The send runs in the store; a slow or failing createPost no longer
            // holds the composer open. Failures surface on the outgoing post card.
            val gate = CompletableDeferred<Result<AtUri>>()
            coEvery {
                postingRepository.createPost(text = "hi", attachments = emptyList(), replyTo = null)
            } coAnswers { gate.await() }

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "hi")
            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            gate.complete(Result.failure(ComposerError.Network(RuntimeException("offline"))))
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
        }

    @Test
    fun submit_isNoOp_whenOverLimit() =
        runTest {
            val vm = newVm(replyToUri = null)
            setComposerText(vm, "a".repeat(301))
            assertEquals(true, vm.uiState.value.activePost.isOverLimit)

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
        }

    @Test
    fun `post is disabled while over the byte limit`() =
        runTest {
            val vm = newVm(replyToUri = null)
            // 300 graphemes of 11 bytes each (a letter + five combining accents): within
            // the grapheme limit, 3,300 bytes. (Not the family emoji: the JVM BreakIterator splits ZWJ sequences.)
            setComposerText(vm, "a\u0301\u0301\u0301\u0301\u0301".repeat(300))
            assertEquals(300, vm.uiState.value.activePost.graphemeCount)
            assertEquals(true, vm.uiState.value.activePost.isOverLimit)

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
        }

    @Test
    fun submit_isNoOp_whenReplyParentNotLoaded() =
        runTest {
            val gate = CompletableDeferred<Result<ParentPostUi>>()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = PARENT_URI)
            setComposerText(vm, "ok")
            assertEquals(ParentLoadStatus.Loading, vm.uiState.value.replyParentLoad)

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
            gate.complete(Result.failure(RuntimeException("test cleanup")))
        }

    @Test
    fun submit_twice_handsOffOnce() =
        runTest {
            coEvery {
                postingRepository.createPost(text = "ok", attachments = emptyList(), replyTo = null)
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/once"))

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "ok")
            vm.handleEvent(ComposerEvent.Submit)
            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(1, outgoingPostStore.threads.size)
        }

    @Test
    fun submit_attachmentOnly_succeedsEvenWithBlankText() =
        runTest {
            // Image-only post path: text is blank but attachments are
            // non-empty. canSubmit's hasContent gate must accept this
            // (otherwise users couldn't post photos without captions).
            val newPostUri = AtUri("at://did:plc:me/app.bsky.feed.post/photo")
            val attachment = att()
            coEvery {
                postingRepository.createPost(text = "", attachments = listOf(attachment), replyTo = null)
            } returns Result.success(newPostUri)

            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment)))
            assertTrue(vm.textFieldState.text.isBlank())
            assertEquals(1, vm.uiState.value.activePost.attachments.size)

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
        }

    @Test
    fun draftMutations_areIgnored_afterHandoff() =
        runTest {
            // Once the post is handed to the store the composer is closing; the
            // draft is frozen so the UI can't diverge from what's being posted.
            coEvery {
                postingRepository.createPost(text = "snapshot", attachments = emptyList(), replyTo = null)
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/snap"))

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "snapshot")
            vm.handleEvent(ComposerEvent.Submit)
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))
            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0))

            assertEquals(0, vm.uiState.value.activePost.attachments.size)
            assertEquals(
                0,
                outgoingPostStore.threads
                    .single()
                    .posts
                    .single()
                    .attachments.size,
            )
        }

    @Test
    fun replyMode_submitCarriesParentAndRootRefs() =
        runTest {
            val parentPost = aParentPostUi()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns Result.success(parentPost)
            val newPostUri = AtUri("at://did:plc:me/app.bsky.feed.post/reply")
            coEvery {
                postingRepository.createPost(
                    text = "reply",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentPost.parentRef, root = parentPost.rootRef),
                )
            } returns Result.success(newPostUri)

            val vm = newVm(replyToUri = PARENT_URI)
            setComposerText(vm, "reply")
            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            coVerify {
                postingRepository.createPost(
                    text = "reply",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentPost.parentRef, root = parentPost.rootRef),
                )
            }
        }

    @Test
    fun replyMode_draftCarriesReplyToUri() =
        // Pin: the draft must carry the route's replyToUri so the reply lands
        // under its parent and the parent's reply count goes up.
        runTest {
            val parentPost = aParentPostUi()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns Result.success(parentPost)
            coEvery {
                postingRepository.createPost(
                    text = "reply",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentPost.parentRef, root = parentPost.rootRef),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/reply"))

            val vm = newVm(replyToUri = PARENT_URI)
            setComposerText(vm, "reply")
            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(PARENT_URI, outgoingPostStore.threads.single().replyToUri)
        }

    @Test
    fun initialState_hasNullSelectedLangs() =
        runTest {
            val vm = newVm(replyToUri = null)
            assertEquals(null, vm.uiState.value.selectedLangs)
        }

    @Test
    fun deviceLocaleTag_reflectsInjectedLocaleProvider() {
        val vm = newVm(replyToUri = null, deviceLocaleTag = "ja-JP")
        assertEquals("ja-JP", vm.deviceLocaleTag)
    }

    @Test
    fun languageSelectionConfirmed_singleTag_updatesState() =
        runTest {
            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.LanguageSelectionConfirmed(tags = listOf("ja-JP")))
            assertEquals(listOf("ja-JP"), vm.uiState.value.selectedLangs)
        }

    @Test
    fun languageSelectionConfirmed_multipleTags_updatesState() =
        runTest {
            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.LanguageSelectionConfirmed(tags = listOf("ja-JP", "en-US", "es-MX")))
            assertEquals(listOf("ja-JP", "en-US", "es-MX"), vm.uiState.value.selectedLangs)
        }

    @Test
    fun languageSelectionConfirmed_emptyList_isHonoredAsExplicitOverride() =
        runTest {
            // Explicit empty != null. Caller is saying "I want no langs
            // on this post"; reducer must honor that distinct from the
            // no-touch null state.
            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.LanguageSelectionConfirmed(tags = emptyList()))
            assertEquals(emptyList<String>(), vm.uiState.value.selectedLangs)
        }

    @Test
    fun languageSelectionConfirmed_overCap_isNoOp() =
        runTest {
            // The picker UI defends with disabled checkboxes; the
            // reducer defends defensively for any caller that bypasses
            // the UI or sends a malformed event.
            val vm = newVm(replyToUri = null)
            val before = vm.uiState.value.selectedLangs
            vm.handleEvent(
                ComposerEvent.LanguageSelectionConfirmed(tags = listOf("a", "b", "c", "d")),
            )
            assertEquals(before, vm.uiState.value.selectedLangs)
        }

    @Test
    fun submit_withNullSelectedLangs_callsCreatePostWithNullLangs() =
        runTest {
            coEvery {
                postingRepository.createPost(
                    text = any(),
                    attachments = any(),
                    replyTo = any(),
                    langs = any(),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/lang"))
            val vm = newVm(replyToUri = null)
            setComposerText(vm, "hello")
            vm.handleEvent(ComposerEvent.Submit)
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            coVerify {
                postingRepository.createPost(
                    text = "hello",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = null,
                )
            }
        }

    @Test
    fun submit_withExplicitSelectedLangs_callsCreatePostWithThoseLangs() =
        runTest {
            coEvery {
                postingRepository.createPost(
                    text = any(),
                    attachments = any(),
                    replyTo = any(),
                    langs = any(),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/lang"))
            val vm = newVm(replyToUri = null)
            setComposerText(vm, "konnichiwa")
            vm.handleEvent(ComposerEvent.LanguageSelectionConfirmed(tags = listOf("ja-JP", "en-US")))
            vm.handleEvent(ComposerEvent.Submit)
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            coVerify {
                postingRepository.createPost(
                    text = "konnichiwa",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = listOf("ja-JP", "en-US"),
                )
            }
        }

    // ---------- audience (nubecita-33bw.5) ----------

    @Test
    fun audienceSelectionConfirmed_updatesState() =
        runTest {
            val vm = newVm(replyToUri = null)
            val audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false)

            vm.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault = false))

            assertEquals(audience, vm.uiState.value.audience)
        }

    @Test
    fun initialAudience_isSeededFromTheSyncedDefault() =
        runTest {
            val saved =
                PostAudience(ReplyAudience.Combination(followers = true, following = false, mentioned = false), allowQuotes = false)
            every { postAudienceDefaultRepository.default } returns MutableStateFlow(saved)

            val vm = newVm(replyToUri = null)

            assertEquals(saved, vm.uiState.value.audience)
        }

    @Test
    fun submit_passesSelectedAudienceToCreatePost() =
        runTest {
            val audience = PostAudience(ReplyAudience.Nobody, allowQuotes = true)
            coEvery {
                postingRepository.createPost(text = "hi", attachments = emptyList(), replyTo = null, langs = null, audience = audience)
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/x"))

            val vm = newVm(replyToUri = null)
            vm.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault = false))
            setComposerText(vm, "hi")
            vm.handleEvent(ComposerEvent.Submit)

            coVerify {
                postingRepository.createPost(text = "hi", attachments = emptyList(), replyTo = null, langs = null, audience = audience)
            }
        }

    @Test
    fun audienceSelectionConfirmed_withSaveAsDefault_persistsTheDefault() =
        runTest {
            val audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false)
            val vm = newVm(replyToUri = null)

            vm.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault = true))

            coVerify { postAudienceDefaultRepository.setDefault(audience) }
        }

    @Test
    fun saveAsDefaultFailure_emitsShowAudienceSaveError() =
        runTest {
            val audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false)
            coEvery { postAudienceDefaultRepository.setDefault(audience) } throws RuntimeException("offline")
            val vm = newVm(replyToUri = null)

            vm.effects.test {
                vm.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault = true))
                assertEquals(ComposerEffect.ShowAudienceSaveError, awaitItem())
            }
        }

    // ---------- harness ----------

    @Test
    fun quoteMode_loadingPath_transitionsToLoaded() =
        runTest {
            val quote = aQuotePostUi()
            val gate = CompletableDeferred<Result<QuotePostUi>>()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)

            assertEquals(QUOTE_URI, vm.uiState.value.activePost.quotePostUri)
            assertEquals(QuoteLoadStatus.Loading, vm.uiState.value.activePost.quotePostLoad)

            gate.complete(Result.success(quote))

            assertEquals(QuoteLoadStatus.Loaded(quote), vm.uiState.value.activePost.quotePostLoad)
        }

    @Test
    fun quoteMode_failedPath_transitionsToFailed() =
        runTest {
            val cause = ComposerError.Network(RuntimeException("dns"))
            val gate = CompletableDeferred<Result<QuotePostUi>>()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)

            assertEquals(QuoteLoadStatus.Loading, vm.uiState.value.activePost.quotePostLoad)

            gate.complete(Result.failure(cause))

            assertEquals(QuoteLoadStatus.Failed(cause), vm.uiState.value.activePost.quotePostLoad)
        }

    @Test
    fun quoteMode_retry_afterFailure_reloads() =
        runTest {
            val quote = aQuotePostUi()
            var calls = 0
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers {
                if (calls++ == 0) {
                    Result.failure(ComposerError.Network(RuntimeException("dns")))
                } else {
                    Result.success(quote)
                }
            }

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            assertTrue(vm.uiState.value.activePost.quotePostLoad is QuoteLoadStatus.Failed)

            vm.handleEvent(ComposerEvent.RetryQuoteLoad(FIRST_POST_ID))

            assertEquals(QuoteLoadStatus.Loaded(quote), vm.uiState.value.activePost.quotePostLoad)
        }

    @Test
    fun quoteMode_dismiss_clearsQuote() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(aQuotePostUi())

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            assertTrue(vm.uiState.value.activePost.quotePostLoad is QuoteLoadStatus.Loaded)

            vm.handleEvent(ComposerEvent.RemoveQuote(FIRST_POST_ID))

            assertNull(vm.uiState.value.activePost.quotePostUri)
            assertNull(vm.uiState.value.activePost.quotePostLoad)
        }

    @Test
    fun quoteMode_emptyTextQuote_submits_passingQuoteRef() =
        runTest {
            val quote = aQuotePostUi()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(quote)
            coEvery {
                postingRepository.createPost(
                    text = any(),
                    attachments = any(),
                    replyTo = any(),
                    langs = any(),
                    audience = any(),
                    quote = any(),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/new"))

            // No text, no attachments — the loaded quote is the only content.
            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            vm.handleEvent(ComposerEvent.Submit)

            coVerify(exactly = 1) {
                postingRepository.createPost(
                    text = "",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = any(),
                    audience = any(),
                    quote = quote.ref,
                )
            }
        }

    @Test
    fun quoteMode_blocksSubmit_whileQuoteStillLoading() =
        runTest {
            val gate = CompletableDeferred<Result<QuotePostUi>>()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            setComposerText(vm, "some text")

            // Quote still Loading — submit must be blocked even with text present.
            vm.handleEvent(ComposerEvent.Submit)

            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
        }

    @Test
    fun quoteMode_notQuotable_emitsShowError() =
        runTest {
            val gate = CompletableDeferred<Result<QuotePostUi>>()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers { gate.await() }

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)

            vm.effects.test {
                gate.complete(Result.success(aQuotePostUi(canViewerQuote = false)))
                assertEquals(ComposerEffect.ShowError(ComposerError.QuoteNotAllowed), awaitItem())
                cancelAndConsumeRemainingEvents()
            }
        }

    @Test
    fun quoteMode_notQuotable_blocksSubmit() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns
                Result.success(aQuotePostUi(canViewerQuote = false))

            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            setComposerText(vm, "trying to quote a gated post")

            vm.handleEvent(ComposerEvent.Submit)

            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any()) }
        }

    @Test
    fun replyAndQuote_bothPassedToCreatePost() =
        runTest {
            val parent = aParentPostUi()
            val quote = aQuotePostUi()
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns Result.success(parent)
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(quote)
            coEvery {
                postingRepository.createPost(
                    text = any(),
                    attachments = any(),
                    replyTo = any(),
                    langs = any(),
                    audience = any(),
                    quote = any(),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/new"))

            val vm = newVm(replyToUri = PARENT_URI, quotePostUri = QUOTE_URI)
            setComposerText(vm, "reply and quote at once")
            vm.handleEvent(ComposerEvent.Submit)

            // reply (threading) and embed (quote) are independent — both reach createPost.
            coVerify(exactly = 1) {
                postingRepository.createPost(
                    text = "reply and quote at once",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parent.parentRef, root = parent.rootRef),
                    langs = any(),
                    audience = any(),
                    quote = quote.ref,
                )
            }
        }

    @Test
    fun pasteLink_resolves_attachesQuote_andStripsUrl() =
        runTest {
            val quote = aQuotePostUi()
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(quote)

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "look $QUOTE_WEB_URL nice")

            assertEquals(QUOTE_URI, vm.uiState.value.activePost.quotePostUri)
            assertEquals(QuoteLoadStatus.Loaded(quote), vm.uiState.value.activePost.quotePostLoad)
            // URL stripped from the field on successful resolution.
            assertFalse(
                vm.textFieldState.text
                    .toString()
                    .contains("bsky.app"),
                "pasted URL should be stripped once the quote loads",
            )
        }

    @Test
    fun pasteLink_failedResolve_keepsUrl_andShowsFailedState() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns
                Result.failure(ComposerError.Network(RuntimeException("dns")))

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "look $QUOTE_WEB_URL nice")

            assertTrue(vm.uiState.value.activePost.quotePostLoad is QuoteLoadStatus.Failed)
            // URL left intact so the user doesn't lose it on a failed resolve.
            assertTrue(
                vm.textFieldState.text
                    .toString()
                    .contains(QUOTE_WEB_URL),
            )
        }

    @Test
    fun pasteLink_gatedPost_rejectsAttach_keepsUrl_andEmitsError() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns
                Result.success(aQuotePostUi(canViewerQuote = false))

            val vm = newVm(replyToUri = null)

            vm.effects.test {
                setComposerText(vm, "look $QUOTE_WEB_URL nice")
                assertEquals(ComposerEffect.ShowError(ComposerError.QuoteNotAllowed), awaitItem())
                cancelAndConsumeRemainingEvents()
            }
            // Reject: no quote attached, URL left as plain text.
            assertNull(vm.uiState.value.activePost.quotePostUri)
            assertNull(vm.uiState.value.activePost.quotePostLoad)
            assertTrue(
                vm.textFieldState.text
                    .toString()
                    .contains(QUOTE_WEB_URL),
            )
        }

    @Test
    fun pasteLink_ignoredWhileQuoteAlreadyAttached() =
        runTest {
            // A quote is already attached via the route; a pasted second link is
            // ignored (one quote max).
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(aQuotePostUi())
            val vm = newVm(replyToUri = null, quotePostUri = QUOTE_URI)
            assertTrue(vm.uiState.value.activePost.quotePostLoad is QuoteLoadStatus.Loaded)

            setComposerText(vm, "another at://did:plc:carol/app.bsky.feed.post/other here")

            // Still the original quote — the second link was not attached.
            assertEquals(QUOTE_URI, vm.uiState.value.activePost.quotePostUri)
        }

    @Test
    fun pasteLink_afterRejectThenManualDelete_canBeReattached() =
        runTest {
            // First resolve is gated → rejected (URL kept, link remembered).
            // After the user deletes the URL and pastes it again, it must be
            // re-detected (attemptedQuoteLinks forgets links absent from the text).
            var calls = 0
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } coAnswers {
                if (calls++ == 0) {
                    Result.success(aQuotePostUi(canViewerQuote = false))
                } else {
                    Result.success(aQuotePostUi())
                }
            }

            val vm = newVm(replyToUri = null)
            setComposerText(vm, "look $QUOTE_WEB_URL nice")
            // Rejected: no quote, URL still in text, link remembered.
            assertNull(vm.uiState.value.activePost.quotePostUri)

            // User clears the field (deletes the URL) → set is pruned.
            setComposerText(vm, "")
            // Pastes it again → re-detected and now resolves.
            setComposerText(vm, "$QUOTE_WEB_URL again")

            assertEquals(QUOTE_URI, vm.uiState.value.activePost.quotePostUri)
            assertTrue(vm.uiState.value.activePost.quotePostLoad is QuoteLoadStatus.Loaded)
        }

    // ---- Paste-a-link external card (nubecita-gfli.2) ----

    @Test
    fun externalUrl_typed_fetchesAndShowsCard() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()

            setComposerText(vm, "look at $EXTERNAL_URL")

            assertEquals(ExternalLinkStatus.Loaded(aLinkPreview()), vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun quoteLink_doesNotProduceExternalCard() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(any()) } returns Result.success(aQuotePostUi())
            val vm = newVm()

            setComposerText(vm, QUOTE_WEB_URL)

            // The bsky.app post link is a quote, never an external card.
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
            coVerify(exactly = 0) { externalLinkMetadataRepository.fetch(any()) }
        }

    @Test
    fun imagesPresent_suppressExternalFetch() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))

            setComposerText(vm, "look at $EXTERNAL_URL")

            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
            coVerify(exactly = 0) { externalLinkMetadataRepository.fetch(any()) }
        }

    @Test
    fun addingImages_clearsLoadedCard() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()
            setComposerText(vm, EXTERNAL_URL)
            assertTrue(vm.uiState.value.activePost.externalLink is ExternalLinkStatus.Loaded)

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))

            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun removingImages_restoresCard() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()
            setComposerText(vm, EXTERNAL_URL) // card loaded
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att()))) // cleared + forgotten
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0)) // re-scan restores it

            assertTrue(vm.uiState.value.activePost.externalLink is ExternalLinkStatus.Loaded)
        }

    @Test
    fun manualDismiss_memoizes_noRepop() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()
            setComposerText(vm, EXTERNAL_URL)
            vm.handleEvent(ComposerEvent.RemoveExternalLink(FIRST_POST_ID))
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)

            // The same URL still in the text must NOT re-pop after a manual dismiss.
            setComposerText(vm, "$EXTERNAL_URL still here")

            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun failedFetch_silentlyReturnsToIdle() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns null
            val vm = newVm()

            setComposerText(vm, EXTERNAL_URL)

            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun lateFetchAfterImagesAttached_doesNotShowCard() =
        runTest {
            val gate = CompletableDeferred<LinkPreview?>()
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } coAnswers { gate.await() }
            val vm = newVm()

            setComposerText(vm, EXTERNAL_URL) // Loading; fetch suspended at the gate
            assertTrue(vm.uiState.value.activePost.externalLink is ExternalLinkStatus.Loading)

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att()))) // cancels the fetch
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)

            gate.complete(aLinkPreview()) // late — but the job was cancelled
            advanceUntilIdle()

            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun gifPicked_setsPickedGif_andClearsALoadedLinkCard() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()
            setComposerText(vm, "look at $EXTERNAL_URL")
            assertTrue(vm.uiState.value.activePost.externalLink is ExternalLinkStatus.Loaded)

            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))
            advanceUntilIdle()

            assertEquals(
                "cat",
                vm.uiState.value.activePost.pickedGif
                    ?.slug,
            )
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)
        }

    @Test
    fun removeGif_reScansTextAndRestoresTheLinkCard() =
        runTest {
            coEvery { externalLinkMetadataRepository.fetch(EXTERNAL_URL) } returns aLinkPreview()
            val vm = newVm()
            setComposerText(vm, "look at $EXTERNAL_URL")
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))
            advanceUntilIdle()
            assertEquals(ExternalLinkStatus.Idle, vm.uiState.value.activePost.externalLink)

            vm.handleEvent(ComposerEvent.RemoveGif(FIRST_POST_ID))
            advanceUntilIdle()

            assertNull(vm.uiState.value.activePost.pickedGif)
            assertTrue(vm.uiState.value.activePost.externalLink is ExternalLinkStatus.Loaded)
        }

    @Test
    fun gifPicked_isIgnored_whenPhotosAlreadyAttached() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))

            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))
            advanceUntilIdle()

            assertNull(vm.uiState.value.activePost.pickedGif)
            assertEquals(1, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun removeGif_clearsPickedGif() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))

            vm.handleEvent(ComposerEvent.RemoveGif(FIRST_POST_ID))
            advanceUntilIdle()

            assertNull(vm.uiState.value.activePost.pickedGif)
        }

    @Test
    fun addAttachments_whileGifPicked_isIgnored() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(att())))
            advanceUntilIdle()

            assertEquals(0, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun submit_withPickedGif_postsStaticKlipyExternalEmbed() =
        runTest {
            val captured = mutableListOf<LinkPreview?>()
            coEvery {
                postingRepository.createPost(
                    text = any(),
                    attachments = any(),
                    replyTo = any(),
                    langs = any(),
                    audience = any(),
                    quote = any(),
                    external = captureNullable(captured),
                )
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/gif"))

            val vm = newVm()
            vm.handleEvent(
                ComposerEvent.GifPicked(
                    KlipyMediaUiFixtures.media(slug = "cat", embedWidth = 480, embedHeight = 360),
                ),
            )
            vm.handleEvent(ComposerEvent.Submit)
            advanceUntilIdle()

            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
            val external = captured.last() ?: error("createPost external was null")
            assertTrue(external.uri.startsWith("https://static.klipy.com/ii/"))
            assertTrue(external.uri.contains("ww=480"))
            assertTrue(external.uri.contains("hh=360"))
            assertEquals("https://static.klipy.com/ii/preview/cat.webp", external.imageUrl)
        }

    private fun aLinkPreview(): LinkPreview =
        LinkPreview(
            uri = EXTERNAL_URL,
            title = "Example Title",
            description = "An example page.",
            imageUrl = "https://cardyb.bsky.app/v1/image?url=x",
        )

    // --- shared image (slice C) ---------------------------------------------

    private fun sharedImageAttachment() =
        net.kikin.nubecita.core.posting
            .ComposerAttachment(uri = sharedImageMockUri, mimeType = "image/jpeg")

    @Test
    fun sharedImageUri_resolvesAndSeedsAttachment() =
        runTest {
            coEvery { sharedMediaStore.attachmentFor("file:///data/a.jpg") } returns sharedImageAttachment()

            val vm = newVm(sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()

            assertEquals(
                listOf(sharedImageAttachment()),
                vm.uiState.value.activePost.attachments
                    .toList(),
            )
        }

    @Test
    fun sharedImageUri_gone_seedsNoAttachment() =
        runTest {
            // Graceful missing-file: the copy was evicted / the route is stale.
            coEvery { sharedMediaStore.attachmentFor(any()) } returns null

            val vm = newVm(sharedImageUri = "file:///data/gone.jpg")
            advanceUntilIdle()

            assertEquals(0, vm.uiState.value.activePost.attachments.size)
        }

    @Test
    fun sharedImageWithSharedText_imageAttachedAndCaptionSeeded() =
        runTest {
            coEvery { sharedMediaStore.attachmentFor(any()) } returns sharedImageAttachment()

            val vm = newVm(sharedText = "look at this", sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()

            // Both coexist: the image is attached (not dropped for the text) and
            // the caption seeds the field.
            assertEquals(1, vm.uiState.value.activePost.attachments.size)
            assertEquals("look at this", vm.textFieldState.text.toString())
        }

    @Test
    fun removingSharedImage_deletesTheAppOwnedCopy() =
        runTest {
            coEvery { sharedMediaStore.attachmentFor(any()) } returns sharedImageAttachment()
            val vm = newVm(sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0))
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(sharedImageMockUri) }
        }

    @Test
    fun submit_handsTheSharedImageCopyToTheStore_insteadOfDeletingIt() =
        runTest {
            // The upload still needs the copy after the composer closes; the store
            // deletes it once the post is sent or discarded.
            coEvery { sharedMediaStore.attachmentFor(any()) } returns sharedImageAttachment()
            coEvery {
                postingRepository.createPost(text = any(), attachments = any(), replyTo = any())
            } returns Result.success(AtUri("at://did:plc:me/app.bsky.feed.post/new"))

            val vm = newVm(sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()
            vm.handleEvent(ComposerEvent.Submit)
            ComposerViewModel::class.java
                .getDeclaredMethod("onCleared")
                .apply { isAccessible = true }
                .invoke(vm)
            advanceUntilIdle()

            assertEquals(listOf(sharedImageMockUri), outgoingPostStore.threads.single().ownedCopyUris)
            coVerify(exactly = 0) { sharedMediaStore.delete(sharedImageMockUri) }
        }

    @Test
    fun onCleared_deletesSharedImageCopy_whenNotPublished() =
        runTest {
            coEvery { sharedMediaStore.attachmentFor(any()) } returns sharedImageAttachment()
            val vm = newVm(sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()

            // onCleared is protected; invoke it the way the ViewModelStore would.
            ComposerViewModel::class.java
                .getDeclaredMethod("onCleared")
                .apply { isAccessible = true }
                .invoke(vm)
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(sharedImageMockUri) }
        }

    // --- pasted images ------------------------------------------------------

    /**
     * Stubs one pasted `content://` source: the store copies it to an app-owned
     * file whose attachment carries [mimeType]. Returns (source, copy).
     */
    private fun stubPastedImage(
        name: String,
        mimeType: String = "image/jpeg",
    ): Pair<android.net.Uri, android.net.Uri> {
        val source = mockk<android.net.Uri>(relaxed = true)
        val copy = mockk<android.net.Uri>(relaxed = true)
        every { copy.toString() } returns "file:///copies/$name"
        coEvery { sharedMediaStore.copyIn(source) } returns copy
        coEvery { sharedMediaStore.attachmentFor("file:///copies/$name") } returns
            ComposerAttachment(uri = copy, mimeType = mimeType)
        return source to copy
    }

    @Test
    fun pasteImages_attachesTheAppOwnedCopy() =
        runTest {
            val (source, copy) = stubPastedImage("a.jpg")
            val vm = newVm()

            vm.effects.test {
                vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
                advanceUntilIdle()

                assertEquals(
                    listOf(copy),
                    vm.uiState.value.activePost.attachments
                        .map { it.uri },
                )
                expectNoEvents()
            }
        }

    @Test
    fun pasteImages_unreadable_reportsAndAttachesNothing() =
        runTest {
            val source = mockk<android.net.Uri>(relaxed = true)
            coEvery { sharedMediaStore.copyIn(source) } returns null
            val vm = newVm()

            vm.effects.test {
                vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
                advanceUntilIdle()

                assertEquals(ComposerEffect.PasteNotAdded(PasteRejection.Unreadable), awaitItem())
                assertEquals(0, vm.uiState.value.activePost.attachments.size)
            }
        }

    @Test
    fun pasteImages_gif_isRejectedAndItsCopyDeleted() =
        runTest {
            val (source, copy) = stubPastedImage("a.gif", mimeType = "image/gif")
            val vm = newVm()

            vm.effects.test {
                vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
                advanceUntilIdle()

                assertEquals(ComposerEffect.PasteNotAdded(PasteRejection.Gif), awaitItem())
                assertEquals(0, vm.uiState.value.activePost.attachments.size)
            }
            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun pasteImages_overTheCap_attachesWhatFitsAndDeletesTheRest() =
        runTest {
            val vm = newVm()
            val existing =
                List(ComposerViewModel.MAX_ATTACHMENTS - 1) {
                    ComposerAttachment(uri = mockk(relaxed = true), mimeType = "image/jpeg")
                }
            vm.handleEvent(ComposerEvent.AddAttachments(existing))
            val (firstSource, firstCopy) = stubPastedImage("1.jpg")
            val (secondSource, secondCopy) = stubPastedImage("2.jpg")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(firstSource, secondSource)))
                advanceUntilIdle()

                assertEquals(ComposerEffect.PasteNotAdded(PasteRejection.LimitReached), awaitItem())
                assertEquals(ComposerViewModel.MAX_ATTACHMENTS, vm.uiState.value.activePost.attachments.size)
                assertEquals(
                    firstCopy,
                    vm.uiState.value.activePost.attachments
                        .last()
                        .uri,
                )
            }
            coVerify { sharedMediaStore.delete(secondCopy) }
            coVerify(exactly = 0) { sharedMediaStore.delete(firstCopy) }
        }

    @Test
    fun pasteImages_withGifAttached_isRejected() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.GifPicked(KlipyMediaUiFixtures.media(slug = "cat")))
            val (source, copy) = stubPastedImage("a.jpg")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
                advanceUntilIdle()

                assertEquals(ComposerEffect.PasteNotAdded(PasteRejection.OtherMediaAttached), awaitItem())
                assertEquals(0, vm.uiState.value.activePost.attachments.size)
            }
            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun pasteImages_copyThatCannotResolve_isDeleted() =
        runTest {
            val source = mockk<android.net.Uri>(relaxed = true)
            val copy = mockk<android.net.Uri>(relaxed = true)
            every { copy.toString() } returns "file:///copies/odd"
            coEvery { sharedMediaStore.copyIn(source) } returns copy
            coEvery { sharedMediaStore.attachmentFor("file:///copies/odd") } returns null
            val vm = newVm()

            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun onCleared_midPaste_deletesTheCopiesMadeSoFar() =
        runTest {
            val (firstSource, firstCopy) = stubPastedImage("1.jpg")
            val secondSource = mockk<android.net.Uri>(relaxed = true)
            val neverFinishes = CompletableDeferred<android.net.Uri?>()
            coEvery { sharedMediaStore.copyIn(secondSource) } coAnswers { neverFinishes.await() }
            val vm = newVm()
            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(firstSource, secondSource)))
            advanceUntilIdle()

            ComposerViewModel::class.java
                .getDeclaredMethod("onCleared")
                .apply { isAccessible = true }
                .invoke(vm)
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(firstCopy) }
        }

    @Test
    fun removingPastedImage_deletesItsCopy() =
        runTest {
            val (source, copy) = stubPastedImage("a.jpg")
            val vm = newVm()
            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
            advanceUntilIdle()

            vm.handleEvent(ComposerEvent.RemoveAttachment(FIRST_POST_ID, 0))
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(copy) }
        }

    @Test
    fun onCleared_deletesEveryPastedAndSharedCopy() =
        runTest {
            coEvery { sharedMediaStore.attachmentFor("file:///data/a.jpg") } returns sharedImageAttachment()
            val (source, pastedCopy) = stubPastedImage("b.jpg")
            val vm = newVm(sharedImageUri = "file:///data/a.jpg")
            advanceUntilIdle()
            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(source)))
            advanceUntilIdle()

            ComposerViewModel::class.java
                .getDeclaredMethod("onCleared")
                .apply { isAccessible = true }
                .invoke(vm)
            advanceUntilIdle()

            coVerify { sharedMediaStore.delete(sharedImageMockUri) }
            coVerify { sharedMediaStore.delete(pastedCopy) }
        }

    private fun newVm(
        replyToUri: String? = null,
        quotePostUri: String? = null,
        mentionHandle: String? = null,
        sharedText: String? = null,
        sharedImageUri: String? = null,
        deviceLocaleTag: String = "en-US",
    ): ComposerViewModel =
        ComposerViewModel(
            route =
                ComposerRoute(
                    replyToUri = replyToUri,
                    quotePostUri = quotePostUri,
                    mentionHandle = mentionHandle,
                    sharedText = sharedText,
                    sharedImageUri = sharedImageUri,
                ),
            outgoingPostStore = outgoingPostStore,
            parentFetchSource = parentFetchSource,
            quotePostFetcher = quotePostFetcher,
            actorRepository = actorRepository,
            localeProvider = fixedLocaleProvider(deviceLocaleTag),
            postAudienceDefaultRepository = postAudienceDefaultRepository,
            externalLinkMetadataRepository = externalLinkMetadataRepository,
            videoUploadRepository =
                object : net.kikin.nubecita.core.videoupload.VideoUploadRepository {
                    // No video in these fixtures: an empty flow means the slot
                    // stays untouched, so existing assertions are unaffected.
                    override fun upload(uri: android.net.Uri) = kotlinx.coroutines.flow.emptyFlow<net.kikin.nubecita.core.videoupload.VideoUploadState>()
                },
            reviewManager = mockk(relaxed = true),
            sharedMediaStore = sharedMediaStore,
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher),
            currentAccountRepository = currentAccountRepository,
            draftRepository = mockk(relaxed = true),
            postEditor = mockk(relaxed = true),
        )

    private fun fixedLocaleProvider(tag: String): LocaleProvider =
        object : LocaleProvider {
            override fun primaryLanguageTag(): String = tag
        }

    /**
     * Mutates the VM's [textFieldState] and drives the Compose
     * snapshot system to flush the change to the VM's snapshotFlow
     * collector. In production the recomposer fires
     * `Snapshot.sendApplyNotifications()` on every frame; in unit
     * tests there is no frame loop, so we trigger it manually after
     * each mutation. `runCurrent()` then drives the test scheduler
     * past the suspending boundary inside the collector so the
     * grapheme/typeahead state assertions land before the next test
     * step.
     */
    private fun TestScope.setComposerText(
        vm: ComposerViewModel,
        text: String,
    ) {
        vm.textFieldState.setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
    }

    private fun att(): ComposerAttachment = ComposerAttachment(uri = mockk(relaxed = true), mimeType = "image/jpeg")

    private fun aParentPostUi(canViewerReply: Boolean = true): ParentPostUi =
        ParentPostUi(
            parentRef = StrongRef(uri = AtUri(PARENT_URI), cid = Cid("bafparent")),
            rootRef = StrongRef(uri = AtUri(ROOT_URI), cid = Cid("bafroot")),
            authorHandle = "alice.test",
            authorDisplayName = "Alice",
            text = "parent post body",
            canViewerReply = canViewerReply,
        )

    private fun aQuotePostUi(canViewerQuote: Boolean = true): QuotePostUi =
        QuotePostUi(
            ref = StrongRef(uri = AtUri(QUOTE_URI), cid = Cid("bafquote")),
            authorHandle = "bob.test",
            authorDisplayName = "Bob",
            text = "quoted post body",
            canViewerQuote = canViewerQuote,
        )

    private companion object {
        const val PARENT_URI = "at://did:plc:alice/app.bsky.feed.post/parent"
        const val ROOT_URI = "at://did:plc:alice/app.bsky.feed.post/root"
        const val QUOTE_URI = "at://did:plc:bob/app.bsky.feed.post/quoted"

        // Web link whose authority+rkey resolve to QUOTE_URI via QuoteLinkDetector.
        const val QUOTE_WEB_URL = "https://bsky.app/profile/did:plc:bob/post/quoted"

        // A plain external (non-quote) URL for link-card detection.
        const val EXTERNAL_URL = "https://example.com/article"
    }
}
