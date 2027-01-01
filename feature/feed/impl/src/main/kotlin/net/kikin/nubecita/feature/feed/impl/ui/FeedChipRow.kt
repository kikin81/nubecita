package net.kikin.nubecita.feature.feed.impl.ui

import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet
import net.kikin.nubecita.designsystem.component.shimmer
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.feed.impl.FeedHostStatus
import net.kikin.nubecita.feature.feed.impl.R
import net.kikin.nubecita.designsystem.R as DesignR

/**
 * Horizontally scrollable chip row switcher for the main Feed.
 * Displays pinned feeds (`Following` + `Generator`) as individual [FilterChip]s,
 * collapses pinned lists behind a single disclosure chip, and appends a
 * trailing `[＋]` button to manage feeds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedChipRow(
    feedChips: ImmutableList<PinnedFeedUi>,
    pinnedLists: ImmutableList<PinnedFeedUi>,
    selectedFeedUri: String?,
    status: FeedHostStatus,
    onSelectFeed: (String) -> Unit,
    onSelectList: (String) -> Unit,
    onRetry: () -> Unit,
    onManageFeedsClick: () -> Unit,
    onOpenListsSheet: () -> Unit,
    modifier: Modifier = Modifier,
    // Hoisted by FeedHost (above its per-feed SaveableStateProvider) so the row's
    // scroll is a single global position, not saved/restored per feed — otherwise
    // a switch would jump to the new feed's saved offset before animating. Default
    // is a local state for previews/tests.
    chipListState: LazyListState = rememberLazyListState(),
    // The feed pager's position (`currentPage + currentPageOffsetFraction`), read
    // in the draw phase only. When set, a pill drawn behind the chips slides
    // between them as the pager moves, so a swipe moves the selection with the
    // finger; chip i is pager page i (see [chipIndicatorSpan]). [highlightedIndex]
    // is the pager's current page and carries the selected state for
    // accessibility. In this mode the chips draw no container or outline of their
    // own and keep one label colour, so nothing flips at the swipe's midpoint: the
    // pill and the row-drawn outlines (faded by distance from the pager) show the
    // selection. Null keeps the chips' own selected styling, for hosts without a
    // pager.
    pagerPosition: (() -> Float)? = null,
    highlightedIndex: Int = -1,
    // Set for a guest: managing feeds needs an account, so the row's trailing
    // action is "Sign in" instead of the add-feeds button.
    onSignInClick: (() -> Unit)? = null,
) {
    val followsPager = pagerPosition != null
    val chipColors =
        if (followsPager) {
            FilterChipDefaults.filterChipColors().let { colors ->
                colors.copy(
                    selectedContainerColor = Color.Transparent,
                    selectedLabelColor = colors.labelColor,
                    selectedLeadingIconColor = colors.leadingIconColor,
                    selectedTrailingIconColor = colors.trailingIconColor,
                )
            }
        } else {
            FilterChipDefaults.filterChipColors()
        }
    if (status == FeedHostStatus.Loading) {
        LazyRow(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(count = 3, key = { "shimmer-chip-$it" }) { index ->
                val width =
                    when (index) {
                        0 -> 80.dp
                        1 -> 100.dp
                        else -> 60.dp
                    }
                Box(
                    modifier =
                        Modifier
                            .width(width)
                            .height(32.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .shimmer(),
                )
            }
        }
    } else {
        val activeList =
            remember(selectedFeedUri, pinnedLists) {
                pinnedLists.firstOrNull { it.uri == selectedFeedUri }
            }
        val isListSelected = activeList != null
        val listsLabel =
            if (activeList != null) {
                stringResource(R.string.feed_lists_chip_selected, activeList.displayName)
            } else {
                stringResource(R.string.feed_lists_chip_collapsed)
            }

        // Bring the selected chip fully into view, scrolling only as far as that
        // takes: a chip already on screen leaves the row still, so the pill glides
        // between chips instead of the row shoving its neighbours off the edge.
        // [chipListState] is hoisted to FeedHost so this scrolls from the row's
        // persisted position (no per-feed reset/flicker).
        val selectedChipIndex = selectedFeedChipIndex(feedChips, pinnedLists, selectedFeedUri)
        LaunchedEffect(selectedChipIndex) {
            if (selectedChipIndex < 0) return@LaunchedEffect
            val layoutInfo = chipListState.layoutInfo
            when (
                val reveal =
                    chipReveal(
                        index = selectedChipIndex,
                        items = layoutInfo.visibleItemsInfo,
                        viewportEndOffset = layoutInfo.viewportEndOffset,
                        afterContentPadding = layoutInfo.afterContentPadding,
                    )
            ) {
                ChipReveal.None -> Unit
                ChipReveal.ToItem -> chipListState.animateScrollToItem(selectedChipIndex)
                is ChipReveal.By -> chipListState.animateScrollBy(reveal.px)
            }
        }
        val outlinedChipCount = feedChips.size + if (pinnedLists.isNotEmpty()) 1 else 0

        // A mouse's vertical wheel scrolls the row sideways, so a reader with
        // no horizontal wheel or touch screen can still reach the chips and the
        // [+] that a narrow pane (~250dp) pushes past the end (nubecita-3aa1.7).
        val wheelPxPerTick = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
        LazyRow(
            state = chipListState,
            modifier =
                modifier
                    .fillMaxWidth()
                    .verticalWheelScrollsSideways(chipListState, wheelPxPerTick)
                    .then(
                        if (pagerPosition != null) {
                            Modifier.slidingChipIndicator(
                                listState = chipListState,
                                position = pagerPosition,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                outlineCorner = MaterialTheme.shapes.medium.topStart,
                                chipHeight = FilterChipDefaults.Height,
                                outlinedCount = outlinedChipCount,
                                outlineColor = MaterialTheme.colorScheme.outlineVariant,
                                outlineWidth = CHIP_OUTLINE_WIDTH,
                            )
                        } else {
                            Modifier
                        },
                    ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(feedChips, key = { _, feed -> feed.uri }) { index, feed ->
                val isSelected = if (followsPager) index == highlightedIndex else feed.uri == selectedFeedUri
                FilterChip(
                    selected = isSelected,
                    colors = chipColors,
                    // In pager mode the row draws this outline, faded by swipe distance.
                    border = if (followsPager) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = isSelected),
                    onClick = { onSelectFeed(feed.uri) },
                    label = { Text(feed.displayName) },
                    shapes = FilterChipDefaults.shapes(),
                    leadingIcon = {
                        when (feed.kind) {
                            FeedKind.Following -> {
                                NubecitaIcon(
                                    name = NubecitaIconName.Home,
                                    contentDescription = null,
                                )
                            }
                            FeedKind.Generator -> {
                                if (feed.avatarUrl != null) {
                                    NubecitaAvatar(
                                        model = feed.avatarUrl,
                                        contentDescription = null,
                                        size = 18.dp,
                                    )
                                } else {
                                    NubecitaIcon(
                                        name = NubecitaIconName.LocalFireDepartment,
                                        contentDescription = null,
                                    )
                                }
                            }
                            FeedKind.List -> null
                        }
                    },
                    modifier =
                        Modifier.semantics {
                            role = Role.Tab
                        },
                )
            }

            if (pinnedLists.isNotEmpty()) {
                item(key = "lists-disclosure-chip") {
                    val a11yDescription =
                        if (activeList != null) {
                            "Pinned lists, active: ${activeList.displayName}. Tap to select a different list."
                        } else {
                            "Pinned lists. Tap to expand list picker."
                        }
                    FilterChip(
                        // The active list is the pager's last page, right after the feed chips.
                        selected = if (followsPager) highlightedIndex == feedChips.size else isListSelected,
                        colors = chipColors,
                        border =
                            if (followsPager) {
                                null
                            } else {
                                FilterChipDefaults.filterChipBorder(enabled = true, selected = isListSelected)
                            },
                        onClick = onOpenListsSheet,
                        label = { Text(listsLabel) },
                        shapes = FilterChipDefaults.shapes(),
                        trailingIcon = {
                            NubecitaIcon(
                                name = NubecitaIconName.ExpandMore,
                                contentDescription = null,
                            )
                        },
                        modifier =
                            Modifier.semantics {
                                role = Role.Button
                                contentDescription = a11yDescription
                            },
                    )
                }
            }

            if (status == FeedHostStatus.ErrorFallback) {
                item(key = "retry-chip") {
                    FilterChip(
                        selected = false,
                        onClick = onRetry,
                        label = { Text("Retry") },
                        shapes = FilterChipDefaults.shapes(),
                        leadingIcon = {
                            NubecitaIcon(
                                name = NubecitaIconName.Error,
                                contentDescription = null,
                                filled = true,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        colors =
                            FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                labelColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                    )
                }
            }

            if (onSignInClick != null) {
                item(key = "sign-in-button") {
                    TextButton(onClick = onSignInClick) {
                        Text(stringResource(DesignR.string.sign_in_prompt_sign_in))
                    }
                }
            } else {
                item(key = "add-feeds-button") {
                    IconButton(
                        onClick = onManageFeedsClick,
                        modifier = Modifier.size(32.dp),
                    ) {
                        NubecitaIcon(
                            name = NubecitaIconName.Add,
                            contentDescription = stringResource(R.string.feed_add_feeds_button_content_description),
                            filled = true,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Turns an unconsumed vertical mouse-wheel tick over the row into a sideways
 * scroll. A horizontal wheel (or a trackpad's sideways swipe) is left to the
 * row's own scrolling, which already handles it. Only wheel events reach this
 * code, never touch or drag, so the row's touch behaviour does not change.
 */
