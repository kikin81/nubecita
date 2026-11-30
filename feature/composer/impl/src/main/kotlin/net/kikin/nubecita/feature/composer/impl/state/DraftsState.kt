package net.kikin.nubecita.feature.composer.impl.state

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.drafts.SavedDraft

/** The drafts list's load lifecycle. Exactly one applies at a time. */
internal sealed interface DraftsLoadStatus {
    /** The first page is loading, or reloading after the list was reopened. */
    data object InitialLoading : DraftsLoadStatus

    data object Idle : DraftsLoadStatus

    /** A further page is loading. */
    data object Appending : DraftsLoadStatus

    /** The first page failed. The list may still show what it had before. */
    data object InitialError : DraftsLoadStatus
}

/**
 * @property drafts Newest first.
 * @property cursor The next page's cursor, or `null` at the end of the list.
 * @property deletingIds Drafts with a delete in flight; their rows are disabled.
 * @property pendingDelete The draft the delete confirmation is asking about.
 */
internal data class DraftsState(
    val status: DraftsLoadStatus = DraftsLoadStatus.InitialLoading,
    val drafts: ImmutableList<SavedDraft> = persistentListOf(),
    val cursor: String? = null,
    val deletingIds: ImmutableSet<String> = persistentSetOf(),
    val pendingDelete: SavedDraft? = null,
) : UiState

internal sealed interface DraftsEvent : UiEvent {
    /** The list was shown. Reloads from the start every time. */
    data object Opened : DraftsEvent

    data object Retry : DraftsEvent

    /** The end of the list was reached. */
    data object LoadMore : DraftsEvent

    data class DeleteRequested(
        val draft: SavedDraft,
    ) : DraftsEvent

    data object DeleteConfirmed : DraftsEvent

    data object DeleteDismissed : DraftsEvent
}

internal sealed interface DraftsEffect : UiEffect {
    data object ShowDeleteError : DraftsEffect

    /** The draft is gone from the account, so the composer can forget it if it had it open. */
    data class Deleted(
        val draftId: String,
    ) : DraftsEffect
}
