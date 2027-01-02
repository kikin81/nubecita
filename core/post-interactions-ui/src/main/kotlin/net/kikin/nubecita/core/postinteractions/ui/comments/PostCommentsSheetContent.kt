package net.kikin.nubecita.core.postinteractions.ui.comments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.designsystem.adaptive.LocalSheetHiddenHeightPx

/**
 * Top-level content for the post comments sheet: [PostCommentsList] with a pinned
 * [DockedCommentPill] below it.
 *
 * The list ends where the bar starts. The bar's height is not a constant (it
 * includes [windowInsets], 24dp with gesture navigation and 48dp with three
 * buttons), so a fixed padding under the list left the end of a thread behind
 * the bar (nubecita-l7tb).
 */
@Composable
fun PostCommentsSheetContent(
    state: PostCommentsState,
    onLikeClick: (CommentItemUi) -> Unit,
    onRetryClick: () -> Unit,
    onRefresh: () -> Unit,
    onOpenComposer: () -> Unit,
    modifier: Modifier = Modifier,
    currentUserAvatarUrl: String? = null,
    onAuthorClick: ((AuthorUi) -> Unit)? = null,
    onFacetTap: ((FacetTarget) -> Unit)? = null,
    onCommentClick: ((CommentItemUi) -> Unit)? = null,
    // Another post has other comments, read from the top.
    lazyListState: LazyListState = key(state.postUri) { rememberLazyListState() },
    windowInsets: WindowInsets = WindowInsets.navigationBars,
) {
    Column(modifier = modifier.fillMaxSize()) {
        PostCommentsList(
            state = state,
            onLikeClick = onLikeClick,
            onRetryClick = onRetryClick,
            onRefresh = onRefresh,
            onAuthorClick = onAuthorClick,
            onFacetTap = onFacetTap,
            onCommentClick = onCommentClick,
            contentPadding = PaddingValues(bottom = LIST_END_GAP),
            lazyListState = lazyListState,
            modifier = Modifier.weight(1f),
        )

        // Last in the content, which a partially-expanded bottom sheet lays out
        // below the window — so pull it back up by however much of the sheet is
        // hidden, over the end of the list. In any other host that value is zero
        // and the bar stays under the list (nubecita-970o).
        val hiddenPx = LocalSheetHiddenHeightPx.current
        DockedCommentPill(
            onClick = onOpenComposer,
            userAvatarUrl = currentUserAvatarUrl,
            windowInsets = windowInsets,
            modifier = Modifier.offset { IntOffset(x = 0, y = -hiddenPx()) },
        )
    }
}

/** Air between the last comment and the bar. */
private val LIST_END_GAP = 8.dp