private fun Modifier.verticalWheelScrollsSideways(
    state: LazyListState,
    pxPerTick: Float,
): Modifier =
    pointerInput(state, pxPerTick) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type != PointerEventType.Scroll) continue
                val change = event.changes.firstOrNull() ?: continue
                if (change.isConsumed) continue
                val delta = sidewaysWheelDelta(change.scrollDelta, pxPerTick) ?: continue
                if (!state.canScrollForward && !state.canScrollBackward) continue
                state.dispatchRawDelta(delta)
                change.consume()
            }
        }
    }

/**
 * Pixels to scroll the chip row for one wheel event, or null to leave it alone:
 * only a purely vertical wheel scroll is turned sideways. A positive scroll
 * delta (wheel down) moves toward the end of the row.
 */
internal fun sidewaysWheelDelta(
    scrollDelta: Offset,
    pxPerTick: Float,
): Float? =
    if (scrollDelta.x == 0f && scrollDelta.y != 0f && scrollDelta.y.isFinite()) {
        scrollDelta.y * pxPerTick
    } else {
        null
    }

/**
 * The [FeedChipRow] item index to scroll the selected feed/list to the start.
 *
 * - A selected feed chip maps to its position in [feedChips].
 * - A selected pinned **list** is represented by the single "lists" disclosure
 *   chip, which renders right after the feed chips → index [feedChips]`.size`.
 * - `-1` when nothing matches (no selection, or a uri not present) → no scroll.
 *
 * Extracted (and `internal`) so the index logic is unit-tested without a Compose
 * harness; the row's `LaunchedEffect` just consumes the result.
 */
