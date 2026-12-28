package net.kikin.nubecita.designsystem.spatial

import android.view.KeyEvent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The system sends every key to the panel that was selected last, and code can't change that, so
 * the router decides which panel a key is for.
 */
class WorkspaceKeyRouterTest {
    private class FakeWindow(
        var handles: Boolean = true,
    ) : WorkspacePanelWindow {
        val received = mutableListOf<Int>()
        val focus = mutableListOf<String>()
        override var hasSystemFocus = false

        override fun dispatch(event: KeyEvent): Boolean {
            received += event.keyCode
            return handles
        }

        override fun takeFocus(byKey: Boolean) {
            focus += "take"
        }

        override fun parkFocus() {
            focus += "park"
        }
    }

    private val list = FakeWindow()
    private val main = FakeWindow()
    private val companion = FakeWindow()
    private val bar = FakeWindow()
    private val router = WorkspaceKeyRouter()

    private fun key(
        code: Int,
        action: Int = KeyEvent.ACTION_DOWN,
        repeat: Int = 0,
        shift: Boolean = false,
        ctrl: Boolean = false,
    ): KeyEvent =
        mockk {
            every { keyCode } returns code
            every { this@mockk.action } returns action
            every { repeatCount } returns repeat
            every { isShiftPressed } returns shift
            every { isCtrlPressed } returns ctrl
            every { isAltPressed } returns false
            every { isMetaPressed } returns false
        }

    private fun openWorkspace() {
        router.attach(WorkspacePanel.Main, main)
        router.attach(WorkspacePanel.List, list)
        list.focus.clear()
        main.focus.clear()
    }

