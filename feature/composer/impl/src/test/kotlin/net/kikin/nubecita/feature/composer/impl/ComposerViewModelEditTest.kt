package net.kikin.nubecita.feature.composer.impl

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.EditablePost
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.internal.hasContentToLose
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/** Edit mode (`ComposerRoute.editPostUri`): load, prefill, the save path, and what an edit can't change. */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerViewModelEditTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val postingRepository = mockk<PostingRepository>(relaxed = true)
    private val outgoingPostStore = ForwardingOutgoingPostStore(postingRepository)
    private val postEditor = mockk<PostEditor>()
    private val editable =
        EditablePost(
            uri = POST_URI,
            cid = "bafold",
            text = "helo https://example.com",
            langs = listOf("en"),
            indexedAt = Instant.parse("2026-12-17T10:00:00Z"),
            hasEmbed = false,
        )

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun load_prefillsTextAndLangs_andNothingToLoseUntilChanged() =
        runTest {
            coEvery { postEditor.load(POST_URI) } returns Result.success(editable)

            val vm = newVm()
            settle()

            val state = vm.uiState.value
            assertEquals(EditLoadStatus.Ready(editable), state.editLoad)
            assertEquals("helo https://example.com", vm.textFieldState.text.toString())
            assertEquals(listOf("en"), state.selectedLangs)
            assertFalse(state.hasContentToLose(vm.textFieldState.text.toString()))
            // The link already in the post must not grow a new card: the embed stays as posted.
            assertEquals(ExternalLinkStatus.Idle, state.activePost.externalLink)

            setText(vm, "hello https://example.com")
            assertTrue(vm.uiState.value.hasContentToLose(vm.textFieldState.text.toString()))
        }

    @Test
    fun load_refused_showsWhy() =
        runTest {
            coEvery { postEditor.load(POST_URI) } returns
                Result.failure(ComposerError.EditNotAllowed(EditBlockReason.WindowClosed))

            val vm = newVm()
            settle()

            assertEquals(EditLoadStatus.Unavailable(EditBlockReason.WindowClosed), vm.uiState.value.editLoad)
        }

    @Test
    fun submit_savesTheEdit_notANewPost_thenCloses() =
        runTest {
            coEvery { postEditor.load(POST_URI) } returns Result.success(editable)
            coEvery { postEditor.save(editable, "hello", listOf("en")) } returns Result.success(Unit)
            val vm = newVm()
            settle()
            setText(vm, "hello")

            vm.effects.test {
                vm.handleEvent(ComposerEvent.Submit)
                assertEquals(ComposerEffect.NavigateBack, awaitItem())
            }

            coVerify(exactly = 1) { postEditor.save(editable, "hello", listOf("en")) }
            coVerify(exactly = 0) { postingRepository.createPost(any(), any(), any(), any(), any(), any(), any(), any()) }
            assertEquals(ComposerSubmitStatus.Success, vm.uiState.value.submitStatus)
        }

    @Test
    fun submit_failure_staysOpenWithTheError() =
        runTest {
            coEvery { postEditor.load(POST_URI) } returns Result.success(editable)
            coEvery { postEditor.save(any(), any(), any()) } returns Result.failure(ComposerError.PostChanged)
            val vm = newVm()
            settle()

            vm.effects.test {
                vm.handleEvent(ComposerEvent.Submit)
                assertEquals(ComposerEffect.ShowError(ComposerError.PostChanged), awaitItem())
            }

            assertEquals(ComposerSubmitStatus.Error(ComposerError.PostChanged), vm.uiState.value.submitStatus)
        }

    @Test
    fun media_andDrafts_areIgnoredWhileEditing() =
        runTest {
            coEvery { postEditor.load(POST_URI) } returns Result.success(editable)
            val vm = newVm()
            settle()

            vm.handleEvent(ComposerEvent.AddAttachments(listOf(mockk(relaxed = true))))
            vm.handleEvent(ComposerEvent.SaveDraft)

            assertTrue(
                vm.uiState.value.activePost.attachments
                    .isEmpty(),
            )
            assertEquals(ComposerSubmitStatus.Idle, vm.uiState.value.submitStatus)
            assertNull(vm.uiState.value.draftId)
        }

    // ---------- harness ----------

    private fun TestScope.settle() {
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
    }

    private fun TestScope.setText(
        vm: ComposerViewModel,
        text: String,
    ) {
        vm.textFieldState.setTextAndPlaceCursorAtEnd(text)
        settle()
    }

    private fun newVm(): ComposerViewModel =
        ComposerViewModel(
            route = ComposerRoute(editPostUri = POST_URI),
            outgoingPostStore = outgoingPostStore,
            parentFetchSource = mockk(relaxed = true),
            quotePostFetcher = mockk(),
            actorRepository = mockk(relaxed = true),
            localeProvider =
                object : LocaleProvider {
                    override fun primaryLanguageTag(): String = "en-US"
                },
            postAudienceDefaultRepository =
                mockk(relaxed = true) {
                    every { default } returns MutableStateFlow(PostAudience.DEFAULT)
                },
            externalLinkMetadataRepository = mockk(relaxed = true),
            videoUploadRepository =
                object : net.kikin.nubecita.core.videoupload.VideoUploadRepository {
                    override fun upload(uri: android.net.Uri) = kotlinx.coroutines.flow.emptyFlow<net.kikin.nubecita.core.videoupload.VideoUploadState>()
                },
            reviewManager = mockk(relaxed = true),
            sharedMediaStore = mockk(relaxed = true),
            applicationScope = kotlinx.coroutines.CoroutineScope(testDispatcher),
            currentAccountRepository =
                mockk {
                    every { account } returns MutableStateFlow(null)
                },
            draftRepository = mockk(relaxed = true),
            postEditor = postEditor,
        )

    private companion object {
        const val POST_URI = "at://did:plc:me/app.bsky.feed.post/3abc"
    }
}
