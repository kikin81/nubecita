package net.kikin.nubecita.feature.composer.impl

import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.DraftsPage
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.drafts.savedDraftFixture
import net.kikin.nubecita.feature.composer.impl.state.DraftsEffect
import net.kikin.nubecita.feature.composer.impl.state.DraftsEvent
import net.kikin.nubecita.feature.composer.impl.state.DraftsLoadStatus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DraftsViewModelTest {
    private val repository = mockk<DraftRepository>()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `nothing loads until the list is opened`() =
        runTest {
            val vm = DraftsViewModel(repository)

            assertEquals(DraftsLoadStatus.InitialLoading, vm.uiState.value.status)
            coVerify(exactly = 0) { repository.getDrafts(any()) }
        }

    @Test
    fun `Opened loads the first page, newest first`() =
        runTest {
            val loading = CompletableDeferred<Result<DraftsPage>>()
            coEvery { repository.getDrafts(null) } coAnswers { loading.await() }
            val vm = DraftsViewModel(repository)

            vm.handleEvent(DraftsEvent.Opened)
            assertEquals(DraftsLoadStatus.InitialLoading, vm.uiState.value.status)

            loading.complete(Result.success(page(draft("old", day = 1), draft("new", day = 3), draft("mid", day = 2), cursor = "c1")))

            val state = vm.uiState.value
            assertEquals(DraftsLoadStatus.Idle, state.status)
            assertEquals(listOf("new", "mid", "old"), state.drafts.map { it.id })
            assertEquals("c1", state.cursor)
        }

    @Test
    fun `Opened again reloads from the start and replaces the list`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 1)))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("b", day = 2)))
            vm.handleEvent(DraftsEvent.Opened)

            assertEquals(
                listOf("b"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            coVerify(exactly = 2) { repository.getDrafts(null) }
        }

    @Test
    fun `a failed first load is InitialError and Retry reloads`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.failure(DraftError.Failed(RuntimeException("offline")))
            val vm = DraftsViewModel(repository)

            vm.handleEvent(DraftsEvent.Opened)
            assertEquals(DraftsLoadStatus.InitialError, vm.uiState.value.status)

            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 1)))
            vm.handleEvent(DraftsEvent.Retry)

            assertEquals(DraftsLoadStatus.Idle, vm.uiState.value.status)
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
        }

    @Test
    fun `a failed reload keeps the list it already had`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 1)))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            coEvery { repository.getDrafts(null) } returns Result.failure(DraftError.Failed(RuntimeException("offline")))
            vm.handleEvent(DraftsEvent.Opened)

            assertEquals(DraftsLoadStatus.InitialError, vm.uiState.value.status)
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
        }

    @Test
    fun `LoadMore appends the next page`() =
        runTest {
            val next = CompletableDeferred<Result<DraftsPage>>()
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 3), cursor = "c1"))
            coEvery { repository.getDrafts("c1") } coAnswers { next.await() }
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.LoadMore)
            assertEquals(DraftsLoadStatus.Appending, vm.uiState.value.status)

            next.complete(Result.success(page(draft("b", day = 2))))

            assertEquals(DraftsLoadStatus.Idle, vm.uiState.value.status)
            assertEquals(
                listOf("a", "b"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            assertNull(vm.uiState.value.cursor)
        }

    @Test
    fun `a page that adds nothing new ends the list`() =
        runTest {
            val only = draft("a", day = 3)
            coEvery { repository.getDrafts(null) } returns Result.success(page(only, cursor = "c1"))
            // The same draft again under a fresh cursor: a server that will
            // never say the list is over.
            coEvery { repository.getDrafts("c1") } returns Result.success(page(only, cursor = "c2"))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.LoadMore)

            assertEquals(DraftsLoadStatus.Idle, vm.uiState.value.status)
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            assertNull(vm.uiState.value.cursor)

            vm.handleEvent(DraftsEvent.LoadMore)

            coVerify(exactly = 0) { repository.getDrafts("c2") }
        }

    @Test
    fun `an empty page ends the list`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 3), cursor = "c1"))
            coEvery { repository.getDrafts("c1") } returns Result.success(page(cursor = "c2"))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.LoadMore)

            assertNull(vm.uiState.value.cursor)
        }

    @Test
    fun `LoadMore without a cursor or while loading does nothing`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 1), cursor = "c1"))
            coEvery { repository.getDrafts("c1") } coAnswers { CompletableDeferred<Result<DraftsPage>>().await() }
            val vm = DraftsViewModel(repository)

            vm.handleEvent(DraftsEvent.LoadMore)
            coVerify(exactly = 0) { repository.getDrafts(any()) }

            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.LoadMore)
            vm.handleEvent(DraftsEvent.LoadMore)

            coVerify(exactly = 1) { repository.getDrafts("c1") }
        }

    @Test
    fun `a failed append returns to Idle and keeps the list and the cursor`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 1), cursor = "c1"))
            coEvery { repository.getDrafts("c1") } returns Result.failure(DraftError.Failed(RuntimeException("offline")))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.LoadMore)

            assertEquals(DraftsLoadStatus.Idle, vm.uiState.value.status)
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            assertEquals("c1", vm.uiState.value.cursor)
        }

    @Test
    fun `a draft that appears on two pages is listed once`() =
        runTest {
            coEvery { repository.getDrafts(null) } returns Result.success(page(draft("a", day = 2), cursor = "c1"))
            coEvery { repository.getDrafts("c1") } returns Result.success(page(draft("a", day = 2), draft("b", day = 1)))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.LoadMore)

            assertEquals(
                listOf("a", "b"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
        }

    @Test
    fun `delete asks first`() =
        runTest {
            val target = draft("a", day = 1)
            coEvery { repository.getDrafts(null) } returns Result.success(page(target))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)

            vm.handleEvent(DraftsEvent.DeleteRequested(target))

            assertEquals(target, vm.uiState.value.pendingDelete)
            coVerify(exactly = 0) { repository.delete(any()) }
        }

    @Test
    fun `DeleteDismissed clears the request`() =
        runTest {
            val target = draft("a", day = 1)
            coEvery { repository.getDrafts(null) } returns Result.success(page(target))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.DeleteRequested(target))

            vm.handleEvent(DraftsEvent.DeleteDismissed)

            assertNull(vm.uiState.value.pendingDelete)
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            coVerify(exactly = 0) { repository.delete(any()) }
        }

    @Test
    fun `asking about a second draft moves the question to it`() =
        runTest {
            val first = draft("a", day = 2)
            val second = draft("b", day = 1)
            coEvery { repository.getDrafts(null) } returns Result.success(page(first, second))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.DeleteRequested(first))

            vm.handleEvent(DraftsEvent.DeleteRequested(second))

            assertEquals(second, vm.uiState.value.pendingDelete)
        }

    @Test
    fun `reopening the list drops a question left open`() =
        runTest {
            val target = draft("a", day = 1)
            coEvery { repository.getDrafts(null) } returns Result.success(page(target))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.DeleteRequested(target))

            vm.handleEvent(DraftsEvent.Opened)

            assertNull(vm.uiState.value.pendingDelete)
        }

    @Test
    fun `DeleteConfirmed removes the row and reports it`() =
        runTest {
            val target = draft("a", day = 2)
            val deleting = CompletableDeferred<Result<Unit>>()
            coEvery { repository.getDrafts(null) } returns Result.success(page(target, draft("b", day = 1)))
            coEvery { repository.delete("a") } coAnswers { deleting.await() }
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.DeleteRequested(target))

            vm.effects.test {
                vm.handleEvent(DraftsEvent.DeleteConfirmed)

                assertNull(vm.uiState.value.pendingDelete)
                assertTrue("a" in vm.uiState.value.deletingIds)
                assertEquals(
                    listOf("a", "b"),
                    vm.uiState.value.drafts
                        .map { it.id },
                )
                expectNoEvents()

                deleting.complete(Result.success(Unit))

                assertEquals(DraftsEffect.Deleted("a"), awaitItem())
            }
            assertEquals(
                listOf("b"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            assertTrue(
                vm.uiState.value.deletingIds
                    .isEmpty(),
            )
        }

    @Test
    fun `a failed delete keeps the row and reports an error`() =
        runTest {
            val target = draft("a", day = 1)
            coEvery { repository.getDrafts(null) } returns Result.success(page(target))
            coEvery { repository.delete("a") } returns Result.failure(DraftError.Failed(RuntimeException("offline")))
            val vm = DraftsViewModel(repository)
            vm.handleEvent(DraftsEvent.Opened)
            vm.handleEvent(DraftsEvent.DeleteRequested(target))

            vm.effects.test {
                vm.handleEvent(DraftsEvent.DeleteConfirmed)

                assertEquals(DraftsEffect.ShowDeleteError, awaitItem())
            }
            assertEquals(
                listOf("a"),
                vm.uiState.value.drafts
                    .map { it.id },
            )
            assertTrue(
                vm.uiState.value.deletingIds
                    .isEmpty(),
            )
        }

    @Test
    fun `DeleteConfirmed with nothing pending does nothing`() =
        runTest {
            val vm = DraftsViewModel(repository)

            vm.handleEvent(DraftsEvent.DeleteConfirmed)

            coVerify(exactly = 0) { repository.delete(any()) }
        }

    private fun draft(
        id: String,
        day: Int,
    ): SavedDraft = savedDraftFixture(id = id, text = id, updatedAt = Instant.parse("2026-11-%02dT12:00:00Z".format(day)))

    private fun page(
        vararg drafts: SavedDraft,
        cursor: String? = null,
    ) = DraftsPage(drafts = drafts.toList().toImmutableList(), cursor = cursor)

    @Suppress("unused")
    private val empty = persistentListOf<SavedDraft>()
}