    @Test
    fun `F6 moves keys and focus to the other panel and back`() {
        openWorkspace()

        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6)))
        assertEquals(WorkspacePanel.List, router.active)
        assertEquals(listOf("take"), list.focus)
        assertEquals(listOf("park"), main.focus)

        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6, shift = true)))
        assertEquals(WorkspacePanel.Main, router.active)
    }

    @Test
    fun `F6 goes through the navigation bar, and Shift+F6 goes the other way`() {
        openWorkspace()
        router.attach(WorkspacePanel.BottomBar, bar)
        router.activate(WorkspacePanel.List)
        val visited = mutableListOf<WorkspacePanel>()

        repeat(3) {
            router.onKey(router.active, key(KeyEvent.KEYCODE_F6))
            visited += router.active
        }
        router.onKey(router.active, key(KeyEvent.KEYCODE_F6, shift = true))
        visited += router.active

        assertEquals(
            listOf(WorkspacePanel.Main, WorkspacePanel.BottomBar, WorkspacePanel.List, WorkspacePanel.BottomBar),
            visited,
        )
    }

    @Test
    fun `pressing a panel gives it the keys, pressing the navigation bar does not`() {
        openWorkspace()
        router.attach(WorkspacePanel.BottomBar, bar)

        router.onPressed(WorkspacePanel.List)
        router.onPressed(WorkspacePanel.BottomBar)

        assertEquals(WorkspacePanel.List, router.active)
        assertTrue(router.onKey(WorkspacePanel.BottomBar, key(KeyEvent.KEYCODE_J)))
        assertEquals(listOf(KeyEvent.KEYCODE_J), list.received)
    }

    @Test
    fun `F6 goes through the companion panel after the main one`() {
        openWorkspace()
        router.attach(WorkspacePanel.Companion, companion)
        router.attach(WorkspacePanel.BottomBar, bar)
        router.activate(WorkspacePanel.List)

        val visited = List(3) { router.onKey(router.active, key(KeyEvent.KEYCODE_F6)).let { router.active } }

        assertEquals(listOf(WorkspacePanel.Main, WorkspacePanel.Companion, WorkspacePanel.BottomBar), visited)
    }

    @Test
    fun `closing what a panel opened gives the keys back to that panel`() {
        openWorkspace()
        router.attach(WorkspacePanel.Companion, companion)

        router.activate(WorkspacePanel.List)
        router.activate(WorkspacePanel.Main)
        router.activateOpener()
        assertEquals(WorkspacePanel.List, router.active)

        router.onPressed(WorkspacePanel.Companion)
        router.activate(WorkspacePanel.Main)
        router.activateOpener()
        assertEquals(WorkspacePanel.Companion, router.active)
    }

    @Test
    fun `when the companion is gone the list gets the keys back`() {
        openWorkspace()
        router.attach(WorkspacePanel.Companion, companion)
        router.activate(WorkspacePanel.Companion)
        router.activate(WorkspacePanel.Main)
        router.detach(WorkspacePanel.Companion, companion)

        router.activateOpener()

        assertEquals(WorkspacePanel.List, router.active)
    }

    @Test
    fun `releasing or holding F6 does not switch again`() {
        openWorkspace()
        router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6))

        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6, repeat = 1)))
        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6, action = KeyEvent.ACTION_UP)))

        assertEquals(WorkspacePanel.List, router.active)
    }

    @Test
    fun `without a second panel F6 and other keys are left alone`() {
        router.attach(WorkspacePanel.Main, main)
        router.activate(WorkspacePanel.List)

        assertFalse(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_F6)))
        assertFalse(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_J)))
    }

    @Test
    fun `a key for the panel it arrived in is handled there`() {
        openWorkspace()

        assertFalse(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_L)))
        assertTrue(list.received.isEmpty() && main.received.isEmpty())
    }

    @Test
    fun `a key that arrives in the other panel is forwarded once`() {
        openWorkspace()
        router.activate(WorkspacePanel.List)

        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_J)))

        assertEquals(listOf(KeyEvent.KEYCODE_J), list.received)
        assertTrue(main.received.isEmpty())
    }

    @Test
    fun `an unused key does not move focus in the panel it arrived in`() {
        openWorkspace()
        router.activate(WorkspacePanel.List)
        list.handles = false

        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_TAB)))
        assertTrue(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_DPAD_DOWN)))
        // Anything else, such as Esc, still gets its window's own handling.
        assertFalse(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_ESCAPE)))
    }

    @Test
    fun `Back is never forwarded`() {
        openWorkspace()
        router.activate(WorkspacePanel.List)

        assertFalse(router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_BACK)))
        assertTrue(list.received.isEmpty())
    }

    @Test
    fun `content that takes focus on its own takes the keys too`() {
        openWorkspace()
        router.activate(WorkspacePanel.List)
        list.focus.clear()
        main.focus.clear()

        router.onFocusEntered(WorkspacePanel.Main)

        assertEquals(WorkspacePanel.Main, router.active)
        assertEquals(listOf("park"), list.focus)
        // It has the focus already: moving it could land somewhere else.
        assertTrue(main.focus.isEmpty())
    }

    @Test
    fun `a panel chosen before it is on screen gets focus when it appears`() {
        router.attach(WorkspacePanel.Main, main)
        router.activate(WorkspacePanel.List)

        router.attach(WorkspacePanel.List, list)

        assertEquals(listOf("take"), list.focus)
        assertTrue("park" in main.focus)
    }

    @Test
    fun `lost focus goes to the content only in the panel with the keys`() {
        router.attach(WorkspacePanel.Main, main)
        router.activate(WorkspacePanel.List)
        assertTrue(router.mayFocusContent(WorkspacePanel.Main), "there is no other panel")

        router.attach(WorkspacePanel.List, list)

        assertTrue(router.mayFocusContent(WorkspacePanel.List))
        assertFalse(router.mayFocusContent(WorkspacePanel.Main))
    }

    @Test
    fun `the panel with the keys counts as focused, whichever window the system focused`() {
        openWorkspace()
        assertFalse(router.isFocused(WorkspacePanel.Main), "the app is in the background")

        list.hasSystemFocus = true

        assertTrue(router.isFocused(WorkspacePanel.Main))
        assertFalse(router.isFocused(WorkspacePanel.List))
    }

    @Test
    fun `an old window leaving does not remove its replacement`() {
        openWorkspace()
        val replacement = FakeWindow()
        router.attach(WorkspacePanel.List, replacement)
        router.detach(WorkspacePanel.List, list)
        router.activate(WorkspacePanel.List)

        router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_J))

        assertEquals(listOf(KeyEvent.KEYCODE_J), replacement.received)
    }

    // What a leaving Orbiter does: the navigation bar comes back for a moment, after the toolbar took its place.
    @Test
    fun `an old window that comes back and leaves again does not remove its replacement`() {
        openWorkspace()
        router.attach(WorkspacePanel.BottomBar, bar)
        val toolbar = FakeWindow()
        router.detach(WorkspacePanel.BottomBar, bar)
        router.attach(WorkspacePanel.BottomBar, toolbar)
        router.attach(WorkspacePanel.BottomBar, bar)
        router.detach(WorkspacePanel.BottomBar, bar)
        router.activate(WorkspacePanel.BottomBar)

        router.onKey(WorkspacePanel.Main, key(KeyEvent.KEYCODE_J))

        assertEquals(listOf(KeyEvent.KEYCODE_J), toolbar.received)
        assertTrue(bar.received.isEmpty())
    }

    @Test
    fun `a window that was replaced and then left is not brought back`() {
        openWorkspace()
        val replacement = FakeWindow()
        router.attach(WorkspacePanel.List, replacement)
        router.detach(WorkspacePanel.List, list)
        router.activate(WorkspacePanel.List)

        router.detach(WorkspacePanel.List, replacement)

        assertEquals(WorkspacePanel.Main, router.active)
        assertFalse(router.hasSeveralPanels)
    }
}
