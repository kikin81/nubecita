package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.feature.feed.impl.FeedHostStatus

@PreviewTest
@Preview(name = "loading", showBackground = true)
@Composable
private fun FeedChipRowLoadingScreenshot() {
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = persistentListOf(),
            pinnedLists = persistentListOf(),
            selectedFeedUri = null,
            status = FeedHostStatus.Loading,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

/**
 * A signed-out reader's row: Discover alone, selected. The guest pager has one
 * page, so this is the whole of the feed switcher a guest sees.
 */
@PreviewTest
@Preview(name = "ready-guest-discover-only", showBackground = true)
@Composable
private fun FeedChipRowReadyGuestDiscoverOnlyScreenshot() {
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = persistentListOf(PinnedFeedUi("whats-hot", "generator-discover-uri", FeedKind.Generator, "Discover", null)),
            pinnedLists = persistentListOf(),
            selectedFeedUri = "generator-discover-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
            onSignInClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-following-selected", showBackground = true)
@Composable
private fun FeedChipRowReadyFollowingSelectedScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", "avatar-url-mock"),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-generator-no-avatar-selected", showBackground = true)
@Composable
private fun FeedChipRowReadyGeneratorNoAvatarSelectedScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", "avatar-url-mock"),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "generator-discover-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-generator-with-avatar-selected", showBackground = true)
@Composable
private fun FeedChipRowReadyGeneratorWithAvatarSelectedScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", "avatar-url-mock"),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "generator-art-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-with-lists-collapsed", showBackground = true)
@Composable
private fun FeedChipRowReadyWithListsCollapsedScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
        )
    val lists =
        persistentListOf(
            PinnedFeedUi("4", "list-friends-uri", FeedKind.List, "Friends", null),
            PinnedFeedUi("5", "list-work-uri", FeedKind.List, "Work", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = lists,
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-with-list-selected", showBackground = true)
@Composable
private fun FeedChipRowReadyWithListSelectedScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
        )
    val lists =
        persistentListOf(
            PinnedFeedUi("4", "list-friends-uri", FeedKind.List, "Friends", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = lists,
            selectedFeedUri = "list-friends-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "error-fallback", showBackground = true)
@Composable
private fun FeedChipRowErrorFallbackScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.ErrorFallback,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

@PreviewTest
@Preview(name = "pinned-lists-sheet-layout-light", showBackground = true)
@Preview(
    name = "pinned-lists-sheet-layout-dark",
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PinnedListsSheetLayoutScreenshot() {
    val lists =
        persistentListOf(
            PinnedFeedUi("4", "list-friends-uri", FeedKind.List, "Friends", null),
            PinnedFeedUi("5", "list-work-uri", FeedKind.List, "Work", null),
        )
    NubecitaCanvasPreviewTheme {
        PinnedListsSheet(
            pinnedLists = lists,
            selectedFeedUri = "list-friends-uri",
            onSelectList = {},
            onDismiss = {},
        )
    }
}

/**
 * A ~250dp list pane (a 600dp two-pane window, nubecita-3aa1.7): the row is wider
 * than the pane, so it scrolls; at rest the Lists chip runs off the end and the
 * [+] is reached by scrolling (touch, a horizontal wheel, or a vertical wheel).
 * No locale variants: the visible chip labels are feed names from the fixture.
 */
@PreviewTest
@Preview(name = "ready-narrow-250dp", showBackground = true, widthDp = 250, heightDp = 56)
@Composable
private fun FeedChipRowReadyNarrowScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
        )
    val lists =
        persistentListOf(
            PinnedFeedUi("4", "list-friends-uri", FeedKind.List, "Friends", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = lists,
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
        )
    }
}

/**
 * Pager-driven selection caught mid-swipe from Following to Discover: the pill
 * spans halfway between the two chips, both of their outlines show at half
 * strength, and every chip keeps the same label colour.
 */
@PreviewTest
@Preview(name = "pager-mid-swipe", showBackground = true)
@Composable
private fun FeedChipRowPagerMidSwipeScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
            pagerPosition = { 0.5f },
            highlightedIndex = 1,
        )
    }
}

/** Pager-driven selection at rest on Following: the pill covers exactly that chip. */
@PreviewTest
@Preview(name = "pager-settled", showBackground = true)
@Composable
private fun FeedChipRowPagerSettledScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", null),
        )
    NubecitaCanvasPreviewTheme {
        FeedChipRow(
            feedChips = chips,
            pinnedLists = persistentListOf(),
            selectedFeedUri = "following-uri",
            status = FeedHostStatus.Ready,
            onSelectFeed = {},
            onSelectList = {},
            onRetry = {},
            onManageFeedsClick = {},
            onOpenListsSheet = {},
            pagerPosition = { 0f },
            highlightedIndex = 0,
        )
    }
}

/**
 * The mid-swipe pill under a right-to-left layout: the chips run from the right,
 * and the pill must span halfway between the first two from that edge.
 */
@PreviewTest
@Preview(name = "pager-mid-swipe-rtl", showBackground = true)
@Composable
private fun FeedChipRowPagerMidSwipeRtlScreenshot() {
    val chips =
        persistentListOf(
            PinnedFeedUi("1", "following-uri", FeedKind.Following, "Following", null),
            PinnedFeedUi("2", "generator-discover-uri", FeedKind.Generator, "Discover", null),
            PinnedFeedUi("3", "generator-art-uri", FeedKind.Generator, "Art", null),
        )
    // Set directly: layoutlib does not derive RTL from a preview locale.
    NubecitaCanvasPreviewTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            FeedChipRow(
                feedChips = chips,
                pinnedLists = persistentListOf(),
                selectedFeedUri = "following-uri",
                status = FeedHostStatus.Ready,
                onSelectFeed = {},
                onSelectList = {},
                onRetry = {},
                onManageFeedsClick = {},
                onOpenListsSheet = {},
                pagerPosition = { 0.5f },
                highlightedIndex = 1,
            )
        }
    }
}
