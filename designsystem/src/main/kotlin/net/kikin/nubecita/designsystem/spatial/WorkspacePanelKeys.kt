package net.kikin.nubecita.designsystem.spatial

import android.view.View
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import android.view.KeyEvent as AndroidKeyEvent

/**
 * Makes this element the root of [panel] in the Full Space workspace: hardware keys that belong to
 * another panel are handed to it, and F6 switches panels. When nothing in the panel has focus any
 * more, focus goes back to the newest of its [anchors]. Inert while there is one panel, so the
 * main shell can carry it everywhere.
 *
 * Put it before a `keyboardFocusAnchor`, whose focusable is where focus is parked while another
 * panel has the keys. A key only reaches this element while something in its window has focus.
 *
 * @param anchors the panel's own anchors, for when there is no earlier focus to go back to.
 */
fun Modifier.workspacePanelKeys(
    state: SpatialWorkspaceState,
    panel: WorkspacePanel,
    anchors: KeyboardFocusAnchors,
): Modifier = this then WorkspacePanelKeysElement(state, panel, anchors)

private data class WorkspacePanelKeysElement(
    val state: SpatialWorkspaceState,
    val panel: WorkspacePanel,
    val anchors: KeyboardFocusAnchors,
) : ModifierNodeElement<WorkspacePanelKeysNode>() {
    override fun create() = WorkspacePanelKeysNode(state.keys, panel, anchors)

    override fun update(node: WorkspacePanelKeysNode) = node.update(state.keys, panel, anchors)

    override fun InspectorInfo.inspectableProperties() {
        name = "workspacePanelKeys"
        properties["panel"] = panel
    }
}

private class WorkspacePanelKeysNode(
    private var router: WorkspaceKeyRouter,
    private var panel: WorkspacePanel,
    private var anchors: KeyboardFocusAnchors,
) : Modifier.Node(),
    WorkspacePanelWindow,
    FocusRequesterModifierNode,
    FocusEventModifierNode,
    KeyInputModifierNode,
    PointerInputModifierNode,
    CompositionLocalConsumerModifierNode {
    private var hasFocus = false
    private var contentHadFocus = false

    /** Every such node in this one's window, the newest last. */
    private var rootsInWindow = mutableListOf<WorkspacePanelKeysNode>()

    fun update(
        router: WorkspaceKeyRouter,
        panel: WorkspacePanel,
        anchors: KeyboardFocusAnchors,
    ) {
        this.anchors = anchors
        if (router === this.router && panel == this.panel) return
        if (isAttached) this.router.detach(this.panel, this)
        this.router = router
        this.panel = panel
        if (isAttached) router.attach(panel, this)
    }

    override fun onAttach() {
        rootsInWindow = rootsIn(requireView()).also { it += this }
        router.attach(panel, this)
        // A window that is not laid out yet refuses focus. Ask again once the system sends it keys, or
        // they are lost: Ctrl shortcuts were, until a letter had been typed.
        coroutineScope.launch {
            snapshotFlow { hasSystemFocus }.collect { focused ->
                if (focused && !hasFocus && router.hasSeveralPanels) restoreLostFocus()
            }
        }
    }

    override fun onDetach() {
        rootsInWindow -= this
        rootsInWindow = mutableListOf()
        router.detach(panel, this)
        hasFocus = false
        contentHadFocus = false
    }

    override val hasSystemFocus: Boolean
        get() {
            if (!isAttached) return false
            val info = currentValueOf(LocalWindowInfo)
            return ((info as? WorkspacePanelWindowInfo)?.window ?: info).isWindowFocused
        }

    override fun dispatch(event: AndroidKeyEvent): Boolean {
        if (!isAttached) return false
        // The system leaves touch mode in the window a key arrives in. In touch mode a post can't take
        // focus, so without this the first `j` after a click in another window does nothing.
        if (event.action == AndroidKeyEvent.ACTION_DOWN && event.leavesTouchMode()) {
            currentValueOf(LocalInputModeManager).requestInputMode(InputMode.Keyboard)
        }
        return currentValueOf(LocalView).rootView.dispatchKeyEvent(event)
    }

    // Posted, like every focus request here: the focus targets after this node attach after it.
    override fun takeFocus(byKey: Boolean) {
        coroutineScope.launch {
            if (router.active != panel || contentHadFocus) return@launch
            // The system leaves touch mode only in the window the key arrived in.
            if (byKey) currentValueOf(LocalInputModeManager).requestInputMode(InputMode.Keyboard)
            // Not after a pointer press: what had focus may be a text field, and it would open the keyboard.
            if (!isKeyboardMode() || !anchors.restoreSaved()) anchors.restore()
            // The list panel can start with the search field, which opens when it gets focus.
            if (panel != WorkspacePanel.List && !contentHadFocus && isKeyboardMode()) {
                currentValueOf(LocalFocusManager).moveFocus(FocusDirection.Enter)
            }
        }
    }

    /**
     * Only the panel with the keys gives lost focus to its content. In another one the content would
     * claim the keys back, and parking focus reports it lost for a moment: two panels answering each
     * other like that never stop. The same goes for two roots in one window, each with a workspace of
     * its own: the shell and a full-screen route that is on its way out.
     */
    private fun restoreLostFocus() {
        if (rootsInWindow.lastOrNull() !== this) return
        // Focus moving from the root to an element is reported as lost in between.
        if (contentHadFocus) return
        if (router.mayFocusContent(panel)) {
            anchors.restore()
        } else if (!hasFocus) {
            requestFocus()
        }
    }

    private fun isKeyboardMode() = currentValueOf(LocalInputModeManager).inputMode == InputMode.Keyboard

    override fun parkFocus() {
        if (!isAttached || !contentHadFocus) return
        anchors.save()
        requestFocus()
    }

    override fun onFocusEvent(focusState: FocusState) {
        val contentHasFocus = focusState.hasFocus && !focusState.isFocused
        val entered = contentHasFocus && !contentHadFocus
        contentHadFocus = contentHasFocus
        if (entered) router.onFocusEntered(panel)
        hasFocus = focusState.hasFocus
        if (!hasFocus) coroutineScope.launch { restoreLostFocus() }
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean = router.onKey(panel, event.nativeKeyEvent)

    override fun onKeyEvent(event: KeyEvent): Boolean = false

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass == PointerEventPass.Initial && pointerEvent.type == PointerEventType.Press) router.onPressed(panel)
    }

    override fun onCancelPointerInput() = Unit
}

/** Kept on the window's Compose view, which nodes of separate workspaces have in common. */
@Suppress("UNCHECKED_CAST")
private fun rootsIn(view: View): MutableList<WorkspacePanelKeysNode> =
    view.getTag(R.id.workspace_panel_roots) as MutableList<WorkspacePanelKeysNode>?
        ?: mutableListOf<WorkspacePanelKeysNode>().also { view.setTag(R.id.workspace_panel_roots, it) }
