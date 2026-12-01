package net.kikin.nubecita.feature.composer.impl

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.feature.composer.impl.state.DraftsEffect
import net.kikin.nubecita.feature.composer.impl.state.DraftsEvent
import net.kikin.nubecita.feature.composer.impl.state.DraftsLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.DraftsState
import javax.inject.Inject

/**
 * The drafts list shown from the composer's top bar. Scoped to the composer's
 * navigation entry, so it outlives the sheet being closed and reopened; it
 * reloads from the start each time the sheet opens, because drafts can change
 * from another app at any moment.
 *
 * The server's order isn't documented, so the list is always sorted by when a
 * draft was last saved, newest first.
 */
@HiltViewModel
internal class DraftsViewModel
    @Inject
    constructor(
        private val draftRepository: DraftRepository,
    ) : MviViewModel<DraftsState, DraftsEvent, DraftsEffect>(DraftsState()) {
        private var loadJob: Job? = null

        override fun handleEvent(event: DraftsEvent) {
            when (event) {
                DraftsEvent.Opened -> {
                    // A question left open when the list was closed is stale by
                    // the time it is shown again.
                    setState { copy(pendingDelete = null) }
                    reload()
                }
                DraftsEvent.Retry -> reload()
                DraftsEvent.LoadMore -> loadMore()
                is DraftsEvent.DeleteRequested -> setState { copy(pendingDelete = event.draft) }
                DraftsEvent.DeleteDismissed -> setState { copy(pendingDelete = null) }
                DraftsEvent.DeleteConfirmed -> deletePending()
            }
        }

        private fun reload() {
            loadJob?.cancel()
            setState { copy(status = DraftsLoadStatus.InitialLoading) }
            loadJob =
                viewModelScope.launch {
                    draftRepository
                        .getDrafts(cursor = null)
                        .onSuccess { page ->
                            setState { copy(status = DraftsLoadStatus.Idle, drafts = page.drafts.newestFirst(), cursor = page.cursor) }
                        }.onFailure {
                            // Keep whatever was listed before: a failed refresh
                            // shouldn't blank a list the user was looking at.
                            setState { copy(status = DraftsLoadStatus.InitialError) }
                        }
                }
        }

        private fun loadMore() {
            val current = uiState.value
            val cursor = current.cursor ?: return
            if (current.status != DraftsLoadStatus.Idle) return
            setState { copy(status = DraftsLoadStatus.Appending) }
            loadJob =
                viewModelScope.launch {
                    draftRepository
                        .getDrafts(cursor = cursor)
                        .onSuccess { page ->
                            setState {
                                val merged = (drafts + page.drafts).newestFirst()
                                copy(
                                    status = DraftsLoadStatus.Idle,
                                    drafts = merged,
                                    // A page that brought nothing new is the end,
                                    // whatever cursor came with it: a server that
                                    // never returns a null cursor would otherwise
                                    // be asked for the next page forever.
                                    cursor = page.cursor.takeIf { merged.size > drafts.size },
                                )
                            }
                        }.onFailure {
                            // Quiet: the cursor is kept, so reaching the end of
                            // the list again retries.
                            setState { copy(status = DraftsLoadStatus.Idle) }
                        }
                }
        }

        private fun deletePending() {
            val draft = uiState.value.pendingDelete ?: return
            setState { copy(pendingDelete = null, deletingIds = (deletingIds + draft.id).toImmutableSet()) }
            viewModelScope.launch {
                draftRepository
                    .delete(draft.id)
                    .onSuccess {
                        setState {
                            copy(
                                drafts = drafts.filterNot { it.id == draft.id }.toImmutableList(),
                                deletingIds = (deletingIds - draft.id).toImmutableSet(),
                            )
                        }
                        sendEffect(DraftsEffect.Deleted(draft.id))
                    }.onFailure {
                        setState { copy(deletingIds = (deletingIds - draft.id).toImmutableSet()) }
                        sendEffect(DraftsEffect.ShowDeleteError)
                    }
            }
        }

        // distinctBy: a draft saved while the list is being paged can show up
        // on two pages, and a repeated id would crash the list's keys.
        private fun List<SavedDraft>.newestFirst(): ImmutableList<SavedDraft> = distinctBy { it.id }.sortedByDescending { it.updatedAt }.toImmutableList()
    }
