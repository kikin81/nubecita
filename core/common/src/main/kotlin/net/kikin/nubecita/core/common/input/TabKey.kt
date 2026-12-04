package net.kikin.nubecita.core.common.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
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
import androidx.compose.ui.platform.LocalFocusManager
import android.view.KeyEvent as AndroidKeyEvent

/**
 * Which way a hardware Tab key event should move focus out of a multi-line
 * text field: Tab forward, Shift+Tab back. Null for anything else, which the
 * field handles as before: key-up, Tab with Ctrl / Alt / Meta held (system and
 * app shortcuts), and every other key.
 *
 * A single-line field already lets Tab move focus; a multi-line one types a
 * tab character instead, which traps keyboard users in the field. A tab
 * character has no use in a post or a message.
 */
fun tabFocusDirection(
    key: Key,
    type: KeyEventType,
    isShiftPressed: Boolean,
    isOtherModifierPressed: Boolean,
): FocusDirection? =
    when {
        key != Key.Tab || type != KeyEventType.KeyDown || isOtherModifierPressed -> null
        isShiftPressed -> FocusDirection.Previous
        else -> FocusDirection.Next
    }

/**
 * [tabFocusDirection] for a Compose [KeyEvent]. Auto-repeat counts, so holding
 * Tab keeps moving. A Tab an input method sent (`FLAG_SOFT_KEYBOARD`) is left
 * alone, so an on-screen keyboard behaves exactly as before.
 */
fun KeyEvent.tabFocusDirection(): FocusDirection? =
    if (nativeKeyEvent.flags and AndroidKeyEvent.FLAG_SOFT_KEYBOARD != 0) {
        null
    } else {
        tabFocusDirection(
            key = key,
            type = type,
            isShiftPressed = isShiftPressed,
            isOtherModifierPressed = isCtrlPressed || isAltPressed || isMetaPressed,
        )
    }

/**
 * Makes Tab and Shift+Tab move focus to the next and previous focusable
 * element instead of typing a tab character. Put it on a multi-line text
 * field. It acts in the preview pass, before the field sees the key, and the
 * key is consumed even when there is nothing to move to, so no tab character
 * is typed. Every other key, and touch input, is left to the field.
 */
fun Modifier.tabMovesFocus(): Modifier = this then TabMovesFocusElement

private data object TabMovesFocusElement : ModifierNodeElement<TabMovesFocusNode>() {
    override fun create() = TabMovesFocusNode()

    override fun update(node: TabMovesFocusNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "tabMovesFocus"
    }
}

private class TabMovesFocusNode :
    Modifier.Node(),
    KeyInputModifierNode,
    CompositionLocalConsumerModifierNode {
    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        val direction = event.tabFocusDirection() ?: return false
        currentValueOf(LocalFocusManager).moveFocus(direction)
        return true
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false
}
