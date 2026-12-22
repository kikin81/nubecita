package net.kikin.nubecita.designsystem.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * Runs [onSecondaryClick] when a mouse's secondary (right) button is pressed on this element,
 * and stops that press from reaching anything inside it.
 *
 * On Android, `clickable` and the tap detectors answer any mouse button, so without this a
 * right-click on a card runs the card's primary action (open the thread), or the action of
 * whatever child it lands on (avatar, image, hashtag). The press is consumed in the
 * [PointerEventPass.Initial] pass, which reaches this element before its children, so none
 * of them sees an unconsumed down and none starts a click. Fires on press, like the system's
 * own text context menu. A press that is already consumed is ignored, so with nested handlers
 * only the outermost one acts.
 *
 * Cheap enough for a list item: a plain pointer-input node with no coroutine and no state. On
 * every other event (touch, stylus, hover, a primary click, the Main and Final passes) it
 * returns after a field comparison or two, and it never recomposes or invalidates anything.
 */
fun Modifier.onSecondaryClick(onSecondaryClick: () -> Unit): Modifier = this then SecondaryClickElement(IgnorePosition(onSecondaryClick))

/**
 * [onSecondaryClick], also told where the press landed, in window coordinates: for a context
 * menu that opens at the pointer.
 */
fun Modifier.onSecondaryClickAt(onSecondaryClick: (positionInWindow: Offset) -> Unit): Modifier = this then SecondaryClickElement(onSecondaryClick)

/** Drops the position; equal when the wrapped lambda is the same instance, like a lambda itself. */
private class IgnorePosition(
    private val block: () -> Unit,
) : (Offset) -> Unit {
    override fun invoke(positionInWindow: Offset) = block()

    override fun equals(other: Any?): Boolean = other is IgnorePosition && other.block === block

    override fun hashCode(): Int = block.hashCode()
}

private class SecondaryClickElement(
    private val onSecondaryClick: (Offset) -> Unit,
) : ModifierNodeElement<SecondaryClickNode>() {
    override fun create() = SecondaryClickNode(onSecondaryClick)

    override fun update(node: SecondaryClickNode) {
        node.onSecondaryClick = onSecondaryClick
    }

    override fun equals(other: Any?): Boolean = other is SecondaryClickElement && other.onSecondaryClick == onSecondaryClick

    override fun hashCode(): Int = onSecondaryClick.hashCode()

    override fun InspectorInfo.inspectableProperties() {
        name = "onSecondaryClick"
    }
}

private class SecondaryClickNode(
    var onSecondaryClick: (Offset) -> Unit,
) : Modifier.Node(),
    PointerInputModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Initial || pointerEvent.type != PointerEventType.Press) return
        if (!pointerEvent.buttons.isSecondaryPressed) return
        val changes = pointerEvent.changes
        // Indexed loops: no iterator allocation on the pointer path.
        for (i in changes.indices) {
            val change = changes[i]
            if (change.type != PointerType.Mouse || !change.changedToDownIgnoreConsumed() || change.isConsumed) return
        }
        for (i in changes.indices) changes[i].consume()
        onSecondaryClick(requireLayoutCoordinates().localToWindow(changes[0].position))
    }

    override fun onCancelPointerInput() = Unit
}
