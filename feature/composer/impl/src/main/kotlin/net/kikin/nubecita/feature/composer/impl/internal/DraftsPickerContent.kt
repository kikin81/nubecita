package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import net.kikin.nubecita.core.common.time.rememberRelativeTimeText
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.composer.impl.R
import net.kikin.nubecita.feature.composer.impl.state.DraftsLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.DraftsState

/**
 * The drafts list as a page that stands in for the composer's content on wide
 * windows: a top bar with a way back, then [DraftsPickerContent] without its
 * own title. Stateless, so fixtures can render it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DraftsPage(
    state: DraftsState,
    onBack: () -> Unit,
    onDraftClick: (SavedDraft) -> Unit,
    onDeleteClick: (SavedDraft) -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    showDeleteError: Boolean = false,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.composer_drafts_action), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        NubecitaIcon(
                            name = NubecitaIconName.ArrowBack,
                            contentDescription = stringResource(R.string.composer_drafts_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        DraftsPickerContent(
            state = state,
            onDraftClick = onDraftClick,
            onDeleteClick = onDeleteClick,
            onDeleteConfirm = onDeleteConfirm,
            onDeleteDismiss = onDeleteDismiss,
            onRetry = onRetry,
            onLoadMore = onLoadMore,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            showDeleteError = showDeleteError,
            showTitle = false,
        )
    }
}

/**
 * Stateless drafts list: a title, then loading, empty, error or the drafts.
 * A draft that can't be opened here says why and isn't tappable, but its bin
 * still works.
 *
 * Deleting asks in the row: the row of [DraftsState.pendingDelete] turns into
 * the question with its two answers, so no dialog opens over the list.
 *
 * @param showDeleteError The last delete failed; shown as a line above the list.
 * @param showTitle False when the host already names the list (the page's top bar).
 */
@Composable
internal fun DraftsPickerContent(
    state: DraftsState,
    onDraftClick: (SavedDraft) -> Unit,
    onDeleteClick: (SavedDraft) -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    showDeleteError: Boolean = false,
    showTitle: Boolean = true,
) {
    Column(modifier = modifier.padding(vertical = 12.dp)) {
        if (showTitle) {
            Text(
                text = stringResource(R.string.composer_drafts_action),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            )
        }
        if (showDeleteError) {
            Text(
                text = stringResource(R.string.composer_drafts_delete_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp),
            )
        }
        when {
            state.drafts.isNotEmpty() ->
                DraftsList(
                    state = state,
                    onDraftClick = onDraftClick,
                    onDeleteClick = onDeleteClick,
                    onDeleteConfirm = onDeleteConfirm,
                    onDeleteDismiss = onDeleteDismiss,
                    onRetry = onRetry,
                    onLoadMore = onLoadMore,
                )
            state.status == DraftsLoadStatus.InitialError -> DraftsLoadError(onRetry = onRetry)
            state.status == DraftsLoadStatus.InitialLoading ->
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = EmptyStateMinHeight), contentAlignment = Alignment.Center) {
                    NubecitaWavyProgressIndicator()
                }
            else ->
                Box(
                    modifier = Modifier.fillMaxWidth().heightIn(min = EmptyStateMinHeight).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.composer_drafts_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
        }
    }
}

@Composable
private fun DraftsList(
    state: DraftsState,
    onDraftClick: (SavedDraft) -> Unit,
    onDeleteClick: (SavedDraft) -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val listState = rememberLazyListState()
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val lastDraftId = state.drafts.lastOrNull()?.id
    // Asks for the next page while the last draft is on screen. It watches that
    // draft by its key, not the last visible index: the loading row under the
    // list changes the last index when it appears and again when it goes, and
    // an index-based trigger read each of those as "reached the end", so every
    // finished request started the next one. Keyed on the last draft and the
    // cursor, it fires again only when a page really added drafts; a failed
    // page is retried when the last draft is scrolled back into view.
    //
    // It reads what is laid out, not what is composed: a lazy list composes
    // rows ahead of the viewport, so an effect inside the last row would fire
    // before anyone scrolled to it.
    LaunchedEffect(listState, lastDraftId, state.cursor) {
        if (state.cursor == null || lastDraftId == null) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == lastDraftId } }
            .distinctUntilChanged()
            .filter { it }
            .collect { currentOnLoadMore() }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        if (state.status == DraftsLoadStatus.InitialError) {
            // The refresh failed but the earlier list is still on screen.
            item(key = "refresh-error", contentType = "status") { DraftsLoadError(onRetry = onRetry) }
        }
        itemsIndexed(items = state.drafts, key = { _, draft -> draft.id }, contentType = { _, _ -> "draft" }) { index, draft ->
            DraftRow(
                draft = draft,
                isDeleting = draft.id in state.deletingIds,
                isAskingToDelete = state.pendingDelete?.id == draft.id,
                onClick = { onDraftClick(draft) },
                onDeleteClick = { onDeleteClick(draft) },
                onDeleteConfirm = onDeleteConfirm,
                onDeleteDismiss = onDeleteDismiss,
            )
            // Between rows only: a rule under the last one reads as a stray line.
            if (index < state.drafts.lastIndex) HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp))
        }
        if (state.status == DraftsLoadStatus.Appending) {
            item(key = "appending", contentType = "status") {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    NubecitaWavyProgressIndicator()
                }
            }
        }
    }
}

