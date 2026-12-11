package net.kikin.nubecita.feature.feed.impl

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.collections.immutable.ImmutableList
import net.kikin.nubecita.data.models.PinnedFeedUi

/**
 * Keeps the feed pager and the selected feed in step, in both directions.
 *
 * Pager to selection: a page the pager reaches by scrolling (a swipe, the
 * back gesture's return to Following, an accessibility scroll) is the
 * reader's choice and goes to [onSelectFeed].
 *
 * A page the pager reaches without scrolling is not a choice. A pager
 * measured at zero size and then at its real size again comes back on its
 * last page, and the feed host is measured that way for a frame or two when
 * the activity is reopened in a process that is still alive (nubecita-sssr:
 * the app then opened on Discover and saved it as the last feed). That move
 * is undone here: the pager goes back to the selected feed.
 *
 * Selection to pager: a selection made elsewhere (a chip, a pinned list, the
 * restored last feed) moves the pager to its page.
 */
@Composable
internal fun FeedPagerSelectionSync(
    pagerState: PagerState,
    feeds: ImmutableList<PinnedFeedUi>,
    selectedFeedUri: String?,
    onSelectFeed: (String) -> Unit,
) {
    val currentFeeds by rememberUpdatedState(feeds)
    val currentSelectedFeedUri by rememberUpdatedState(selectedFeedUri)
    val currentOnSelectFeed by rememberUpdatedState(onSelectFeed)

    LaunchedEffect(pagerState) {
        var scrolled = false
        // currentPage, not settledPage: settledPage is written by an effect
        // of the pager's own after the scroll ends, so it can still hold the
        // old page when isScrollInProgress turns false.
        snapshotFlow {
            Triple(pagerState.isScrollInProgress, pagerState.currentPage, pagerState.layoutInfo.pageSize > 0)
        }.collect { (scrolling, page, hasSize) ->
            if (scrolling) {
                scrolled = true
                return@collect
            }
            // Nothing to judge or to put right while the pager has no
            // size: a scroll back to the selected page would be undone by
            // the next zero-size measure. The pass that gives it a size
            // again comes through here.
            if (!hasSize) return@collect
            val reachedByScrolling = scrolled
            scrolled = false
            val pageUri = currentFeeds.getOrNull(page)?.uri
            if (pageUri == null || pageUri == currentSelectedFeedUri) return@collect
            if (reachedByScrolling) {
                currentOnSelectFeed(pageUri)
            } else {
                val selectedIndex = currentFeeds.indexOfFirst { it.uri == currentSelectedFeedUri }
                if (selectedIndex >= 0) pagerState.scrollToPage(selectedIndex)
            }
        }
    }

    LaunchedEffect(selectedFeedUri, feeds) {
        val targetIndex = feeds.indexOfFirst { it.uri == selectedFeedUri }
        if (targetIndex >= 0 && targetIndex != pagerState.targetPage) {
            pagerState.scrollToPage(targetIndex)
        }
    }
}
