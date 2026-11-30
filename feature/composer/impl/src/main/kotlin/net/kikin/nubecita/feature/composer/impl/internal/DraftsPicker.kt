package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.feature.composer.impl.DraftsViewModel
import net.kikin.nubecita.feature.composer.impl.R
import net.kikin.nubecita.feature.composer.impl.state.DraftsEffect
import net.kikin.nubecita.feature.composer.impl.state.DraftsEvent

/**
 * The drafts list, shown the way the language and audience pickers are: a
 * bottom sheet on Compact widths, a centred card above that.
 *
 * It owns a [DraftsViewModel] scoped to the composer's navigation entry and
 * reloads every time it appears. Picking a draft only reports it through
 * [onPick]; the composer decides what happens to the content it already holds.
 *
 * @param onDraftDelete A draft was deleted from the account.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun DraftsPicker(
    onPick: (SavedDraft) -> Unit,
    onDraftDelete: (draftId: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DraftsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnDraftDelete by rememberUpdatedState(onDraftDelete)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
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

    val content: @Composable () -> Unit = {
        DraftsPickerContent(
            state = state,
            onDraftClick = onPick,
            onDeleteClick = { draft ->
                showDeleteError = false
                viewModel.handleEvent(DraftsEvent.DeleteRequested(draft))
            },
            onRetry = { viewModel.handleEvent(DraftsEvent.Retry) },
            onLoadMore = { viewModel.handleEvent(DraftsEvent.LoadMore) },
            showDeleteError = showDeleteError,
        )
    }

    val isCompact =
        !currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    if (isCompact) {
        ModalBottomSheet(onDismissRequest = onDismiss, modifier = modifier) { content() }
    } else {
        Popup(
            alignment = Alignment.Center,
            onDismissRequest = onDismiss,
            properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true),
        ) {
            // The Box fills the window so the card can be centred, which makes
            // the whole window "inside" the popup: dismissOnClickOutside never
            // fires. A tap on the Box, outside the card, dismisses instead.
            Box(
                modifier =
                    modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onTap = { currentOnDismiss() }) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier =
                        Modifier
                            .widthIn(max = PopupMaxWidth)
                            .heightIn(max = PopupMaxHeight)
                            // Swallow taps on the card's own empty areas.
                            .pointerInput(Unit) { detectTapGestures() },
                    shape = AlertDialogDefaults.shape,
                    color = AlertDialogDefaults.containerColor,
                    tonalElevation = AlertDialogDefaults.TonalElevation,
                ) {
                    content()
                }
            }
        }
    }

    if (state.pendingDelete != null) {
        ComposerDiscardDialog(
            actions =
                persistentListOf(
                    ComposerDialogAction(
                        label = R.string.composer_discard_cancel,
                        onClick = { viewModel.handleEvent(DraftsEvent.DeleteDismissed) },
                    ),
                    ComposerDialogAction(
                        label = R.string.composer_drafts_delete_confirm,
                        destructive = true,
                        onClick = { viewModel.handleEvent(DraftsEvent.DeleteConfirmed) },
                    ),
                ),
            onDismiss = { viewModel.handleEvent(DraftsEvent.DeleteDismissed) },
            title = R.string.composer_drafts_delete_title,
            message = R.string.composer_drafts_delete_message,
        )
    }
}

private val PopupMaxWidth = 480.dp
private val PopupMaxHeight = 560.dp
