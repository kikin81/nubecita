package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ScrollZoomTest {
    @Test fun `a wheel without ctrl does not zoom`() {
        assertNull(scrollZoomFactor(scrollDeltaY = -1f, isCtrlPressed = false))
        assertNull(scrollZoomFactor(scrollDeltaY = 1f, isCtrlPressed = false))
    }

    @Test fun `ctrl and wheel up zooms in a notch`() = assertEquals(1.1f, checkNotNull(scrollZoomFactor(scrollDeltaY = -1f, isCtrlPressed = true)), 1e-4f)

    @Test fun `ctrl and wheel down zooms out a notch`() = assertEquals(1f / 1.1f, checkNotNull(scrollZoomFactor(scrollDeltaY = 1f, isCtrlPressed = true)), 1e-4f)

    @Test fun `no scroll does not zoom`() = assertNull(scrollZoomFactor(scrollDeltaY = 0f, isCtrlPressed = true))

    @Test fun `zoom steps sent in one burst are all applied in order`() =
        runTest {
            val steps = Channel<ZoomStep>(Channel.UNLIMITED)
            val applied = mutableListOf<Pair<Float, Offset>>()
            val consumer =
                launch {
                    applyZoomSteps(steps) { factor, centroid ->
                        // Suspend mid-step, as a real zoomBy does, so later steps arrive meanwhile.
                        yield()
                        applied += factor to centroid
                    }
                }
            steps.trySend(ZoomStep(1.1f, Offset(1f, 2f)))
            steps.trySend(ZoomStep(1.1f, Offset(3f, 4f)))
            steps.trySend(ZoomStep(1f / 1.1f, Offset(5f, 6f)))
            steps.close()
            consumer.join()

            assertEquals(
                listOf(1.1f to Offset(1f, 2f), 1.1f to Offset(3f, 4f), 1f / 1.1f to Offset(5f, 6f)),
                applied,
            )
        }

    @Test fun `a step cancelled from outside is dropped and later steps are still applied`() =
        runTest {
            val steps = Channel<ZoomStep>(Channel.UNLIMITED)
            val applied = mutableListOf<Float>()
            val consumer =
                launch {
                    applyZoomSteps(steps) { factor, _ ->
                        // As telephoto does when another gesture takes over the mutex.
                        if (factor == 2f) throw CancellationException("preempted by another mutation")
                        applied += factor
                    }
                }
            steps.trySend(ZoomStep(1f, Offset.Zero))
            steps.trySend(ZoomStep(2f, Offset.Zero))
            steps.trySend(ZoomStep(3f, Offset.Zero))
            testScheduler.runCurrent()
            steps.trySend(ZoomStep(4f, Offset.Zero))
            testScheduler.runCurrent()

            assertEquals(listOf(1f, 3f, 4f), applied)
            assertEquals(true, consumer.isActive)
            consumer.cancel()
        }

    @Test fun `cancelling the consumer itself ends it`() =
        runTest {
            val steps = Channel<ZoomStep>(Channel.UNLIMITED)
            val applied = mutableListOf<Float>()
            val consumer = launch { applyZoomSteps(steps) { factor, _ -> applied += factor } }
            testScheduler.runCurrent()

            consumer.cancel()
            steps.trySend(ZoomStep(1f, Offset.Zero))
            testScheduler.runCurrent()

            assertEquals(true, consumer.isCancelled)
            assertEquals(emptyList<Float>(), applied)
        }
}
