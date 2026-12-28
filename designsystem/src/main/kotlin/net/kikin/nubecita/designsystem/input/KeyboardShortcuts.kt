package net.kikin.nubecita.designsystem.input

import android.content.res.Configuration
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.focus.restoreFocusedChild
import androidx.compose.ui.focus.saveFocusedChild
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch

/**
 * Whether a hardware (QWERTY) keyboard is attached and usable: a Bluetooth or USB keyboard,
 * an XR headset's paired keyboard, a Chromebook. Keyboard shortcuts and their focus anchors
 * are gated on this, so a touch-only phone composes exactly what it did before.
 *
 * Read from [LocalConfiguration], which recomposes when a keyboard is plugged in or removed.
 */
@Composable
@ReadOnlyComposable
fun rememberHasHardwareKeyboard(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.keyboard == Configuration.KEYBOARD_QWERTY &&
        configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
}

/**
 * A key press of [key] with no modifier held: the trigger for single-letter shortcuts
 * (`j`, `k`, `r`, `l`, `/`). Key-up and auto-repeat do not match, so holding a key fires
 * the action once.
 *
 * Handle these in `Modifier.onKeyEvent`, never `onPreviewKeyEvent`: a focused text field
 * consumes printable keys before they bubble up to an ancestor's `onKeyEvent`, which is
 * what keeps typing a `j` in the composer or search field from firing a shortcut.
 */
fun KeyEvent.isPlainPress(key: Key): Boolean = isFirstPress(key) && !isCtrlPressed && !isAltPressed && !isMetaPressed && !isShiftPressed

/** A key press of Ctrl+[key] (Shift, Alt and Meta released): app-wide commands. */
fun KeyEvent.isCtrlPress(key: Key): Boolean = isFirstPress(key) && isCtrlPressed && !isAltPressed && !isMetaPressed && !isShiftPressed

private fun KeyEvent.isFirstPress(key: Key): Boolean = type == KeyEventType.KeyDown && this.key == key && nativeKeyEvent.repeatCount == 0

/**
 * The keyboard focus anchors currently on screen, most recent last. When focus leaves the app
 * entirely (the focused element left composition: a dialog closed, a pane popped, a list item
 * scrolled away), the shell calls [restore] so the next key still has somewhere to go.
 *
 * Plain registration, read only by the shell; nothing is broadcast.
 *
 * @param listsMayTakeFocus whether a [listKeyboardAnchor] takes focus when its list appears.
 */
@Stable
class KeyboardFocusAnchors(
    internal val listsMayTakeFocus: () -> Boolean = { true },
) {
    private val anchors = mutableListOf<FocusRequesterModifierNode>()
    private val savePoints = mutableListOf<FocusRequesterModifierNode>()
    private var savedIn: FocusRequesterModifierNode? = null

    internal fun add(anchor: FocusRequesterModifierNode) {
        anchors += anchor
    }

    internal fun remove(anchor: FocusRequesterModifierNode) {
        anchors -= anchor
        if (savedIn === anchor) savedIn = null
    }

    internal fun addSavePoint(node: FocusRequesterModifierNode) {
        savePoints += node
    }

    internal fun removeSavePoint(node: FocusRequesterModifierNode) {
        savePoints -= node
        if (savedIn === node) savedIn = null
    }

    /**
     * Remembers which element has focus, for [restoreSaved]. Compose does this one level deep, so
     * the lists are asked first: they remember a post, where the shell would only remember the list.
     */
    internal fun save() {
        savedIn = (savePoints.asReversed() + anchors.asReversed()).firstOrNull { it.saveFocusedChild() }
    }

    /** Focuses the element [save] found, once; false if there was none or it is gone. */
    internal fun restoreSaved(): Boolean = savedIn.also { savedIn = null }?.restoreFocusedChild() ?: false

    /** Focuses the most recently added anchor that can take focus; false if none could. */
    fun restore(): Boolean = anchors.asReversed().any { (it !is PaneKeyboardAnchorNode || it.canTakeFocus()) && it.requestFocus() }
}

/**
 * The shell's [KeyboardFocusAnchors] while a hardware keyboard is attached, else null; also
 * null outside the main shell (previews, the outer login / onboarding shell).
 *
 * Doubles as the "keyboard shortcuts are on" signal for per-item code such as `PostCard`:
 * being static, it only recomposes readers when a keyboard is attached or removed, whereas
 * reading [rememberHasHardwareKeyboard] (a dynamic `LocalConfiguration` read) in every card
 * would recompose them all on every configuration change.
 */
val LocalKeyboardFocusAnchors = staticCompositionLocalOf<KeyboardFocusAnchors?> { null }

/**
 * Makes this element a keyboard focus anchor while [enabled]: focusable, given focus once
 * when it is attached, and registered with [anchors] (the shell's, read from
 * [LocalKeyboardFocusAnchors] in composition) so focus can be handed back to it later.
 * Unchanged when not enabled.
 *
 * Compose dispatches a key event only along the path from the focused node to the root, so
 * with nothing focused (a fresh launch, or right after touch input) no `onKeyEvent` handler
 * in the app sees a key at all. An anchor gives that path a starting point. Pass
 * [rememberHasHardwareKeyboard] as [enabled] so touch-only devices never take the focus.
 *
 * The anchor draws nothing and is skipped by accessibility services, which move their own
 * focus independently of input focus.
 */
fun Modifier.keyboardFocusAnchor(
    enabled: Boolean,
    anchors: KeyboardFocusAnchors?,
): Modifier = if (enabled) this then KeyboardFocusAnchorElement(anchors, listKeys = false) then Modifier.focusable() else this