/**
 * One draft, or the question about deleting it. The swap happens in place, so
 * the question is plainly about this draft and nothing opens on top of the list.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DraftRow(
    draft: SavedDraft,
    isDeleting: Boolean,
    isAskingToDelete: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
) {
    // The specs are built inside the lambda, when a row actually changes, not
    // on every recomposition of every row.
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = isAskingToDelete,
        transitionSpec = {
            (fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())) using
                SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }
        },
        label = "draft-row",
    ) { asking ->
        if (asking) {
            DraftDeleteQuestion(onConfirm = onDeleteConfirm, onDismiss = onDeleteDismiss)
        } else {
            DraftSummary(draft = draft, isDeleting = isDeleting, onClick = onClick, onDeleteClick = onDeleteClick)
        }
    }
}

@Composable
private fun DraftSummary(
    draft: SavedDraft,
    isDeleting: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val canOpen = draft.blocker == null && !isDeleting
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .alpha(if (isDeleting) DELETING_ALPHA else 1f)
                .then(if (canOpen) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = draft.previewText.ifBlank { stringResource(R.string.composer_drafts_no_text) },
                style = MaterialTheme.typography.bodyLarge,
                // A draft with no text is described, not quoted.
                color = if (draft.previewText.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = draftMetaLine(draft),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            draft.blocker?.let { blocker ->
                Text(
                    text = draftBlockedHint(blocker),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onDeleteClick, enabled = !isDeleting) {
            NubecitaIcon(
                name = NubecitaIconName.Delete,
                contentDescription = stringResource(R.string.composer_drafts_delete_action),
            )
        }
    }
}

/**
 * The row while it asks. The words take what the two buttons leave, and wrap:
 * "Cancelar" and "Eliminar" are wider than their English, and a narrow phone
 * has no room for all of it on one line.
 */
@Composable
private fun DraftDeleteQuestion(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    // The row changed under the reader: say what it now asks.
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.composer_drafts_delete_title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.composer_drafts_delete_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.composer_discard_cancel)) }
        TextButton(
            onClick = onConfirm,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Text(text = stringResource(R.string.composer_drafts_delete_confirm))
        }
    }
}

/** "2 h ago · 3 images · Quote": when the draft was last saved, then what it carries. */
@Composable
private fun draftMetaLine(draft: SavedDraft): String {
    val savedAt by rememberRelativeTimeText(draft.updatedAt)
    // The time text re-reads itself as it ages; the labels only change with the draft.
    val labels = remember(draft) { draft.rowLabels() }
    val parts = mutableListOf(savedAt)
    labels.forEach { parts += draftRowLabelText(it) }
    return parts.joinToString(separator = " · ")
}

@Composable
private fun draftRowLabelText(label: DraftRowLabel): String {
    val device = label.device ?: stringResource(R.string.composer_drafts_meta_other_device)
    return when (label.kind) {
        DraftRowLabel.Kind.Images -> pluralStringResource(R.plurals.composer_drafts_meta_images, label.count, label.count)
        DraftRowLabel.Kind.ImagesElsewhere ->
            pluralStringResource(R.plurals.composer_drafts_meta_images_elsewhere, label.count, label.count, device)
        DraftRowLabel.Kind.VideoElsewhere -> stringResource(R.string.composer_drafts_meta_video_elsewhere, device)
        DraftRowLabel.Kind.Quote -> stringResource(R.string.composer_drafts_meta_quote)
        DraftRowLabel.Kind.Link -> stringResource(R.string.composer_drafts_meta_link)
        DraftRowLabel.Kind.Gif -> stringResource(R.string.composer_drafts_meta_gif)
        DraftRowLabel.Kind.PostCount -> pluralStringResource(R.plurals.composer_drafts_meta_thread, label.count, label.count)
        DraftRowLabel.Kind.TooManyPosts -> pluralStringResource(R.plurals.composer_drafts_blocked_too_many_posts, label.count, label.count)
        DraftRowLabel.Kind.ContentWarning -> stringResource(R.string.composer_drafts_blocked_content_warning)
        DraftRowLabel.Kind.ListReplyRule -> stringResource(R.string.composer_drafts_blocked_list_rule)
        DraftRowLabel.Kind.Unreadable -> stringResource(R.string.composer_drafts_blocked_unreadable)
    }
}

/**
 * What the user can do about a draft that can't be opened here. A thread over
 * the limit is Nubecita's own rule, so it says what that rule is; anything else
 * came from another app, which can open it.
 */
@Composable
private fun draftBlockedHint(blocker: DraftBlocker): String =
    when (blocker) {
        DraftBlocker.TooManyPosts ->
            pluralStringResource(R.plurals.composer_drafts_blocked_too_many_posts_hint, DraftRepository.MAX_POSTS, DraftRepository.MAX_POSTS)
        DraftBlocker.ContentWarning, DraftBlocker.ListReplyRule, DraftBlocker.Unreadable -> stringResource(R.string.composer_drafts_blocked_hint)
    }

@Composable
private fun DraftsLoadError(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.composer_drafts_error),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onRetry) { Text(text = stringResource(R.string.composer_drafts_retry)) }
    }
}

private val EmptyStateMinHeight = 160.dp
private const val DELETING_ALPHA = 0.38f
