package net.kikin.nubecita.feature.search.impl

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import net.kikin.nubecita.core.database.dao.RecentSearchDao
import net.kikin.nubecita.core.database.model.RecentSearchEntity
import net.kikin.nubecita.feature.search.impl.data.RecentSearchRepository
import net.kikin.nubecita.feature.search.impl.data.SearchSubmissions
import net.kikin.nubecita.feature.search.impl.data.SubmittedSearchStore
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * Unit tests for [SearchViewModel].
 *
 * The VM owns a Compose `TextFieldState` and observes it via
 * `snapshotFlow { textFieldState.text.toString() }`. In unit tests there
 * is no recomposer driving Snapshot propagation, so every text mutation
 * must be followed by `Snapshot.sendApplyNotifications()` + the test
 * scheduler's `runCurrent()` to let the VM's collector observe the
 * change. The 250 ms debounce is driven explicitly via
 * `testScheduler.advanceTimeBy(DEBOUNCE_MS + 1)`. Pattern mirrored from
 * `:feature:composer:impl/src/test/.../ComposerViewModelTypeaheadTest.kt`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val dao = FakeRecentSearchDao()
    private val repo = RecentSearchRepository(dao)
    private val store = SubmittedSearchStore(SearchSubmissions())

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun init_seedsRecentSearchesFromRepo() =
        runTest {
            dao.seed(
                RecentSearchEntity("kotlin", Instant.fromEpochMilliseconds(2_000)),
                RecentSearchEntity("compose", Instant.fromEpochMilliseconds(1_000)),
            )

            val vm = SearchViewModel(repo, store)
            runCurrent()

            assertEquals(
                listOf("kotlin", "compose"),
                vm.uiState.value.recentSearches
                    .toList(),
            )
        }

    @Test
    fun textFieldState_typing_updatesCurrentQuery_afterDebounce() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()

            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()
            // Before debounce: currentQuery still empty.
            assertEquals("", vm.uiState.value.currentQuery)
            assertTrue(vm.uiState.value.isQueryBlank)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)

            advanceTimeBy(DEBOUNCE_MS + 1)

            // Typing (without submitting) tracks currentQuery for the overlay
            // typeahead, but the body phase stays Discover — typeahead is an
            // overlay concern now, not a body state.
            assertEquals("kotlin", vm.uiState.value.currentQuery)
            assertEquals(false, vm.uiState.value.isQueryBlank)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)
        }

    @Test
    fun submit_atomicallyFlipsPhaseToResults_beforeDebounceFires() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()

            // Submit BEFORE the 250ms debounce window has elapsed — the
            // canonical path for "user types, taps Search-for CTA fast".
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            assertEquals(SearchPhase.Results("kotlin", submission = 1), vm.uiState.value.phase)
            assertEquals("kotlin", vm.uiState.value.currentQuery)
        }

    @Test
    fun typing_afterSubmit_keepsResultsBody_andUpdatesCurrentQuery() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()
            assertEquals(SearchPhase.Results("kotlin", submission = 1), vm.uiState.value.phase)

            // User edits the field after submitting. The body keeps showing
            // the results for the last submitted query ("kotlin"); the live
            // text drives the overlay typeahead via currentQuery. The body
            // phase only changes on a resubmit or a clear.
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotli")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)

            assertEquals(SearchPhase.Results("kotlin", submission = 1), vm.uiState.value.phase)
            assertEquals("kotli", vm.uiState.value.currentQuery)
        }

    @Test
    fun clearingField_returnsPhaseToDiscover_andResetsSubmittedQuery() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            vm.textFieldState.setTextAndPlaceCursorAtEnd("")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)

            // Re-typing after a clear (no submission yet) keeps the body in
            // Discover — it must NOT jump straight to Results. The overlay
            // shows the typeahead for the live text.
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)

            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)
            assertEquals("kotlin", vm.uiState.value.currentQuery)
        }

    @Test
    fun recentChipTapped_flipsPhaseToResults() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()

            vm.handleEvent(SearchEvent.RecentChipTapped("compose"))
            runCurrent()

            // A recent-chip tap flags the query as from-recent (threaded to
            // search_perform's from_recent).
            assertEquals(SearchPhase.Results("compose", fromRecent = true, submission = 1), vm.uiState.value.phase)
        }

    @Test
    fun submitClicked_persistsCurrentNonBlankText() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("  kotlin  ")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)

            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            assertEquals(listOf("kotlin"), dao.snapshot().map(RecentSearchEntity::query))
        }

    @Test
    fun submitClicked_blank_isNoOp() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("   ")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)

            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            assertTrue(dao.snapshot().isEmpty())
        }

    @Test
    fun recentChipTapped_seedsTextField_andPersists() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()

            vm.handleEvent(SearchEvent.RecentChipTapped("compose"))
            // Drain the chip-tap's setTextAndPlaceCursorAtEnd through the snapshotFlow path.
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)
            runCurrent()

            assertEquals("compose", vm.textFieldState.text.toString())
            assertEquals("compose", vm.uiState.value.currentQuery)
            assertEquals(listOf("compose"), dao.snapshot().map(RecentSearchEntity::query))
        }

    @Test
    fun recentChipRemoved_delegatesToRepo() =
        runTest {
            dao.seed(
                RecentSearchEntity("kotlin", Instant.fromEpochMilliseconds(2_000)),
                RecentSearchEntity("compose", Instant.fromEpochMilliseconds(1_000)),
            )
            val vm = SearchViewModel(repo, store)
            runCurrent()

            vm.handleEvent(SearchEvent.RecentChipRemoved("compose"))
            runCurrent()

            assertEquals(listOf("kotlin"), dao.snapshot().map(RecentSearchEntity::query))
        }

    @Test
    fun clearAllRecentsClicked_delegatesToRepo() =
        runTest {
            dao.seed(RecentSearchEntity("kotlin", Instant.fromEpochMilliseconds(1_000)))
            val vm = SearchViewModel(repo, store)
            runCurrent()

            vm.handleEvent(SearchEvent.ClearAllRecentsClicked)
            runCurrent()

            assertTrue(dao.snapshot().isEmpty())
        }

    @Test
    fun `submit writes the store`() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()

            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            assertEquals("kotlin", store.submitted.value?.query)
            assertEquals(false, store.submitted.value?.fromRecent)

            vm.handleEvent(SearchEvent.RecentChipTapped("compose"))
            runCurrent()

            assertEquals("compose", store.submitted.value?.query)
            assertEquals(true, store.submitted.value?.fromRecent)
        }

    @Test
    fun `submitting the same text again makes a new submission`() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()

            vm.handleEvent(SearchEvent.SubmitClicked)
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            assertEquals(2, store.submitted.value?.submission)
            assertEquals(SearchPhase.Results("kotlin", submission = 2), vm.uiState.value.phase)
        }

    @Test
    fun `blanking the field clears the store`() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            vm.textFieldState.setTextAndPlaceCursorAtEnd("")
            Snapshot.sendApplyNotifications()
            advanceTimeBy(DEBOUNCE_MS + 1)

            assertNull(store.submitted.value)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)
        }

    @Test
    fun `a new ViewModel clears a stale store`() =
        runTest {
            store.submit("stale", fromRecent = false)

            val vm = SearchViewModel(repo, store)
            runCurrent()

            assertNull(store.submitted.value)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)
        }

    @Test
    fun `onCleared clears the store`() =
        runTest {
            val owner = ViewModelStore()
            val vm =
                ViewModelProvider(
                    owner,
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T = SearchViewModel(repo, store) as T
                    },
                )[SearchViewModel::class.java]
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()
            assertEquals("kotlin", store.submitted.value?.query)

            owner.clear()

            assertNull(store.submitted.value)
        }

    @Test
    fun `ClearSearch blanks the field and returns to Discover`() =
        runTest {
            val vm = SearchViewModel(repo, store)
            runCurrent()
            vm.textFieldState.setTextAndPlaceCursorAtEnd("kotlin")
            Snapshot.sendApplyNotifications()
            runCurrent()
            vm.handleEvent(SearchEvent.SubmitClicked)
            runCurrent()

            vm.handleEvent(SearchEvent.ClearSearch)
            runCurrent()

            assertEquals("", vm.textFieldState.text.toString())
            assertNull(store.submitted.value)
            assertEquals(SearchPhase.Discover, vm.uiState.value.phase)
            assertEquals("", vm.uiState.value.currentQuery)
            assertEquals(true, vm.uiState.value.isQueryBlank)
        }

    private companion object {
        const val DEBOUNCE_MS = 250L
    }
}

