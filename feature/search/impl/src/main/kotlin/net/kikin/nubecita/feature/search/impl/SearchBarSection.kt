package net.kikin.nubecita.feature.search.impl

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExpandedDockedSearchBar
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.input.isExitKeyUp
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.textEntryPopupProperties

/**
 * The text the field reverts to when the search bar collapses without a
 * submit (the back affordance): the last submitted query when the body is
 * showing [SearchPhase.Results], otherwise blank. Keeps the collapsed pill
 * text consistent with the body underneath it.
 */
internal fun revertTargetFor(phase: SearchPhase): String = (phase as? SearchPhase.Results)?.query ?: ""

/** What a key pressed in the search field does. */
internal enum class SearchFieldKey {
    /** Not handled here: typing, Back, anything on the collapsed bar, and Esc during an IME composition. */
    PassThrough,

    /** Esc going down on the expanded bar: held so the bar's back path does not also see it. */
    Consume,

    /** Esc released on the expanded bar: revert the typed text and collapse. */
    CancelAndCollapse,
}

/**
 * Only a hardware Esc on the expanded bar is handled; Back keeps going through
 * the bar's own dismiss path, so what Back does is unchanged. While the input
 * method is composing ([isComposing]), Esc is left to it so it can cancel the
 * composition.
 */
internal fun searchFieldKey(
    key: Key,
    type: KeyEventType,
    isExpanded: Boolean,
    isComposing: Boolean,
): SearchFieldKey =
    when {
        !isExpanded || isComposing || key != Key.Escape -> SearchFieldKey.PassThrough
        isExitKeyUp(key, type) -> SearchFieldKey.CancelAndCollapse
        else -> SearchFieldKey.Consume
    }

/**
 * The Material 3 Expressive search bar for the Search tab: a collapsed
 * full-corner [SearchBar] pill that expands into an
 * [ExpandedFullScreenSearchBar] typing overlay. A single shared
 * [SearchBarDefaults.InputField] backs both so the component animates the
 * collapse/expand transition.
 *
 * The [searchBarState] is owned by the screen Composable (not the
 * ViewModel) — it is animation/runtime state, like scroll position. The
 * overlay content is driven by the *live* query text ([currentQuery]):
 * blank → the recent-search list, non-blank → [SearchTypeaheadScreen]. The
 * body beneath the collapsed pill is driven by `SearchPhase` in the caller.
 *
 * Collapse semantics:
 *  - `onSearch` (IME action / "Search for {q}" CTA) collapses the bar after
 *    [onSubmit] persists the query.
 *  - The leading back affordance (shown only while expanded) collapses the
 *    bar and reverts the field to [revertTarget] (the last submitted query,
 *    or blank), so the pill text and the body stay consistent.
 *
 * The expanded container is width-gated by [isAtLeastMedium]: Compact uses
 * [ExpandedFullScreenSearchBar] (full-window); Medium/Expanded uses
 * [ExpandedDockedSearchBar], a popup scoped to the list-pane region so the
 * list-detail detail pane stays visible. The collapsed pill, [inputField],
 * [searchBarState], and overlay content are shared across both widths.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SearchBarSection(
    textFieldState: TextFieldState,
    searchBarState: SearchBarState,
    isQueryBlank: Boolean,
    currentQuery: String,
    recentSearches: ImmutableList<String>,
    revertTarget: String,
    onSubmit: () -> Unit,
    onChipTap: (String) -> Unit,
    onChipRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    isAtLeastMedium: Boolean,
    onNavigateToActor: (handle: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val isExpanded = searchBarState.targetValue == SearchBarValue.Expanded
    val collapse: () -> Unit = { scope.launch { searchBarState.animateToCollapsed() } }
    // Leaving the expanded bar without submitting: the back arrow and a
    // hardware Esc revert the field to [revertTarget] and collapse, so the
    // pill text matches the body underneath it. Back is left alone: it goes
    // through the bar's own dismiss path (collapse, typed text kept).
    val cancelAndCollapse: () -> Unit = {
        textFieldState.setTextAndPlaceCursorAtEnd(revertTarget)
        collapse()
    }

    // Tapping a person in the typeahead must collapse the expanded bar BEFORE
    // navigating, otherwise the bar stays Expanded and the overlay's own back
    // handler hijacks the back gesture from the pushed screen (you get bounced
    // back and can't return to Search — nubecita-m4jc). The collapse is awaited
    // here, in SearchBarSection's scope (which outlives the overlay / the
    // typeahead screen), then [onNavigateToActor] fires. The animation
    // completes while the Search entry is still composed, so the saved
    // SearchBarState is Collapsed when the destination is pushed. Navigation
    // itself is owned by the stateful SearchScreen and passed in, so this
    // composable (always composed, even collapsed) never touches the nav
    // CompositionLocal — keeping the stateless body's previews navigator-free.
    val onSelectActor: (String) -> Unit = { handle ->
        scope.launch {
            searchBarState.animateToCollapsed()
            onNavigateToActor(handle)
        }
    }

    val inputField =
        @Composable {
            SearchBarDefaults.InputField(
                // Stable tag (surfaced as a bare resource-id via
                // testTagsAsResourceId) so the baseline-profile journey can
                // focus + type a query (nubecita-ioe5).
                // fillMaxWidth: the docked dropdown is exactly as wide as its input
                // field (capped at the collapsed pill's width), so a wrapping
                // field would leave the dropdown narrower than the pill.
                //
                // The Esc intercept runs before the soft-keyboard stage, which is
                // ahead of the expanded bar's popup turning Esc into a back event,
                // so Esc can cancel without changing what Back does.
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .testTag("search_input")
                        .onInterceptKeyBeforeSoftKeyboard { event ->
                            when (
                                searchFieldKey(
                                    key = event.key,
                                    type = event.type,
                                    isExpanded = isExpanded,
                                    isComposing = textFieldState.composition != null,
                                )
                            ) {
                                SearchFieldKey.PassThrough -> false
                                SearchFieldKey.Consume -> true
                                SearchFieldKey.CancelAndCollapse -> {
                                    cancelAndCollapse()
                                    true
                                }
                            }
                        },
                textFieldState = textFieldState,
                searchBarState = searchBarState,
                onSearch = {
                    // Only collapse when there is something to search for; a
                    // blank IME-Search is a no-op that should keep the overlay
                    // open (still showing recents) rather than dead-end-collapse.
                    val hasQuery = textFieldState.text.isNotBlank()
                    onSubmit()
                    if (hasQuery) collapse()
                },
                placeholder = { Text(stringResource(R.string.search_input_hint)) },
                leadingIcon = {
                    if (isExpanded) {
                        IconButton(onClick = cancelAndCollapse) {
                            NubecitaIcon(
                                name = NubecitaIconName.ArrowBack,
                                contentDescription = stringResource(R.string.search_input_back_content_desc),
                            )
                        }
                    } else {
                        NubecitaIcon(
                            name = NubecitaIconName.Search,
                            contentDescription = stringResource(R.string.search_input_leading_icon_content_desc),
                        )
                    }
                },
                trailingIcon = {
                    if (!isQueryBlank) {
                        IconButton(onClick = { textFieldState.clearText() }) {
                            NubecitaIcon(
                                name = NubecitaIconName.Close,
                                contentDescription = stringResource(R.string.search_input_clear_content_desc),
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }

    SearchBar(
        state = searchBarState,
        inputField = inputField,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
    // Shared expanded-overlay content, identical across widths. Submitting
    // from inside the overlay (tapping a recent row or the "Search for {q}"
    // CTA) collapses the bar so the results show; removing a chip / clearing
    // all keeps the overlay open.
    val overlayContent: @Composable ColumnScope.() -> Unit = {
        SearchOverlayContent(
            isQueryBlank = isQueryBlank,
            currentQuery = currentQuery,
            recentSearches = recentSearches,
            onChipTap = {
                onChipTap(it)
                collapse()
            },
            onChipRemove = onChipRemove,
            onClearAll = onClearAll,
            onCommitQuery = {
                onSubmit()
                collapse()
            },
            onSelectActor = onSelectActor,
        )
    }
    // Width-gated expanded container: docked (pane-scoped) on Medium/Expanded
    // so the list-detail detail pane stays visible (the Gmail behavior, and
    // Google's documented tablet recommendation); full-screen on Compact.
    // The contained full-screen variant is deliberately NOT used — it covers
    // the whole window even inside a list-detail pane (verified on-device).
    if (isAtLeastMedium) {
        ExpandedDockedSearchBar(
            state = searchBarState,
            inputField = inputField,
            // The default properties close the bar on the first key typed on Android XR.
            properties = textEntryPopupProperties(clippingEnabled = false),
        ) { overlayContent() }
    } else {
        ExpandedFullScreenSearchBar(state = searchBarState, inputField = inputField) { overlayContent() }
    }
}

/**
 * Content of the expanded search overlay. Driven by the live query text:
 * blank shows the recent-search list, non-blank shows the existing
 * [SearchTypeaheadScreen] (top-match + people suggestions + the
 * "Search for {q}" CTA).
 */
