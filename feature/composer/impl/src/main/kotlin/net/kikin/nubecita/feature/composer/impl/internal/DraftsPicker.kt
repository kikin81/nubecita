package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.feature.composer.impl.DraftsViewModel
import net.kikin.nubecita.feature.composer.impl.state.DraftsEffect
import net.kikin.nubecita.feature.composer.impl.state.DraftsEvent

/**
 * Whether the drafts list takes over the composer instead of opening as a
 * bottom sheet.
 *
 * From the medium width breakpoint up the composer is already a floating card
 * (the adaptive dialog), and a second card on top of it reads as a pile. So
 * there the list replaces the composer's content, inside the same card, and
 * adds no layer. Below the breakpoint the composer is a full-screen route and a
 * sheet over it is the ordinary thing.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun draftsOpenAsPage(): Boolean =
    currentWindowAdaptiveInfoV2()
        .windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

/**
 * The drafts list, in one of two hosts: a bottom sheet beside the composer
 * ([asPage] false), or a page that stands in for the composer's content
 * ([asPage] true). The caller picks with [draftsOpenAsPage] and puts this where
 * that host belongs.
 *
 * It owns a [DraftsViewModel] scoped to the composer's navigation entry and
 * reloads every time it appears. Picking a draft only reports it through
 * [onPick]; the composer decides what happens to the content it already holds.
 * Deleting asks in the row itself, so neither host ever shows a dialog.
 *
 * @param onDraftDelete A draft was deleted from the account.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DraftsPicker(
    asPage: Boolean,
    onPick: (SavedDraft) -> Unit,
    onDraftDelete: (draftId: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DraftsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDraftDelete by rememberUpdatedState(onDraftDelete)
    var showDeleteError by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) { viewModel.handleEvent(DraftsEvent.Opened) }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DraftsEffect.Deleted -> currentOnDraftDelete(effect.draftId)
                DraftsEffect.ShowDeleteError -> showDeleteError = true
            }
        }
    }

    val onDeleteClick: (SavedDraft) -> Unit = { draft ->
        showDeleteError = false
        viewModel.handleEvent(DraftsEvent.DeleteRequested(draft))
    }
    val onDeleteConfirm = { viewModel.handleEvent(DraftsEvent.DeleteConfirmed) }
    val onDeleteDismiss = { viewModel.handleEvent(DraftsEvent.DeleteDismissed) }
    val onRetry = { viewModel.handleEvent(DraftsEvent.Retry) }
    val onLoadMore = { viewModel.handleEvent(DraftsEvent.LoadMore) }

    // No BackHandler for a row that is asking: the question is a state of the
    // row, not a layer, so back leaves the list and the question goes with it
    // (the view model drops it when the list reopens).
    if (asPage) {
        DraftsPage(
            state = state,
            onBack = onDismiss,
            onDraftClick = onPick,
            onDeleteClick = onDeleteClick,
            onDeleteConfirm = onDeleteConfirm,
            onDeleteDismiss = onDeleteDismiss,
            onRetry = onRetry,
            onLoadMore = onLoadMore,
            modifier = modifier,
            showDeleteError = showDeleteError,
        )
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            modifier = modifier,
            // The sheet changes height while open: a row that asks is shorter,
            // a deleted row is gone. With a half-open state the sheet ignored
            // the first back after any such change.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            DraftsPickerContent(
                state = state,
                onDraftClick = onPick,
                onDeleteClick = onDeleteClick,
                onDeleteConfirm = onDeleteConfirm,
                onDeleteDismiss = onDeleteDismiss,
                onRetry = onRetry,
                onLoadMore = onLoadMore,
                showDeleteError = showDeleteError,
            )
        }
    }
}
