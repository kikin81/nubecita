package net.kikin.nubecita.feature.composer.impl.internal

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.feedmapping.gifAspectRatioOrNull
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.avatarFallbackFor
import net.kikin.nubecita.feature.composer.impl.ComposerViewModel
import net.kikin.nubecita.feature.composer.impl.R
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * What a post's own row can ask for. Every callback names the post it is about,
 * so a row never has to know which post is active.
 *
 * One instance is built per ViewModel and shared by every row, so the rows
 * can skip: a row's other inputs are its own post's state.
 */
@Immutable
internal class ComposerPostActions(
    val onFocused: (postId: String) -> Unit = {},
    val onMove: (postId: String, up: Boolean) -> Unit = { _, _ -> },
    val onRemove: (postId: String) -> Unit = {},
    val onPasteImages: (postId: String, uris: List<Uri>, grantHolder: Any?) -> Unit = { _, _, _ -> },
    val onRemoveAttachment: (postId: String, index: Int) -> Unit = { _, _ -> },
    val onMoveAttachment: (postId: String, from: Int, to: Int) -> Unit = { _, _, _ -> },
    val onOpenAltEditor: (postId: String, index: Int) -> Unit = { _, _ -> },
    val onRetryQuoteLoad: (postId: String) -> Unit = {},
    val onRemoveQuote: (postId: String) -> Unit = {},
    val onRemoveExternalLink: (postId: String) -> Unit = {},
    val onRemoveGif: (postId: String) -> Unit = {},
    val onRemoveVideo: (postId: String) -> Unit = {},
    val onRetryVideoUpload: (postId: String) -> Unit = {},
    val onEditVideoAlt: (postId: String) -> Unit = {},
) {
    companion object {
        /** Does nothing: previews and screenshot fixtures, which never act on a post. */
        val None = ComposerPostActions()
    }
}

/**
 * One post of the composer: the avatar rail, then the post's text and its
 * media, card or quote. A line on the rail joins this post to the next.
 *
 * The row reads only its own post, so typing in one post leaves the other
 * rows alone. The post that isn't [isActive] draws its text in
 * `onSurfaceVariant` (never reduced alpha, so the text keeps its contrast),
 * and shows its own count under the text when it is over the limit: the top
 * bar's counter is the active post's.
 *
 * @param position The post's place in the thread, from 0.
 * @param author The posting account; its name shows on the first post only.
 * @param enabled Whether the text field takes input (off while submitting, and
 *   in edit mode until the post has loaded).
 * @param focusRequest A request to focus this post's field and bring it into
 *   view, then call [onFocusRequestComplete] with it. Stays set until handled, so a request made
 *   before this row was composed still lands.
 * @param belowText Shown under the text: the first post carries the
 *   thread-wide notes (languages and audience, the edit notice).
 * @param belowSuggestions Shown under the typeahead's suggestions: the first
 *   post carries a reopened draft's media notice there.
 * @param menuSlot The ⋮ menu, its reserved width, or neither ([postMenuSlot]).
 * @param toolbarClearance Room kept below a field or a suggestion list brought into view: what the
 *   floating toolbar covers.
 */