/**
 * [keyboardFocusAnchor] for a scrolling list of posts: the list itself takes focus when it
 * appears, and while it (not one of its items) holds focus, `j` / `k` move focus into its
 * first visible focusable item. From there the items' own handlers (`PostCard`'s) take over.
 *
 * The anchor only reacts while it is the focused node itself, so a `j` that bubbles up from
 * the last card (no card below) does not bounce focus back to the top.
 */
fun Modifier.listKeyboardAnchor(
    enabled: Boolean,
    anchors: KeyboardFocusAnchors?,
): Modifier = if (enabled) this then KeyboardFocusAnchorElement(anchors, listKeys = true) then Modifier.focusable().savedListFocus(anchors) else this

/**
 * Remembers the focused item of the lazy list it is put on, so that switching between the panels of
 * the Android XR workspace comes back to it. Part of [listKeyboardAnchor]; for other lists. Unchanged
 * when [anchors] is null (no hardware keyboard).
 *
 * It has to follow the list's own focusable, if it has one: the next focus target is then the lazy
 * list's, and its children are the items.
 */
fun Modifier.savedListFocus(anchors: KeyboardFocusAnchors?): Modifier = if (anchors == null) this else this then SavedFocusElement(anchors)

/**
 * Makes this element (a whole pane, typically) a keyboard focus anchor that is not focusable
 * itself: while it is on screen and [canTakeFocus] returns true, [KeyboardFocusAnchors.restore]
 * hands focus to its first focusable descendant instead of an older anchor (such as a list in
 * another pane). Unlike [keyboardFocusAnchor] it takes no focus when attached. Unchanged when
 * [anchors] is null (no hardware keyboard).
 *
 * This keeps focus in a pane whose focused element leaves composition, e.g. a toolbar rebuilt
 * when its content finishes loading.
 */
fun Modifier.paneKeyboardAnchor(
    anchors: KeyboardFocusAnchors?,
    canTakeFocus: () -> Boolean,
): Modifier = if (anchors == null) this else this then PaneKeyboardAnchorElement(anchors, canTakeFocus)

/** See [savedListFocus]. */
private data class SavedFocusElement(
    val anchors: KeyboardFocusAnchors?,
) : ModifierNodeElement<SavedFocusNode>() {
    override fun create() = SavedFocusNode(anchors)

    override fun update(node: SavedFocusNode) {
        if (node.anchors === anchors) return
        if (node.isAttached) {
            node.anchors?.removeSavePoint(node)
            anchors?.addSavePoint(node)
        }
        node.anchors = anchors
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "savedFocus"
    }
}

private class SavedFocusNode(
    var anchors: KeyboardFocusAnchors?,
) : Modifier.Node(),
    FocusRequesterModifierNode {
    override fun onAttach() {
        anchors?.addSavePoint(this)
    }

    override fun onDetach() {
        anchors?.removeSavePoint(this)
    }
}

private data class PaneKeyboardAnchorElement(
    val anchors: KeyboardFocusAnchors,
    val canTakeFocus: () -> Boolean,
) : ModifierNodeElement<PaneKeyboardAnchorNode>() {
    override fun create() = PaneKeyboardAnchorNode(anchors, canTakeFocus)

    override fun update(node: PaneKeyboardAnchorNode) {
        node.canTakeFocus = canTakeFocus
        if (node.anchors === anchors) return
        if (node.isAttached) {
            node.anchors.remove(node)
            anchors.add(node)
        }
        node.anchors = anchors
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "paneKeyboardAnchor"
    }
}

private class PaneKeyboardAnchorNode(
    var anchors: KeyboardFocusAnchors,
    var canTakeFocus: () -> Boolean,
) : Modifier.Node(),
    FocusRequesterModifierNode {
    override fun onAttach() {
        anchors.add(this)
    }

    override fun onDetach() {
        anchors.remove(this)
    }
}

private data class KeyboardFocusAnchorElement(
    val anchors: KeyboardFocusAnchors?,
    val listKeys: Boolean,
) : ModifierNodeElement<KeyboardFocusAnchorNode>() {
    override fun create() = KeyboardFocusAnchorNode(anchors, listKeys)

    override fun update(node: KeyboardFocusAnchorNode) {
        node.update(anchors, listKeys)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keyboardFocusAnchor"
        properties["listKeys"] = listKeys
    }
}

private class KeyboardFocusAnchorNode(
    private var anchors: KeyboardFocusAnchors?,
    private var listKeys: Boolean,
) : Modifier.Node(),
    FocusRequesterModifierNode,
    FocusEventModifierNode,
    KeyInputModifierNode,
    CompositionLocalConsumerModifierNode {
    private var anchorFocused = false

    fun update(
        anchors: KeyboardFocusAnchors?,
        listKeys: Boolean,
    ) {
        this.listKeys = listKeys
        if (anchors === this.anchors) return
        if (isAttached) {
            this.anchors?.remove(this)
            anchors?.add(this)
        }
        this.anchors = anchors
    }

    override fun onAttach() {
        anchors?.add(this)
        // Posted: the focusable that follows this node in the chain attaches after it.
        coroutineScope.launch { if (!listKeys || anchors?.listsMayTakeFocus?.invoke() != false) requestFocus() }
    }

    override fun onDetach() {
        anchors?.remove(this)
        anchorFocused = false
    }

    override fun onFocusEvent(focusState: FocusState) {
        anchorFocused = focusState.isFocused
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!listKeys || !anchorFocused) return false
        if (!event.isPlainPress(Key.J) && !event.isPlainPress(Key.K)) return false
        return currentValueOf(LocalFocusManager).moveFocus(FocusDirection.Enter)
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean = false
}
