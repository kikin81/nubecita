package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FieldRevealTest {
    @Test
    fun `the reveal area is the field and the toolbar's clearance below it`() {
        assertEquals(Rect(0f, 0f, 300f, 160f), fieldRevealRect(IntSize(300, 56), clearancePx = 104f))
    }

    @Test
    fun `a field not yet measured is waited for, not revealed as an empty area`() =
        runTest {
            var size by mutableStateOf(IntSize.Zero)
            val measured = async { awaitMeasured { size } }
            testScheduler.runCurrent()
            assertFalse(measured.isCompleted)

            size = IntSize(300, 56)
            Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()

            assertTrue(measured.isCompleted)
            assertEquals(IntSize(300, 56), measured.await())
        }

    @Test
    fun `a field already measured is revealed at once`() =
        runTest {
            val size by mutableStateOf(IntSize(300, 56))
            assertEquals(IntSize(300, 56), awaitMeasured { size })
        }

    @Test
    fun `a focused post moved in the thread is revealed once per move`() =
        runTest {
            val positions = MutableSharedFlow<Int>(replay = 1).apply { tryEmit(8) }
            val moves = mutableListOf<Int>()
            backgroundScope.launch { movedWhileFocused(positions) { true }.collect { moves += it } }
            testScheduler.runCurrent()
            // Its first place is not a move.
            assertEquals(emptyList<Int>(), moves)

            positions.emit(9)
            testScheduler.runCurrent()
            // The same place again (a recomposition) is not a move.
            positions.emit(9)
            testScheduler.runCurrent()

            assertEquals(listOf(9), moves)
        }

    @Test
    fun `a post whose place changes while it isn't focused is not revealed`() =
        runTest {
            val positions = MutableSharedFlow<Int>(replay = 1).apply { tryEmit(9) }
            val moves = mutableListOf<Int>()
            backgroundScope.launch { movedWhileFocused(positions) { false }.collect { moves += it } }
            testScheduler.runCurrent()

            // The neighbour of a moved post, or a post shifted by one added above it.
            positions.emit(8)
            testScheduler.runCurrent()

            assertEquals(emptyList<Int>(), moves)
        }

    @Test
    fun `the top edge is a one-pixel strip across the top of the item`() {
        assertEquals(Rect(0f, 0f, 300f, 1f), topEdgeRect(IntSize(300, 560)))
    }

    @Test
    fun `measured sizes skip the unmeasured size and report each change once`() =
        runTest {
            var size by mutableStateOf(IntSize.Zero)
            val sizes = mutableListOf<IntSize>()
            backgroundScope.launch { measuredSizes { size }.collect { sizes += it } }
            testScheduler.runCurrent()
            assertEquals(emptyList<IntSize>(), sizes)

            // The list measured, then the same size written again (a re-layout at
            // the same size), then taller as results arrive.
            for (next in listOf(IntSize(300, 56), IntSize(300, 56), IntSize(300, 280))) {
                size = next
                Snapshot.sendApplyNotifications()
                testScheduler.runCurrent()
            }

            assertEquals(listOf(IntSize(300, 56), IntSize(300, 280)), sizes)
        }

    @Test
    fun `a reveal outlives the focus effect that launched it`() =
        runTest {
            val rowScope = CoroutineScope(coroutineContext + Job())
            val launcher = RevealLauncher(rowScope)
            val measured = CompletableDeferred<Unit>()
            var revealed = false
            // The focus effect launches the reveal, then is restarted (cancelled)
            // when its completed request clears.
            val effect =
                launch {
                    launcher.launch {
                        measured.await()
                        revealed = true
                    }
                }
            testScheduler.runCurrent()
            effect.cancel()

            measured.complete(Unit)
            testScheduler.runCurrent()

            assertTrue(revealed)
            rowScope.cancel()
        }

    @Test
    fun `a reveal ends when the row leaves`() =
        runTest {
            val rowScope = CoroutineScope(coroutineContext + Job())
            val launcher = RevealLauncher(rowScope)
            val measured = CompletableDeferred<Unit>()
            var revealed = false
            launcher.launch {
                measured.await()
                revealed = true
            }
            testScheduler.runCurrent()

            rowScope.cancel()
            measured.complete(Unit)
            testScheduler.runCurrent()

            assertFalse(revealed)
        }

    @Test
    fun `a newer reveal replaces one still in flight`() =
        runTest {
            val rowScope = CoroutineScope(coroutineContext + Job())
            val launcher = RevealLauncher(rowScope)
            val measured = CompletableDeferred<Unit>()
            val revealed = mutableListOf<String>()
            launcher.launch {
                measured.await()
                revealed += "older"
            }
            testScheduler.runCurrent()
            launcher.launch {
                measured.await()
                revealed += "newer"
            }

            measured.complete(Unit)
            testScheduler.runCurrent()

            assertEquals(listOf("newer"), revealed)
            rowScope.cancel()
        }

    @Test
    fun `gaining focus reveals once, after the space has settled`() =
        runTest {
            val h = triggers(focused = false)
            settle()
            assertEquals(emptyList<RevealSpace>(), h.reveals)

            h.focused.value = true
            settle()

            assertEquals(listOf(CLOSED), h.reveals)
        }

    @Test
    fun `a focused field is revealed when the keyboard opens`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            h.space.emit(OPEN)
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `a burst of keyboard frames gives one reveal, on the final value`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            for (frame in 1..20) {
                h.space.emit(CLOSED.copy(imeBottomPx = frame * 45))
                advanceTimeBy(16)
            }
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `an unfocused field is never revealed`() =
        runTest {
            val h = triggers(focused = false)

            h.space.emit(OPEN)
            settle()
            h.space.emit(CLOSED)
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `the same space settling again, as while the user scrolls, reveals nothing more`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            // A source that repeats equal values (MutableSharedFlow doesn't skip them).
            repeat(10) {
                h.space.emit(OPEN)
                advanceTimeBy(SETTLE * 5)
            }
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `space that grows reveals nothing`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            // The keyboard closing, then the window getting bigger.
            h.space.emit(CLOSED)
            settle()
            h.space.emit(CLOSED.copy(windowSize = IntSize(1200, 2400)))
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `a window getting smaller reveals once`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            val shorter = CLOSED.copy(windowSize = IntSize(1080, 1600))
            h.space.emit(shorter)
            settle()

            assertEquals(listOf(shorter), h.reveals)
        }

    @Test
    fun `space that shrinks and grows back within one settle reveals nothing`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            h.space.emit(OPEN)
            advanceTimeBy(SETTLE / 2)
            h.space.emit(CLOSED)
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `losing focus mid-change cancels the pending reveal`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            h.space.emit(OPEN)
            advanceTimeBy(SETTLE / 2)
            h.focused.value = false
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `nothing is revealed while another window has the focus`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            // A dialog takes the window; the keyboard hides behind it and comes back.
            h.windowFocused.value = false
            h.space.emit(CLOSED)
            settle()
            h.space.emit(OPEN)
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `regaining the window with the keyboard back at its old height reveals nothing`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            h.windowFocused.value = false
            h.space.emit(CLOSED)
            settle()
            h.windowFocused.value = true
            h.space.emit(OPEN)
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    @Test
    fun `regaining the window with less space than before reveals once`() =
        runTest {
            val h = triggers()
            settle()
            h.reveals.clear()

            h.windowFocused.value = false
            settle()
            // The keyboard opens as the window comes back (deleting a post).
            h.windowFocused.value = true
            for (frame in 1..20) {
                h.space.emit(CLOSED.copy(imeBottomPx = frame * 45))
                advanceTimeBy(16)
            }
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `a field focused while another window has the focus reveals when the window comes back`() =
        runTest {
            val h = triggers(focused = false, windowFocused = false)
            h.focused.value = true
            settle()
            assertEquals(emptyList<RevealSpace>(), h.reveals)

            h.windowFocused.value = true
            settle()

            assertEquals(listOf(CLOSED), h.reveals)
        }

    @Test
    fun `a move while the popup has the window reveals once, when the window is back and the space settles`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            // The ⋮ popup takes the window and the keyboard hides behind it.
            h.windowFocused.value = false
            h.space.emit(CLOSED)
            settle()
            h.moves.emit(Unit)
            settle()
            assertEquals(emptyList<RevealSpace>(), h.reveals)

            // The popup closes; the keyboard comes back within the settle window.
            h.windowFocused.value = true
            for (frame in 1..5) {
                h.space.emit(CLOSED.copy(imeBottomPx = frame * 180))
                advanceTimeBy(16)
            }
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `a move reveals once even when the space settles where it was`() =
        runTest {
            val h = triggers(space = OPEN)
            settle()
            h.reveals.clear()

            h.moves.emit(Unit)
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `after a move's reveal a later shrink still reveals`() =
        runTest {
            val h = triggers()
            settle()
            h.moves.emit(Unit)
            settle()
            h.reveals.clear()

            h.space.emit(OPEN)
            settle()

            assertEquals(listOf(OPEN), h.reveals)
        }

    @Test
    fun `a move of an unfocused row reveals nothing`() =
        runTest {
            val h = triggers(focused = false)

            h.moves.emit(Unit)
            settle()

            assertEquals(emptyList<RevealSpace>(), h.reveals)
        }

    private class Triggers(
        val focused: MutableStateFlow<Boolean>,
        val windowFocused: MutableStateFlow<Boolean>,
        val space: MutableSharedFlow<RevealSpace>,
        val moves: MutableSharedFlow<Unit>,
        val reveals: MutableList<RevealSpace>,
    )

    private fun TestScope.triggers(
        focused: Boolean = true,
        windowFocused: Boolean = true,
        space: RevealSpace = CLOSED,
    ): Triggers {
        val h =
            Triggers(
                focused = MutableStateFlow(focused),
                windowFocused = MutableStateFlow(windowFocused),
                space = MutableSharedFlow<RevealSpace>(replay = 1).apply { tryEmit(space) },
                moves = MutableSharedFlow(),
                reveals = mutableListOf(),
            )
        backgroundScope.launch {
            revealTriggers(h.focused, h.windowFocused, h.space, h.moves, SETTLE).collect { h.reveals += it }
        }
        return h
    }

    // Collectors run in backgroundScope, which advanceUntilIdle doesn't wait on.
    private fun TestScope.settle() {
        advanceTimeBy(SETTLE * 10)
        testScheduler.runCurrent()
    }

    private companion object {
        const val SETTLE = 100L
        val CLOSED = RevealSpace(imeBottomPx = 0, windowSize = IntSize(1080, 2400))
        val OPEN = CLOSED.copy(imeBottomPx = 900)
    }
}