internal fun selectedFeedChipIndex(
    feedChips: List<PinnedFeedUi>,
    pinnedLists: List<PinnedFeedUi>,
    selectedFeedUri: String?,
): Int {
    if (selectedFeedUri == null) return -1
    val feedIdx = feedChips.indexOfFirst { it.uri == selectedFeedUri }
    if (feedIdx >= 0) return feedIdx
    if (pinnedLists.any { it.uri == selectedFeedUri }) return feedChips.size
    return -1
}

/**
 * Bottom sheet picker for pinned lists.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PinnedListsSheet(
    pinnedLists: ImmutableList<PinnedFeedUi>,
    selectedFeedUri: String?,
    onSelectList: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val scope = rememberCoroutineScope()

    NubecitaModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier.testTag("pinned_lists_sheet"),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.feed_lists_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            // Rows span the full sheet width (no horizontal contentPadding):
            // the header's 16dp content margin then aligns exactly with the
            // SegmentedListItem's own internal leading inset, so the title
            // sits flush with the row labels without reproducing M3's
            // (non-public) ListItemStartPadding as a magic number.
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(pinnedLists, key = { _, list -> list.uri }) { index, list ->
                    val isSelected = list.uri == selectedFeedUri
                    val itemClick = {
                        scope
                            .launch {
                                sheetState.hide()
                            }.invokeOnCompletion {
                                if (!sheetState.isVisible) {
                                    onDismiss()
                                    onSelectList(list.uri)
                                }
                            }
                    }
                    SegmentedListItem(
                        selected = isSelected,
                        onClick = { itemClick() },
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = pinnedLists.size),
                        colors =
                            ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        trailingContent = {
                            RadioButton(
                                selected = isSelected,
                                onClick = { itemClick() },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(list.displayName)
                    }
                }
            }
        }
    }
}

/** The unselected filter chip's outline width (M3 FilterChip token), drawn by the row in pager mode. */
private val CHIP_OUTLINE_WIDTH = 1.dp
