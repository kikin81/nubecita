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
import kotlinx.coroutines.launch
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
}