/**
 * Hand-written fake DAO backed by a [MutableStateFlow]. Identical shape to
 * the one in `RecentSearchRepositoryTest` (FakeRecentSearchDao), copied
 * here so the VM test stays self-contained. Both fakes drift in lockstep
 * when the DAO surface changes.
 */
private class FakeRecentSearchDao : RecentSearchDao {
    private val state = MutableStateFlow<List<RecentSearchEntity>>(emptyList())

    fun snapshot(): List<RecentSearchEntity> = state.value

    fun seed(vararg entities: RecentSearchEntity) {
        state.update { entities.toList() }
    }

    override fun observeAll(): Flow<List<RecentSearchEntity>> = state.map { it.sortedByDescending(RecentSearchEntity::recordedAt) }

    override suspend fun upsert(entity: RecentSearchEntity) {
        state.update { current -> current.filterNot { it.query == entity.query } + entity }
    }

    override suspend fun trimToCapacity(capacity: Int) {
        state.update { current -> current.sortedByDescending(RecentSearchEntity::recordedAt).take(capacity) }
    }

    override suspend fun upsertAndTrim(
        entity: RecentSearchEntity,
        capacity: Int,
    ) {
        upsert(entity)
        trimToCapacity(capacity)
    }

    override suspend fun clearAll() {
        state.update { emptyList() }
    }

    override suspend fun delete(query: String) {
        state.update { current -> current.filterNot { it.query == query } }
    }
}
