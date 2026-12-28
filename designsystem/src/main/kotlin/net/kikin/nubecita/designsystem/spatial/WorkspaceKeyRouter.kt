package net.kikin.nubecita.designsystem.spatial

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The windows of the Full Space workspace, in the order F6 goes through them. */
enum class WorkspacePanel { List, Main, Companion, BottomBar }

/** What [WorkspaceKeyRouter] needs from the window a panel is drawn in. */
internal interface WorkspacePanelWindow {
    /** Whether this is the window the system sends keys to. */
    val hasSystemFocus: Boolean

    /** Hands [event] to this window as if it had arrived here; true when something used it. */
    fun dispatch(event: KeyEvent): Boolean

    /**
     * Puts keyboard focus on this panel's content, on what [parkFocus] left when there is any.
     *
     * @param byKey the user moved here with a key, so this window leaves touch mode as well.
     */
    fun takeFocus(byKey: Boolean = false)

    /** Takes keyboard focus off this panel's content, so only one panel shows a focus ring. */
    fun parkFocus()
}

/**
 * Decides which panel of the workspace a hardware key is for.
 *
 * Each panel is a window. The system sends keys to the one that was selected last by hand, gaze or
 * pointer, and code cannot move that: a focus request reports success and changes nothing. So the
 * router keeps the [active] panel itself, and a key that arrives in the other one is handed over.
 *
 * The navigation bar, or the toolbar in its place, is a window as well, and the system often gives
 * it the keys at launch.
 *
 * F6 goes to the next window and Shift+F6 to the previous one. It is the usual key for moving
 * between panes, and unlike `[` and `]` it is one key press on every keyboard layout.
 */
internal class WorkspaceKeyRouter {
    // Both are snapshot state for [isFocused], which content observes.
    private val windows = mutableStateMapOf<WorkspacePanel, WorkspacePanelWindow>()

    /**
     * Windows that are still there while another one has their place. When one replaces the other, the
     * two overlap for a moment, and either may be the first to go.
     */
    private val covered = mutableListOf<Pair<WorkspacePanel, WorkspacePanelWindow>>()

    /** The panel keys are for. It may not be on screen: then nothing is handed over. */
    var active: WorkspacePanel by mutableStateOf(WorkspacePanel.Main)
        private set

    /** The panel beside the main one that had the keys last. */
    private var lastSidePanel = WorkspacePanel.List

    val hasSeveralPanels: Boolean get() = windows.size > 1

    fun attach(
        panel: WorkspacePanel,
        window: WorkspacePanelWindow,
    ) {
        covered -= panel to window
        windows.put(panel, window)?.let { previous -> if (previous !== window) covered += panel to previous }
        if (panel == active) window.takeFocus()
    }

    fun detach(
        panel: WorkspacePanel,
        window: WorkspacePanelWindow,
    ) {
        covered -= panel to window
        if (windows[panel] !== window) return
        val remaining = covered.lastOrNull { it.first == panel }
        if (remaining == null) {
            windows -= panel
            if (panel == active) active = WorkspacePanel.Main
        } else {
            covered -= remaining
            windows[panel] = remaining.second
            if (panel == active) remaining.second.takeFocus()
        }
    }

    /** Makes [panel] the one keys are for, and moves focus to its content. */
    fun activate(
        panel: WorkspacePanel,
        byKey: Boolean = false,
    ) {
        makeActive(panel)
        windows[panel]?.takeFocus(byKey)
    }

    /** What was open in the main panel has closed: back to the panel it was opened from. */
    fun activateOpener() = activate(if (lastSidePanel in windows) lastSidePanel else WorkspacePanel.List)

    /**
     * The wearer pressed inside [panel], so the keys are for it from now on. Not the bottom bar:
     * whoever picks a tab there with a pointer wants to use that tab next, and after a tool of the
     * composer, the text.
     */
    fun onPressed(panel: WorkspacePanel) {
        if (hasSeveralPanels && panel != active && panel != WorkspacePanel.BottomBar) activate(panel)
    }

    /** Something inside [panel] took focus by itself, such as a text field or a panel just opened. */
    fun onFocusEntered(panel: WorkspacePanel) {
        if (panel != active) makeActive(panel)
    }

    /** Whether [panel] gets the keys the system sends to the workspace. */
    fun isFocused(panel: WorkspacePanel): Boolean = hasSeveralPanels && panel == active && windows.values.any { it.hasSystemFocus }

    /** Whether focus lost in [panel] should go to its content, and not just to its root. */
    fun mayFocusContent(panel: WorkspacePanel): Boolean = !hasSeveralPanels || panel == active

    /** True when [event], which arrived in [panel]'s window, must not be handled there. */
    fun onKey(
        panel: WorkspacePanel,
        event: KeyEvent,
    ): Boolean {
        if (!hasSeveralPanels) return false
        if (event.isPanelSwitch()) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) activate(next(backwards = event.isShiftPressed), byKey = true)
            return true
        }
        // Back is the same for every panel, and each window already handles it.
        if (panel == active || event.keyCode == KeyEvent.KEYCODE_BACK) return false
        val target = windows[active] ?: return false
        return target.dispatch(event) || event.keyCode in FocusMoveKeys
    }

    private fun next(backwards: Boolean): WorkspacePanel {
        val onScreen = WorkspacePanel.entries.filter { it in windows }
        val step = if (backwards) onScreen.size - 1 else 1
        return onScreen[(onScreen.indexOf(active) + step) % onScreen.size]
    }

    private fun makeActive(panel: WorkspacePanel) {
        active = panel
        if (panel == WorkspacePanel.List || panel == WorkspacePanel.Companion) lastSidePanel = panel
        windows.forEach { (other, window) -> if (other != panel) window.parkFocus() }
    }
}

private fun KeyEvent.isPanelSwitch(): Boolean = keyCode == KeyEvent.KEYCODE_F6 && !isCtrlPressed && !isAltPressed && !isMetaPressed

/** The system's own rule: keys that type or navigate do, and Ctrl or a volume key does not. */
internal fun KeyEvent.leavesTouchMode(): Boolean = unicodeChar != 0 || keyCode in FocusMoveKeys

/** Keys that would move focus, or press what has it, in the panel they arrived in. */
private val FocusMoveKeys =
    setOf(
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_SPACE,
    )
