package net.kikin.nubecita.feature.composer.impl

import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.TextRange
import io.github.kikin81.atproto.app.bsky.embed.AspectRatio
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Blob
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.CidLink
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.actors.ActorRepository
import net.kikin.nubecita.core.actors.ActorSearchPage
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.moderation.PostAudienceDefaultRepository
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.posting.ThreadDraft
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.core.videoupload.VideoUploadState
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.KlipyMediaUiFixtures
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.data.ParentFetchSource
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.state.AltEditTarget
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.FIRST_POST_ID
import net.kikin.nubecita.feature.composer.impl.state.ParentPostUi
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import net.kikin.nubecita.feature.composer.impl.state.canPost
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

/**
 * The composer holding more than one post: add, remove, move and focus, the
 * thread-wide submit gate, and the thread handed to the outgoing-post store.
 *
 * Post ids are read from the state, never assumed: only the first post's id is
 * fixed. Text changes are followed by `Snapshot.sendApplyNotifications()` +
 * `runCurrent()`, since no recomposer delivers them in a unit test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerViewModelThreadTest {
    // Main is this same dispatcher (not MainDispatcherExtension), so the VM's
    // scope and runTest share one scheduler. Mirrors ComposerViewModelTest.
    private val testDispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** One cold flow per `upload(...)`, like the real repository. */
    private val uploads = mutableListOf<MutableSharedFlow<VideoUploadState>>()
    private val videoUploadRepository =
        object : VideoUploadRepository {
            override fun upload(uri: Uri): Flow<VideoUploadState> = MutableSharedFlow<VideoUploadState>(replay = 1, extraBufferCapacity = 8).also { uploads += it }
        }

    private val typeaheadCalls = mutableListOf<String>()
    private val typeaheadGates = mutableMapOf<String, CompletableDeferred<Result<List<ActorUi>>>>()
    private val actorRepository =
        object : ActorRepository {
            override suspend fun searchTypeahead(
                query: String,
                limit: Int,
            ): Result<List<ActorUi>> {
                typeaheadCalls += query
                return typeaheadGates[query]?.await() ?: Result.success(emptyList())
            }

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

    private val postingRepository = mockk<PostingRepository>(relaxed = true)
    private val outgoingPostStore = ForwardingOutgoingPostStore(postingRepository)
    private val parentFetchSource = mockk<ParentFetchSource>()
    private val quotePostFetcher = mockk<QuotePostFetcher>()
    private val externalLinkMetadataRepository = mockk<ExternalLinkMetadataRepository>(relaxed = true)
    private val sharedMediaStore = mockk<SharedMediaStore>(relaxed = true)
    private val draftRepository = mockk<DraftRepository>(relaxed = true)
    private val postEditor = mockk<PostEditor>()
    private val defaultAudience = MutableStateFlow(PostAudience.DEFAULT)
    private val postAudienceDefaultRepository =
        mockk<PostAudienceDefaultRepository>(relaxed = true) {
            every { default } returns defaultAudience
        }

    private fun newVm(route: ComposerRoute = ComposerRoute()): ComposerViewModel =
        ComposerViewModel(
            route = route,
            outgoingPostStore = outgoingPostStore,
            videoUploadRepository = videoUploadRepository,
            parentFetchSource = parentFetchSource,
            quotePostFetcher = quotePostFetcher,
            actorRepository = actorRepository,
            localeProvider =
                object : LocaleProvider {
                    override fun primaryLanguageTag(): String = "en-US"
                },
            postAudienceDefaultRepository = postAudienceDefaultRepository,
            externalLinkMetadataRepository = externalLinkMetadataRepository,
            reviewManager = mockk(relaxed = true),
            sharedMediaStore = sharedMediaStore,
            applicationScope = CoroutineScope(testDispatcher),
            currentAccountRepository = mockk { every { account } returns MutableStateFlow(null) },
            draftRepository = draftRepository,
            postEditor = postEditor,
        )

    // ---- add and focus ----------------------------------------------------

    @Test
    fun `add inserts after the active post, activates it and asks for focus`() =
        runTest {
            val vm = newVm()
            val effects = collectEffects(vm)
            val first = vm.ids().single()

            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            assertEquals(second, vm.uiState.value.activePostId)
            assertEquals(listOf(ComposerEffect.FocusPost(second)), effects)

            // From the first post, a new one lands between the two.
            vm.handleEvent(ComposerEvent.PostFocused(first))
            vm.handleEvent(ComposerEvent.AddPost)
            val third = vm.ids()[1]

            assertEquals(listOf(first, third, second), vm.ids())
            assertEquals(3, vm.ids().toSet().size)
            assertEquals(third, vm.uiState.value.activePostId)
            assertEquals(ComposerEffect.FocusPost(third), effects.last())
            assertEquals("", vm.textFieldState(third).text.toString())
            assertTrue(vm.uiState.value.isThread)
        }

    @Test
    fun `add is refused at 25 posts, in edit mode and while submitting`() =
        runTest {
            val full = newVm()
            repeat(30) { full.handleEvent(ComposerEvent.AddPost) }
            assertEquals(PostingRepository.MAX_THREAD_POSTS, full.ids().size)
            assertFalse(full.uiState.value.canAddPost)

            coEvery { postEditor.load(EDIT_URI) } coAnswers { awaitCancellation() }
            val editing = newVm(ComposerRoute(editPostUri = EDIT_URI))
            assertFalse(editing.uiState.value.canAddPost)
            editing.handleEvent(ComposerEvent.AddPost)
            assertEquals(1, editing.ids().size)

            // A draft save in flight is the composer's busy state outside edit mode.
            coEvery { draftRepository.save(any(), any(), any(), any()) } coAnswers { awaitCancellation() }
            val saving = newVm()
            type(saving, FIRST_POST_ID, "keep me")
            saving.handleEvent(ComposerEvent.SaveDraft)
            assertEquals(ComposerSubmitStatus.SavingDraft, saving.uiState.value.submitStatus)
            assertFalse(saving.uiState.value.canAddPost)
            saving.handleEvent(ComposerEvent.AddPost)
            assertEquals(1, saving.ids().size)

            // Posted: the composer is closing, so the Add button must not come back on.
            val posted = newVm()
            type(posted, FIRST_POST_ID, "sent")
            posted.handleEvent(ComposerEvent.Submit)
            assertEquals(ComposerSubmitStatus.Success, posted.uiState.value.submitStatus)
            assertFalse(posted.uiState.value.canAddPost)
        }

    // ---- remove -------------------------------------------------------------

    @Test
    fun `remove closes the editor and drops the post`() =
        runTest {
            val (source, copy) = stubPastedImage("a.jpg")
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            vm.handleEvent(ComposerEvent.PasteImages(second, listOf(source)))
            assertEquals(listOf(copy), vm.post(second).attachments.map { it.uri })
            val removedField = vm.textFieldState(second)

            vm.handleEvent(ComposerEvent.ConfirmRemovePost(second))

            assertEquals(listOf(FIRST_POST_ID), vm.ids())
            assertFalse(vm.uiState.value.isThread)
            // Closed: its pasted copy is deleted, and its old field no longer drives anything.
            coVerify(exactly = 1) { sharedMediaStore.delete(copy) }
            removedField.setTextAndPlaceCursorAtEnd("a".repeat(400))
            Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()
            assertEquals(listOf(FIRST_POST_ID), vm.ids())
            assertFalse(vm.uiState.value.activePost.isOverLimit)
        }

    @Test
    fun `removing the active post activates the previous one with the cursor at the end`() =
        runTest {
            val vm = newVm()
            val effects = collectEffects(vm)
            type(vm, FIRST_POST_ID, "one")
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            type(vm, second, "two")
            vm.textFieldState(second).edit { placeCursorBeforeCharAt(0) }
            vm.handleEvent(ComposerEvent.AddPost)
            val third = vm.ids()[2]

            vm.handleEvent(ComposerEvent.RemovePost(third))

            assertEquals(listOf(FIRST_POST_ID, second), vm.ids())
            assertEquals(second, vm.uiState.value.activePostId)
            assertEquals(TextRange(3), vm.textFieldState(second).selection)
            assertEquals(ComposerEffect.FocusPost(second), effects.last())
        }

    @Test
    fun `removing the first post activates the new first`() =
        runTest {
            val vm = newVm()
            val effects = collectEffects(vm)
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            vm.handleEvent(ComposerEvent.PostFocused(FIRST_POST_ID))

            vm.handleEvent(ComposerEvent.RemovePost(FIRST_POST_ID))

            assertEquals(listOf(second), vm.ids())
            assertEquals(second, vm.uiState.value.activePostId)
            assertEquals(second, vm.uiState.value.activePost.id)
            assertEquals(ComposerEffect.FocusPost(second), effects.last())
        }

    @Test
    fun `the last post cannot be removed`() =
        runTest {
            val vm = newVm()
            val effects = collectEffects(vm)
            type(vm, FIRST_POST_ID, "something")

            vm.handleEvent(ComposerEvent.RemovePost(FIRST_POST_ID))
            vm.handleEvent(ComposerEvent.ConfirmRemovePost(FIRST_POST_ID))

            assertEquals(listOf(FIRST_POST_ID), vm.ids())
            assertEquals("something", vm.textFieldState(FIRST_POST_ID).text.toString())
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `removing a post with content asks first, an empty one goes at once`() =
        runTest {
            val vm = newVm()
            val effects = collectEffects(vm)
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            type(vm, second, "worth keeping")

            vm.handleEvent(ComposerEvent.RemovePost(second))

            assertEquals(ComposerEffect.ShowRemovePostDialog(second), effects.last())
            assertEquals(listOf(FIRST_POST_ID, second), vm.ids())

            vm.handleEvent(ComposerEvent.ConfirmRemovePost(second))
            assertEquals(listOf(FIRST_POST_ID), vm.ids())

            vm.handleEvent(ComposerEvent.AddPost)
            val empty = vm.ids()[1]
            effects.clear()
            vm.handleEvent(ComposerEvent.RemovePost(empty))

            assertEquals(listOf(FIRST_POST_ID), vm.ids())
            assertEquals(listOf(ComposerEffect.FocusPost(FIRST_POST_ID)), effects)
        }

    @Test
    fun `removing a post cancels its upload and ignores its late result`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            vm.handleEvent(ComposerEvent.VideoPicked(mockk(relaxed = true)))
            val upload = uploads.single()
            assertEquals(1, upload.subscriptionCount.value)

            vm.handleEvent(ComposerEvent.ConfirmRemovePost(second))
            upload.emit(readyState)

            assertEquals(0, upload.subscriptionCount.value)
            assertEquals(listOf(FIRST_POST_ID), vm.ids())
            assertNull(vm.post(FIRST_POST_ID).video)
        }

    // ---- move ---------------------------------------------------------------

    @Test
    fun `move up and down swap neighbours and keep the post active`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            vm.handleEvent(ComposerEvent.AddPost)
            val (first, second, third) = vm.ids()

            vm.handleEvent(ComposerEvent.MovePost(third, up = true))
            assertEquals(listOf(first, third, second), vm.ids())
            vm.handleEvent(ComposerEvent.MovePost(third, up = true))
            assertEquals(listOf(third, first, second), vm.ids())
            vm.handleEvent(ComposerEvent.MovePost(third, up = false))
            assertEquals(listOf(first, third, second), vm.ids())
            assertEquals(third, vm.uiState.value.activePostId)

            // Each post's field still drives its own post wherever it moved.
            type(vm, third, "three")
            type(vm, first, "1")
            assertEquals(
                listOf(1, 5, 0),
                vm.uiState.value.posts
                    .map { it.graphemeCount },
            )
        }

    @Test
    fun `move is refused at the ends`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            val before = vm.uiState.value

            vm.handleEvent(ComposerEvent.MovePost(before.posts.first().id, up = true))
            vm.handleEvent(ComposerEvent.MovePost(before.posts.last().id, up = false))

            assertEquals(before, vm.uiState.value)
        }

    @Test
    fun `focusing another post closes the typeahead and cancels its query`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            vm.handleEvent(ComposerEvent.PostFocused(FIRST_POST_ID))
            val pending = CompletableDeferred<Result<List<ActorUi>>>()
            typeaheadGates["al"] = pending
            type(vm, FIRST_POST_ID, "@al")
            advanceTimeBy(TYPEAHEAD_PAST_DEBOUNCE)
            assertEquals(TypeaheadStatus.Querying("al"), vm.uiState.value.typeahead)

            vm.handleEvent(ComposerEvent.PostFocused(second))

            assertEquals(second, vm.uiState.value.activePostId)
            assertEquals(TypeaheadStatus.Idle, vm.uiState.value.typeahead)
            pending.complete(Result.success(listOf(actor())))
            testScheduler.runCurrent()
            assertEquals(TypeaheadStatus.Idle, vm.uiState.value.typeahead)

            // The post that lost focus no longer drives the typeahead.
            type(vm, FIRST_POST_ID, "@al @bo")
            advanceTimeBy(TYPEAHEAD_PAST_DEBOUNCE)
            assertEquals(TypeaheadStatus.Idle, vm.uiState.value.typeahead)
            assertEquals(listOf("al"), typeaheadCalls)
        }

    // ---- per-post routing ---------------------------------------------------

    @Test
    fun `toolbar events act on the active post`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            val image = attachment()

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(image)))
            assertEquals(listOf(image), vm.post(second).attachments)
            assertTrue(vm.post(FIRST_POST_ID).attachments.isEmpty())

            vm.handleEvent(ComposerEvent.PostFocused(FIRST_POST_ID))
            val gif = KlipyMediaUiFixtures.media()
            vm.handleEvent(ComposerEvent.GifPicked(gif))
            assertEquals(gif, vm.post(FIRST_POST_ID).pickedGif)
            assertNull(vm.post(second).pickedGif)

            vm.handleEvent(ComposerEvent.PostFocused(second))
            val video = mockk<Uri>(relaxed = true)
            vm.handleEvent(ComposerEvent.VideoPicked(video))
            assertEquals(video, vm.post(second).video?.uri)
            assertNull(vm.post(FIRST_POST_ID).video)
            assertEquals(gif, vm.post(FIRST_POST_ID).pickedGif)
        }

    @Test
    fun `alt editor targets the post that opened it`() =
        runTest {
            val vm = newVm()
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment(), attachment())))
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            vm.handleEvent(ComposerEvent.AddAttachments(listOf(attachment())))

            vm.handleEvent(ComposerEvent.OpenAltEditor(FIRST_POST_ID, 1))
            assertEquals(AltEditTarget(FIRST_POST_ID, 1), vm.uiState.value.altEditTarget)
            vm.handleEvent(ComposerEvent.SetAltText(FIRST_POST_ID, 1, "the second photo"))

            assertEquals(listOf("", "the second photo"), vm.post(FIRST_POST_ID).attachments.map { it.alt })
            assertEquals(listOf(""), vm.post(second).attachments.map { it.alt })

            // A post that is removed takes the alt editor with it.
            vm.handleEvent(ComposerEvent.ConfirmRemovePost(FIRST_POST_ID))
            assertNull(vm.uiState.value.altEditTarget)
        }

    // ---- validation ---------------------------------------------------------

    @Test
    fun `post is disabled when any post is empty, over a limit, missing gallery alt, has an unloaded quote or an unfinished video`() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(any()) } coAnswers { awaitCancellation() }

            // Empty second post.
            twoPosts().let { (vm, _) ->
                assertBlocked(vm)
            }
            // The inactive first post is over the limit.
            twoPosts().let { (vm, second) ->
                type(vm, second, "fine")
                type(vm, FIRST_POST_ID, "a".repeat(301))
                assertEquals(second, vm.uiState.value.activePostId)
                assertBlocked(vm)
            }
            // A gallery without alt text.
            twoPosts().let { (vm, second) ->
                type(vm, second, "fine")
                vm.handleEvent(ComposerEvent.AddAttachments(List(5) { attachment() }))
                assertBlocked(vm)
            }
            // A quote still loading.
            twoPosts().let { (vm, second) ->
                type(vm, second, "look $QUOTE_WEB_URL")
                assertEquals(QuoteLoadStatus.Loading, vm.post(second).quotePostLoad)
                assertBlocked(vm)
            }
            // A video still uploading.
            twoPosts().let { (vm, second) ->
                type(vm, second, "fine")
                vm.handleEvent(ComposerEvent.VideoPicked(mockk(relaxed = true)))
                assertBlocked(vm)

                uploads.last().emit(readyState)
                assertTrue(vm.uiState.value.canPost { vm.textFieldState(it).text })
                vm.handleEvent(ComposerEvent.Submit)
                assertEquals(1, outgoingPostStore.threads.size)
            }
        }

    // ---- submit -------------------------------------------------------------

    @Test
    fun `submit hands the store one thread in order with thread-wide langs, audience and reply target`() =
        runTest {
            val audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false)
            val (firstSource, firstCopy) = stubPastedImage("first.jpg")
            val (secondSource, secondCopy) = stubPastedImage("second.jpg")
            val vm = newVm()
            vm.handleEvent(ComposerEvent.LanguageSelectionConfirmed(listOf("es", "en")))
            vm.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault = false))
            type(vm, FIRST_POST_ID, "first")
            vm.handleEvent(ComposerEvent.PasteImages(FIRST_POST_ID, listOf(firstSource)))
            vm.handleEvent(ComposerEvent.AddPost)
            val second = vm.ids()[1]
            type(vm, second, "second")
            vm.handleEvent(ComposerEvent.PasteImages(second, listOf(secondSource)))
            vm.handleEvent(ComposerEvent.AddPost)
            val third = vm.ids()[2]
            type(vm, third, "third")
            // Post order is list order: the second post goes first.
            vm.handleEvent(ComposerEvent.MovePost(second, up = true))

            vm.handleEvent(ComposerEvent.Submit)

            assertEquals(
                listOf(
                    ThreadDraft(
                        posts =
                            listOf(
                                ThreadPostContent(text = "second", attachments = listOf(ComposerAttachment(uri = secondCopy, mimeType = "image/jpeg"))),
                                ThreadPostContent(text = "first", attachments = listOf(ComposerAttachment(uri = firstCopy, mimeType = "image/jpeg"))),
                                ThreadPostContent(text = "third"),
                            ),
                        replyTo = null,
                        replyToUri = null,
                        langs = listOf("es", "en"),
                        audience = audience,
                        ownedCopyUris = listOf(secondCopy, firstCopy),
                        draftId = null,
                    ),
                ),
                outgoingPostStore.threads,
            )
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
        }

    @Test
    fun `a reply thread sends no audience`() =
        runTest {
            defaultAudience.value = PostAudience(ReplyAudience.Nobody, allowQuotes = false)
            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns Result.success(aParentPostUi())
            val vm = newVm(ComposerRoute(replyToUri = PARENT_URI))
            type(vm, FIRST_POST_ID, "reply")
            vm.handleEvent(ComposerEvent.AddPost)
            type(vm, vm.ids()[1], "and more")

            vm.handleEvent(ComposerEvent.Submit)

            val thread = outgoingPostStore.threads.single()
            assertEquals(listOf("reply", "and more"), thread.posts.map { it.text })
            assertEquals(ReplyRefs(parent = aParentPostUi().parentRef, root = aParentPostUi().rootRef), thread.replyTo)
            assertEquals(PARENT_URI, thread.replyToUri)
            assertEquals(PostAudience.DEFAULT, thread.audience)
        }

    @Test
    fun `reply, quote, mention and share routes seed the first post`() =
        runTest {
            coEvery { quotePostFetcher.fetchQuote(AtUri(QUOTE_URI)) } returns Result.success(aQuotePostUi())
            val quoting = newVm(ComposerRoute(quotePostUri = QUOTE_URI))
            quoting.handleEvent(ComposerEvent.AddPost)
            assertEquals(QuoteLoadStatus.Loaded(aQuotePostUi()), quoting.post(FIRST_POST_ID).quotePostLoad)
            assertNull(quoting.post(quoting.ids()[1]).quotePostUri)

            val mentioning = newVm(ComposerRoute(mentionHandle = "alice.test"))
            mentioning.handleEvent(ComposerEvent.AddPost)
            assertEquals("@alice.test ", mentioning.textFieldState(FIRST_POST_ID).text.toString())
            assertEquals("", mentioning.textFieldState(mentioning.ids()[1]).text.toString())

            val sharedImage = attachment()
            coEvery { sharedMediaStore.attachmentFor(SHARED_URI) } returns sharedImage
            val sharing = newVm(ComposerRoute(sharedText = "shared words", sharedImageUri = SHARED_URI))
            sharing.handleEvent(ComposerEvent.AddPost)
            assertEquals("shared words", sharing.textFieldState(FIRST_POST_ID).text.toString())
            assertEquals(listOf(sharedImage), sharing.post(FIRST_POST_ID).attachments)
            assertTrue(sharing.post(sharing.ids()[1]).attachments.isEmpty())

            coEvery { parentFetchSource.fetchParent(AtUri(PARENT_URI)) } returns Result.success(aParentPostUi())
            val replying = newVm(ComposerRoute(replyToUri = PARENT_URI))
            type(replying, FIRST_POST_ID, "first")
            replying.handleEvent(ComposerEvent.AddPost)
            type(replying, replying.ids()[1], "second")
            replying.handleEvent(ComposerEvent.MovePost(replying.ids()[1], up = true))
            replying.handleEvent(ComposerEvent.Submit)
            // The thread replies to the parent from whichever post is now first.
            val thread = outgoingPostStore.threads.single()
            assertEquals(listOf("second", "first"), thread.posts.map { it.text })
            assertEquals(aParentPostUi().parentRef, thread.replyTo?.parent)
        }

    // ---- helpers ------------------------------------------------------------

    private fun ComposerViewModel.ids(): List<String> = uiState.value.posts.map { it.id }

    private fun ComposerViewModel.post(id: String): ComposerPostState = uiState.value.posts.single { it.id == id }

    private fun TestScope.collectEffects(vm: ComposerViewModel): MutableList<ComposerEffect> {
        val effects = mutableListOf<ComposerEffect>()
        // Unconfined, so an effect is in the list as soon as it is sent.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.effects.collect { effects += it } }
        return effects
    }

    private fun TestScope.type(
        vm: ComposerViewModel,
        postId: String,
        text: String,
    ) {
        vm.textFieldState(postId).setTextAndPlaceCursorAtEnd(text)
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
    }

    /** A composer with "hello" in the first post and an empty, active second post. */
    private fun TestScope.twoPosts(): Pair<ComposerViewModel, String> {
        val vm = newVm()
        type(vm, FIRST_POST_ID, "hello")
        vm.handleEvent(ComposerEvent.AddPost)
        return vm to vm.ids()[1]
    }

    /** Both the shared gate the Post button reads and the submit refuse. */
    private fun assertBlocked(vm: ComposerViewModel) {
        val threadsBefore = outgoingPostStore.threads.size
        assertFalse(vm.uiState.value.canPost { vm.textFieldState(it).text })
        vm.handleEvent(ComposerEvent.Submit)
        assertEquals(threadsBefore, outgoingPostStore.threads.size)
        assertNotEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
    }

    private fun stubPastedImage(name: String): Pair<Uri, Uri> {
        val source = mockk<Uri>(relaxed = true)
        val copy = mockk<Uri>(relaxed = true)
        every { copy.toString() } returns "file:///copies/$name"
        coEvery { sharedMediaStore.copyIn(source) } returns copy
        coEvery { sharedMediaStore.attachmentFor("file:///copies/$name") } returns ComposerAttachment(uri = copy, mimeType = "image/jpeg")
        return source to copy
    }

    private fun attachment() = ComposerAttachment(uri = mockk(relaxed = true), mimeType = "image/jpeg")

    private fun actor() = ActorUi(did = "did:plc:alice", handle = "alice.test", displayName = "Alice", avatarUrl = null)

    private fun aParentPostUi(): ParentPostUi =
        ParentPostUi(
            parentRef = StrongRef(uri = AtUri(PARENT_URI), cid = Cid("bafparent")),
            rootRef = StrongRef(uri = AtUri(ROOT_URI), cid = Cid("bafroot")),
            authorHandle = "alice.test",
            authorDisplayName = "Alice",
            text = "parent post body",
            canViewerReply = true,
        )

    private fun aQuotePostUi(): QuotePostUi =
        QuotePostUi(
            ref = StrongRef(uri = AtUri(QUOTE_URI), cid = Cid("bafquote")),
            authorHandle = "bob.test",
            authorDisplayName = "Bob",
            text = "quoted post body",
            canViewerQuote = true,
        )

    private val readyState =
        VideoUploadState.Ready(
            blob =
                Blob(
                    ref = CidLink(link = "bafyreiexamplecidforatestblobreference00000000000000"),
                    mimeType = "video/mp4",
                    size = 4_096L,
                ),
            aspectRatio = AspectRatio(width = 1080, height = 1920),
        )

    private companion object {
        const val EDIT_URI = "at://did:plc:me/app.bsky.feed.post/mine"
        const val PARENT_URI = "at://did:plc:alice/app.bsky.feed.post/parent"
        const val ROOT_URI = "at://did:plc:alice/app.bsky.feed.post/root"
        const val QUOTE_URI = "at://did:plc:bob/app.bsky.feed.post/quoted"
        const val QUOTE_WEB_URL = "https://bsky.app/profile/did:plc:bob/post/quoted"
        const val SHARED_URI = "content://net.kikin.nubecita.shared/image.jpg"
        val TYPEAHEAD_PAST_DEBOUNCE = 151.milliseconds
    }
}
