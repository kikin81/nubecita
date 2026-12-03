package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.paneKeyboardAnchor

/**
 * Whether focus should move into a pane that has just appeared: only for keyboard /
 * D-pad input ([InputMode.Keyboard]) and only when the pane was just shown.
 *
 * Touch never moves focus. That keeps the nubecita-uapw fix intact: focus pushed into
 * a pane in touch mode lands on the Search pill, which expands on focus and opens the
 * IME on every fold, unfold or rotation (see `calculateListDetailDirective`).
 */
internal fun shouldMoveFocusIntoNewPane(
    inputMode: InputMode,
    paneWasJustShown: Boolean,
): Boolean = paneWasJustShown && inputMode == InputMode.Keyboard

/**
 * Entry decorator that moves keyboard focus into a detail-pane entry when it is shown
 * (nubecita-5j0u). Entries that are not tagged `ListDetailSceneStrategy.detailPane()`
 * (list panes, `adaptiveDialog()` routes, untagged full-screen routes) are passed
 * through untouched; the `detailPlaceholder` is not an entry, so it never gets here.
 *
 * Goes LAST in the decorator list (innermost, directly around the content): it owns no
 * saved or ViewModel state, so it neither needs nor disturbs the two state decorators
 * outside it, and its `Box` wraps exactly the entry's own content.
 */
@Composable
internal fun rememberDetailPaneFocusNavEntryDecorator(): NavEntryDecorator<NavKey> =
    remember {
        NavEntryDecorator { entry ->
            if (isDetailPaneEntry(entry.metadata)) {
                DetailPaneFocus(contentKey = entry.contentKey) { entry.Content() }
            } else {
                entry.Content()
            }
        }
    }

/**
 * Wraps a detail pane's [content] in a focus requester and, when the pane is shown in
 * keyboard input mode, hands focus to its first focusable descendant.
 *
 * The pane is also a [paneKeyboardAnchor], so focus stays in it when the focused element
 * leaves composition. That happens on every network load of a thread: `PostDetailTopBar`
 * builds a new `TopAppBar` once the author arrives, the focused Back button is detached,
 * Compose clears focus from the whole hierarchy, and the shell's
 * [net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors.restore] used to pick the
 * newest other anchor, the feed list in the list pane. As the newest anchor, this pane wins
 * instead, in keyboard input mode only.
 *
 * The input mode is read inside the effect and the anchor's callback, never in composition,
 * so switching between touch and keyboard does not recompose the pane. The `Box` passes its
 * constraints through unchanged ([propagateMinConstraints]) and holds no state that changes
 * while scrolling.
 */
@Composable
internal fun DetailPaneFocus(
    contentKey: Any,
    content: @Composable () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val inputModeManager = LocalInputModeManager.current
    val keyboardAnchors = LocalKeyboardFocusAnchors.current
    // Focus lost inside the pane is placed again as if the pane had just been shown.
    val canRestoreFocus =
        remember(inputModeManager) {
            { shouldMoveFocusIntoNewPane(inputModeManager.inputMode, paneWasJustShown = true) }
        }
    LaunchedEffect(contentKey) {
        if (!shouldMoveFocusIntoNewPane(inputModeManager.inputMode, paneWasJustShown = true)) return@LaunchedEffect
        // One frame so the content's focus targets are attached. If the pane has nothing
        // focusable yet, requestFocus() returns false and focus stays where it was.
        withFrameNanos { }
        // Read the mode again: a touch can land while we wait for the frame, and touch must
        // never get a focus move. The check above only avoids scheduling the frame callback.
        if (!shouldMoveFocusIntoNewPane(inputModeManager.inputMode, paneWasJustShown = true)) return@LaunchedEffect
        focusRequester.requestFocus()
    }
    Box(
        modifier =
            Modifier
                .focusRequester(focusRequester)
                .paneKeyboardAnchor(anchors = keyboardAnchors, canTakeFocus = canRestoreFocus),
        propagateMinConstraints = true,
    ) {
        content()
    }
}

/** True for metadata built with `ListDetailSceneStrategy.detailPane()`, any scene key. */
internal fun isDetailPaneEntry(metadata: Map<String, Any>): Boolean = metadata[DetailPaneRoleKey]?.javaClass == DetailPaneRoleClass

// The role key and its detail-pane value class are internal to adaptive-navigation3, so
// read them off a sample of the public builder instead of hard-coding the key string.
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val DetailPaneSample: Map.Entry<String, Any> = ListDetailSceneStrategy.detailPane().entries.single()
private val DetailPaneRoleKey: String = DetailPaneSample.key
private val DetailPaneRoleClass: Class<out Any> = DetailPaneSample.value.javaClass