@Composable
internal fun ComposerPostRow(
    post: ComposerPostState,
    position: Int,
    postCount: Int,
    isActive: Boolean,
    textFieldState: TextFieldState,
    videoProgress: StateFlow<Float?>,
    author: AuthorUi?,
    enabled: Boolean,
    showPlaceholder: Boolean,
    isSubmitting: Boolean,
    menuSlot: PostMenuSlot,
    typeahead: TypeaheadStatus,
    focusRequest: ComposerFocusRequest?,
    actions: ComposerPostActions,
    onSuggestionClick: (ActorUi) -> Unit,
    onFocusRequestComplete: (ComposerFocusRequest) -> Unit,
    modifier: Modifier = Modifier,
    belowText: (@Composable ColumnScope.() -> Unit)? = null,
    belowSuggestions: (@Composable ColumnScope.() -> Unit)? = null,
    toolbarClearance: Dp = ComposerToolbarClearance,
) {
    val postId = post.id
    val isFirst = position == 0
    val hasNext = position < postCount - 1
    val railColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .drawBehind {
                    if (hasNext) {
                        val x = AUTHOR_AVATAR_SIZE.toPx() / 2
                        val railX = if (layoutDirection == LayoutDirection.Ltr) x else size.width - x
                        drawLine(
                            color = railColor,
                            start = Offset(railX, (AUTHOR_AVATAR_SIZE + RAIL_GAP).toPx()),
                            end = Offset(railX, size.height - RAIL_GAP.toPx()),
                            strokeWidth = RAIL_WIDTH.toPx(),
                        )
                    }
                }
                // Inside the line's bounds, so the line runs on to the next avatar.
                .padding(bottom = if (hasNext) POST_SPACING else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NubecitaAvatar(
            model = author?.avatarUrl,
            // Decorative: the name line on the first post already says who is posting.
            contentDescription = null,
            size = AUTHOR_AVATAR_SIZE,
            fallback = author?.let { avatarFallbackFor(did = it.did, handle = it.handle, displayName = it.displayName) },
        )
        // Everything after the avatar lines up with the text column.
        Column(modifier = Modifier.weight(1f)) {
            if (isFirst && author != null) {
                Text(
                    text = author.displayName.ifBlank { author.handle },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ComposerPostField(
                postId = postId,
                position = position,
                postCount = postCount,
                isActive = isActive,
                textFieldState = textFieldState,
                enabled = enabled,
                showPlaceholder = showPlaceholder,
                focusRequest = focusRequest,
                actions = actions,
                onFocusRequestComplete = onFocusRequestComplete,
                toolbarClearance = toolbarClearance,
            )
            if (!isActive && post.isOverLimit) {
                InactivePostCount(
                    graphemeCount = post.graphemeCount,
                    modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
                )
            }
            belowText?.invoke(this)
            // `@`-mention typeahead, under the post being typed in. Renders only on
            // Suggestions / NoResults. Hidden while submitting: the VM ignores a
            // suggestion tap then, so the rows would be controls that do nothing.
            if (isActive && !isSubmitting) {
                ComposerPostSuggestions(typeahead = typeahead, onSuggestionClick = onSuggestionClick, toolbarClearance = toolbarClearance)
            }
            belowSuggestions?.invoke(this)
            ComposerPostMedia(
                post = post,
                videoProgress = videoProgress,
                isSubmitting = isSubmitting,
                actions = actions,
            )
        }
        // In a thread every row keeps the menu's width, so moving the menu to
        // another post never re-wraps the text under the user's finger.
        if (menuSlot != PostMenuSlot.None) {
            Box(modifier = Modifier.width(MENU_SLOT_WIDTH)) {
                if (menuSlot == PostMenuSlot.Menu) {
                    ComposerPostMenu(
                        canMoveUp = position > 0,
                        canMoveDown = hasNext,
                        enabled = !isSubmitting,
                        onMove = { up -> actions.onMove(postId, up) },
                        onDelete = { actions.onRemove(postId) },
                    )
                }
            }
        }
    }
}

/** What sits at the end of a post's row. */
internal enum class PostMenuSlot {
    /** A single post, or edit mode: the text takes the full width. */
    None,

    /** A thread's active post: the ⋮ menu. */
    Menu,

    /** A thread's other posts: the menu's width, kept empty. */
    Reserved,
}

/** The [PostMenuSlot] for a post: the menu on a thread's active post, its width on the others. */
internal fun postMenuSlot(
    isThread: Boolean,
    isEditing: Boolean,
    isActive: Boolean,
): PostMenuSlot =
    when {
        !isThread || isEditing -> PostMenuSlot.None
        isActive -> PostMenuSlot.Menu
        else -> PostMenuSlot.Reserved
    }

/**
 * The post's text field. Gaining focus makes the post active; a focus request
 * ([focusRequest]) focuses it, shows the keyboard and scrolls it into view.
 * In a thread it is announced as "Post i of n".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComposerPostField(
    postId: String,
    position: Int,
    postCount: Int,
    isActive: Boolean,
    textFieldState: TextFieldState,
    enabled: Boolean,
    showPlaceholder: Boolean,
    focusRequest: ComposerFocusRequest?,
    actions: ComposerPostActions,
    onFocusRequestComplete: (ComposerFocusRequest) -> Unit,
    toolbarClearance: Dp,
) {
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val windowInfo = LocalWindowInfo.current
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val currentOnFocusRequestComplete by rememberUpdatedState(onFocusRequestComplete)
    // The field's size, for the scroll below. State so the effect can wait for the
    // first measure (a post just added has none yet); read only inside the
    // effect, never in composition, so a growing field doesn't recompose the row.
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val toolbarClearancePx = with(density) { toolbarClearance.toPx() }
    // The reveal scroll runs in the row's scope, not in the effect that asks for
    // it, so only the row leaving (or a newer reveal) stops it. The rect is fixed
    // when it is passed, so it waits for the field's first measure: a post just
    // added gains focus before its first layout.
    val rowScope = rememberCoroutineScope()
    val reveal = remember(rowScope) { RevealLauncher(rowScope) }
    val revealField: () -> Unit = {
        reveal.launch {
            val measured = awaitMeasured { fieldSize }
            bringIntoViewRequester.bringIntoView(fieldRevealRect(measured, toolbarClearancePx))
        }
    }
    // Whether the field has focus, however it got it (a request or a tap). State
    // read only by the effect below, so a change doesn't recompose the row.
    var isFieldFocused by remember { mutableStateOf(false) }
    // The one place a field is revealed (the floating toolbar covers the bottom of
    // the body, so with the toolbar's clearance below it). While the field and the
    // window have focus: once on gaining focus, by a request or a tap alike, then
    // whenever the space above the keyboard shrinks and settles (the keyboard
    // opening, or the window getting smaller). Space that only grows
    // hides nothing, so it never pulls the list back to a post scrolled away from.
    // The inset and window size are read in the flow only, and only while
    // focused, so their animation frames recompose nothing. A scroll changes
    // neither, so the user's own scrolling is left alone.
    //
    // A move (⋮ → Move up / down) keeps the field focused, so it counts as a new
    // focus gain: the next space to settle with the window back reveals the post at
    // its new place, whenever the menu's popup closes and the keyboard returns. Only
    // the focused row: the neighbour it swapped with, or a post shifted while
    // unfocused, is left where it is.
    val currentPosition by rememberUpdatedState(position)
    LaunchedEffect(imeInsets, density, windowInfo, reveal) {
        revealTriggers(
            focused = snapshotFlow { isFieldFocused },
            windowFocused = snapshotFlow { windowInfo.isWindowFocused },
            space = snapshotFlow { RevealSpace(imeInsets.getBottom(density), windowInfo.containerSize) },
            moves = movedWhileFocused(positions = snapshotFlow { currentPosition }, isFocused = { isFieldFocused }),
        ).collect { revealField() }
    }
    // Keyed on the request: nothing runs until one is made, and each request (even
    // a repeat for the same post) is a new key. A disabled field can't take focus,
    // so the request waits for it to be enabled; one cancelled before focus lands
    // stays pending and runs again when the keys come back.
    LaunchedEffect(focusRequest, enabled) {
        val request = focusRequest
        if (request != null && enabled) {
            // The request can come while a dialog or the ⋮ menu's popup still has
            // the window focus (deleting a post); the keyboard opens only for the
            // focused window, so wait for it to come back.
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
            if (focusRequester.requestFocus(FocusDirection.Enter)) {
                keyboard?.show()
                // No reveal here: the focus gain reveals the field once the space
                // above the keyboard has settled (the effect above), so a request
                // reveals once, like a tap. Done once focus has landed: the request never fires twice.
                currentOnFocusRequestComplete(request)
            }
        }
    }
    val currentIsActive by rememberUpdatedState(isActive)
    val pasteReceiver = remember(actions, postId) { ImagePasteReceiver { uris, grant -> actions.onPasteImages(postId, uris, grant) } }
    val label = threadPositionLabel(position, postCount)?.let { (index, count) -> stringResource(R.string.composer_post_position, index, count) }
    ComposerTextField(
        textFieldState = textFieldState,
        enabled = enabled,
        // Until the field is ready its "what's on your mind" prompt would read as
        // a new post while an edit's post loads.
        showPlaceholder = showPlaceholder,
        active = isActive,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
                .onSizeChanged { size -> fieldSize = size }
                .bringIntoViewRequester(bringIntoViewRequester)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    isFieldFocused = it.isFocused
                    if (it.isFocused && !currentIsActive) actions.onFocused(postId)
                }
                // A hint, not a content description: on a text field a description
                // would be read instead of what has been typed.
                .then(if (label != null) Modifier.semantics { hintText = label } else Modifier)
                // Accepts pasted / keyboard-inserted images as attachments; text
                // still pastes as text.
                .contentReceiver(pasteReceiver)
                // Stable tag (surfaced as a bare resource-id via testTagsAsResourceId)
                // so the baseline-profile journey can focus + type into the composer
                // (nubecita-ioe5). The first post keeps the tag it always had.
                .testTag(if (position == 0) "composer_text_field" else "composer_text_field_$position"),
    )
}

/**
 * One focus request for a post's field. Each request is a new value (its
 * [serial]), so asking again for the same post restarts the row's focus effect
 * even when the previous request has only just completed.
 */
@Immutable
internal data class ComposerFocusRequest(
    val postId: String,
    val serial: Int,
) {
    companion object {
        /** The serial of the screen-entry request for the active post. */
        const val ENTRY = -1
    }
}

/**
 * Runs a row's reveal scroll in the row's [scope], one at a time: launching a
 * newer reveal cancels the one still in flight rather than stacking scrolls.
 */
internal class RevealLauncher(
    private val scope: CoroutineScope,
) {
    private var job: Job? = null

    fun launch(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch { block() }
    }
}

/**
 * When a field has moved in the thread: each new value of [positions] after the
 * first, while [isFocused]. A position repeated, or one changed while the field
 * isn't focused, reveals nothing.
 */
internal fun movedWhileFocused(
    positions: Flow<Int>,
    isFocused: () -> Boolean,
): Flow<Int> = positions.distinctUntilChanged().drop(1).filter { isFocused() }

/** The space a focused field is revealed in: the keyboard's height and the window's size. */
internal data class RevealSpace(
    val imeBottomPx: Int,
    val windowSize: IntSize,
) {
    /** Whether this space is smaller than [other]: a taller keyboard, or a window narrower or shorter. */
    fun isSmallerThan(other: RevealSpace): Boolean =
        imeBottomPx > other.imeBottomPx ||
            windowSize.width < other.windowSize.width ||
            windowSize.height < other.windowSize.height
}

/**
 * When to reveal a field: once when it gains focus, then each time [space]
 * settles (no new value for [settleMillis]) smaller than the last settled
 * value. Space that only grows hides nothing and reveals nothing; a change that
 * shrinks and grows back within one settle is judged by where it settles.
 *
 * Only while both [focused] and [windowFocused]: nothing while a dialog or
 * popup has the window. On regaining the window, the settled space is compared
 * with the last one settled before, so the keyboard returning to its old height
 * reveals nothing, while a smaller space (or a field that had never settled
 * any) reveals once. Losing the field's focus forgets the last space, so the
 * next focus gain reveals.
 *
 * Each of [moves] (the field moved in the thread while focused) is treated as a
 * focus gain: it forgets the last space and starts a new settle, so the next
 * space to settle while the window has focus reveals once (even at the same
 * value as before), and a later shrink reveals again. [moves] is collected only
 * while [focused], afresh at each focus gain.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
internal fun revealTriggers(
    focused: Flow<Boolean>,
    windowFocused: Flow<Boolean>,
    space: Flow<RevealSpace>,
    moves: Flow<Any?> = emptyFlow(),
    settleMillis: Long = REVEAL_SETTLE_MILLIS,
): Flow<RevealSpace> =
    focused.distinctUntilChanged().flatMapLatest { isFocused ->
        if (!isFocused) {
            emptyFlow()
        } else {
            flow {
                var lastSettled: RevealSpace? = null
                var settledGeneration = 0
                // Generation 0 is the focus gain; each move starts the next one.
                val generations = moves.scan(0) { generation, _ -> generation + 1 }
                combine(windowFocused.distinctUntilChanged(), generations) { hasWindow, generation -> hasWindow to generation }
                    .flatMapLatest { (hasWindow, generation) ->
                        if (hasWindow) space.debounce(settleMillis).map { generation to it } else emptyFlow()
                    }.collect { (generation, settled) ->
                        if (generation != settledGeneration) {
                            settledGeneration = generation
                            lastSettled = null
                        }
                        val previous = lastSettled
                        lastSettled = settled
                        if (previous == null || settled.isSmallerThan(previous)) emit(settled)
                    }
            }
        }
    }

/** How long the space above the keyboard must hold still before a field is revealed in it. */
internal const val REVEAL_SETTLE_MILLIS = 100L

/** Suspends until [size] reports a measured (non-empty) size, and returns it. */
internal suspend fun awaitMeasured(size: () -> IntSize): IntSize = measuredSizes(size).first()

/**
 * Each measured (non-empty) size [size] reports, starting with the current one.
 * `snapshotFlow` emits only when the value changes, so writing the same size
 * again (a re-layout at the same size) emits nothing.
 */
internal fun measuredSizes(size: () -> IntSize): Flow<IntSize> = snapshotFlow(size).filter { it.height > 0 }

/**
 * Brings an item of [size] into view with [clearancePx] below it, keeping its
 * top in view when the whole of it doesn't fit. The default bring-into-view rule
 * scrolls the least that lines one edge of the area up with the viewport's: an
 * area taller than the viewport whose top is below the viewport's top is lined
 * up by its top (the nearer edge), but one that already spans the viewport isn't
 * scrolled at all, which would leave its top above it. So the top edge is then
 * brought in on its own; in every other case it is already in view and that
 * second step does nothing.
 */
internal suspend fun BringIntoViewRequester.revealKeepingTop(
    size: IntSize,
    clearancePx: Float,
) {
    bringIntoView(fieldRevealRect(size, clearancePx))
    bringIntoView(topEdgeRect(size))
}

/** The top edge of an item of [size]: the area that must stay in view when it doesn't all fit. */
internal fun topEdgeRect(size: IntSize): Rect = Rect(Offset.Zero, Size(size.width.toFloat(), 1f))

/**
 * The area to bring into view for a field of [fieldSize]: the field and
 * [clearancePx] below it, the part of the body the floating toolbar covers.
 */
internal fun fieldRevealRect(
    fieldSize: IntSize,
    clearancePx: Float,
): Rect = Rect(Offset.Zero, Size(fieldSize.width.toFloat(), fieldSize.height + clearancePx))

/**
 * The "Post i of n" numbers for the post at [position] (from 0) of [postCount],
 * or null for a single post, which needs no number.
 */
internal fun threadPositionLabel(
    position: Int,
    postCount: Int,
): Pair<Int, Int>? = if (postCount > 1) (position + 1) to postCount else null

/**
 * An inactive post's count, when it is over the limit: the top bar's counter
 * shows only the active post, so a blocking post elsewhere says why here.
 */
@Composable
private fun InactivePostCount(
    graphemeCount: Int,
    modifier: Modifier = Modifier,
) {
    val limit = ComposerViewModel.MAX_GRAPHEMES
    val description = counterContentDescription(graphemeCount = graphemeCount, isOverLimit = true)
    val text =
        when (counterAnnouncement(graphemeCount, limit, isOverLimit = true)) {
            CounterAnnouncement.OverGraphemes -> labelFor(graphemeCount, limit, isOverLimit = true)
            // Over the byte limit alone there is no number to show.
            else -> description
        }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
    )
}

/**
 * The typeahead's suggestions, brought into view with the toolbar's clearance
 * below them when they appear and each time their size changes (results
 * arriving make the list taller): they may open low, under the floating
 * toolbar or the keyboard.
 */
@Composable
private fun ComposerPostSuggestions(
    typeahead: TypeaheadStatus,
    onSuggestionClick: (ActorUi) -> Unit,
    toolbarClearance: Dp,
) {
    val requester = remember { BringIntoViewRequester() }
    val showing = typeahead is TypeaheadStatus.Suggestions || typeahead is TypeaheadStatus.NoResults
    // The list's size, read only inside the effect (never in composition), so
    // results arriving don't recompose the row for it.
    var listSize by remember { mutableStateOf(IntSize.Zero) }
    val clearancePx = with(LocalDensity.current) { toolbarClearance.toPx() }
    LaunchedEffect(showing, clearancePx) {
        if (!showing) {
            // While idle or querying the list lays out nothing, so its last size
            // would stay; forget it, so the next list's reveal waits for its own
            // first measure rather than scrolling to the old list's size.
            listSize = IntSize.Zero
        } else {
            // Each new measured size once (the first measure is waited for); a
            // recomposition at the same size reveals nothing. A newer size
            // replaces a reveal still scrolling.
            measuredSizes { listSize }.collectLatest { size -> requester.revealKeepingTop(size, clearancePx) }
        }
    }
    ComposerSuggestionList(
        typeahead = typeahead,
        onSuggestionClick = onSuggestionClick,
        modifier =
            Modifier
                .onSizeChanged { size -> listSize = size }
                .bringIntoViewRequester(requester),
    )
}

/** The post's images, link card, GIF, video and quote, in that order. */
@Composable
private fun ComposerPostMedia(
    post: ComposerPostState,
    videoProgress: StateFlow<Float?>,
    isSubmitting: Boolean,
    actions: ComposerPostActions,
    modifier: Modifier = Modifier,
) {
    val postId = post.id
    Column(modifier = modifier) {
        // Horizontally-scrolling strip of the picked attachments (thumbnail, ALT
        // badge, remove; drag to reorder). Adding photos is the floating toolbar's job.
        ComposerAttachmentRow(
            attachments = post.attachments,
            isSubmitting = isSubmitting,
            onRemoveAttachment = { index -> actions.onRemoveAttachment(postId, index) },
            onMoveAttachment = { from, to -> actions.onMoveAttachment(postId, from, to) },
            onChipClick = { index -> actions.onOpenAltEditor(postId, index) },
        )
        // Gallery required-alt hint: explains why Post is disabled when a >4-image
        // gallery still has an undescribed photo. The chip ALT badges + the editor
        // filmstrip show which ones.
        if (post.isGalleryMissingAlt) {
            Text(
                text = stringResource(R.string.composer_alt_required_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // External link-preview card — renders nothing when Idle. Below the
        // attachment row (mutually exclusive with images) and above the quote
        // section (a card may coexist with a quote).
        ComposerLinkCard(
            status = post.externalLink,
            onRemove = { actions.onRemoveExternalLink(postId) },
            modifier = Modifier.padding(top = 8.dp),
            restoredUri = post.restoredLink?.takeUnless { it.isGif }?.uri,
        )
        // Picked-GIF preview — mutually exclusive with images + the link card (the
        // scanner is suppressed while a GIF is set), so at most one of these two
        // cards renders.
        post.pickedGif?.let { gif ->
            ComposerGifCard(
                gif = gif,
                onRemove = { actions.onRemoveGif(postId) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        // A GIF saved with a draft: only its URL survives, so it renders straight from that.
        post.restoredLink?.takeIf { it.isGif && post.pickedGif == null }?.let { gif ->
            ComposerGifCard(
                gifUrl = gif.uri,
                aspectRatio = gifAspectRatioOrNull(gif.uri),
                alt = null,
                onRemove = { actions.onRemoveGif(postId) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        // Attached video — mutually exclusive with images, GIF and the link card,
        // so at most one media card renders.
        post.video?.let { video ->
            ComposerVideoCard(
                video = video,
                // The flow, not a collected value: the row must not read the
                // fraction or it recomposes four times a second.
                progressFlow = videoProgress,
                onRemove = { actions.onRemoveVideo(postId) },
                onRetry = { actions.onRetryVideoUpload(postId) },
                onEditAlt = { actions.onEditVideoAlt(postId) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        // Quote section — renders nothing when not quoting. Sits at the bottom
        // (below text + attachments), matching the reader's stacked layout.
        ComposerQuoteSection(
            status = post.quotePostLoad,
            onRetryClick = { actions.onRetryQuoteLoad(postId) },
            onRemoveClick = { actions.onRemoveQuote(postId) },
        )
    }
}

/**
 * Horizontally-scrolling `LazyRow` of [ComposerAttachmentChip]s for the
 * picked attachments, beneath the post's text. Adding photos is the
 * floating toolbar's job.
 *
 * The LazyRow uses each attachment's URI string as its stable key so
 * Compose can survive list reorderings without re-laying-out the
 * surviving chips. The remove-button on each chip is gated off
 * during submission — once the upload pipeline starts reading the list,
 * mutations would race the parallel `awaitAll()` in the repository.
 */
@Composable
private fun ComposerAttachmentRow(
    attachments: ImmutableList<ComposerAttachment>,
    isSubmitting: Boolean,
    onRemoveAttachment: (Int) -> Unit,
    onMoveAttachment: (Int, Int) -> Unit,
    onChipClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val attachmentCount = attachments.size
    // LazyRow item indices map 1:1 to attachment indices, so onMove can forward
    // them as-is.
    val listState = rememberLazyListState()
    val reorderableState =
        rememberReorderableLazyListState(listState) { from, to ->
            onMoveAttachment(from.index, to.index)
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (attachmentCount > 0) {
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = attachments,
                    // URI strings are unique within a single composer
                    // session — the picker doesn't return the same URI
                    // twice and the reducer doesn't dedup beyond that.
                    key = { _, item -> item.uri.toString() },
                ) { index, attachment ->
                    ReorderableItem(reorderableState, key = attachment.uri.toString()) { _ ->
                        ComposerAttachmentChip(
                            attachment = attachment,
                            enabled = !isSubmitting,
                            onRemoveClick = { onRemoveAttachment(index) },
                            // Tap the chip to describe it (alt editor); long-press
                            // starts a drag-to-reorder; the X tap removes. Tap is
                            // gated off while submitting, matching remove/drag.
                            onClick = if (isSubmitting) null else ({ onChipClick(index) }),
                            // Disabled while submitting (the upload pipeline
                            // reads the list — mutations would race awaitAll).
                            modifier = Modifier.longPressDraggableHandle(enabled = !isSubmitting),
                        )
                    }
                }
            }
        }
    }
}

/** Posting-identity avatar at the head of each post's rail. */
private val AUTHOR_AVATAR_SIZE = 40.dp

/** Space between one post and the next; the rail line crosses it. */
private val POST_SPACING = 16.dp

/** The rail line between avatars. */
private val RAIL_WIDTH = 2.dp

/** The ⋮ menu's slot at the end of a thread's rows: the icon button's touch target. */
private val MENU_SLOT_WIDTH = 48.dp

/** Space between the rail line and the avatars it joins. */
private val RAIL_GAP = 4.dp