@Composable
private fun ColumnScope.SearchOverlayContent(
    isQueryBlank: Boolean,
    currentQuery: String,
    recentSearches: ImmutableList<String>,
    onChipTap: (String) -> Unit,
    onChipRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    onCommitQuery: () -> Unit,
    onSelectActor: (String) -> Unit,
) {
    if (isQueryBlank) {
        RecentSearchOverlayList(
            items = recentSearches,
            onItemTap = onChipTap,
            onItemRemove = onChipRemove,
            onClearAll = onClearAll,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    } else {
        SearchTypeaheadScreen(
            currentQuery = currentQuery,
            onCommitQuery = onCommitQuery,
            onSelectActor = onSelectActor,
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}

/**
 * Vertical list of recent searches shown in the expanded overlay's blank
 * state. Each row taps through via [onItemTap]; the trailing X fires
 * [onItemRemove]. A "Clear all" text action in the header fires
 * [onClearAll]. Renders nothing when [items] is empty.
 *
 * Uses the [NubecitaIconName.Search] glyph as the leading marker rather
 * than a history/clock glyph — the design-system font is a vendored subset
 * and adding a new glyph requires regenerating the whole font (avoided).
 */
@Composable
private fun RecentSearchOverlayList(
    items: ImmutableList<String>,
    onItemTap: (String) -> Unit,
    onItemRemove: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    LazyColumn(modifier = modifier) {
        item(key = "recent-header") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_recent_section_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClearAll) {
                    Text(stringResource(R.string.search_recent_clear_all))
                }
            }
        }
        items(items = items, key = { it }) { query ->
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onItemTap(query) }
                        .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                NubecitaIcon(
                    name = NubecitaIconName.Search,
                    contentDescription = null,
                )
                Text(
                    text = query,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(vertical = 16.dp),
                )
                IconButton(onClick = { onItemRemove(query) }) {
                    NubecitaIcon(
                        name = NubecitaIconName.Close,
                        contentDescription = stringResource(R.string.search_recent_remove_content_desc),
                    )
                }
            }
        }
    }
}
