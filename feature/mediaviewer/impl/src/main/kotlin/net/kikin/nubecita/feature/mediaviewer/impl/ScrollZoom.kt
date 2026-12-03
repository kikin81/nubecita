package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.pow

/** How much one wheel notch zooms: 10% of the current size. */
private const val ZOOM_PER_NOTCH: Float = 1.1f

/**
 * The factor a mouse wheel turn zooms the image by, relative to its current
 * size, or null to leave the event alone. Only with Ctrl held: a plain wheel
 * keeps its default behaviour. Turning the wheel away from the user (a
 * negative delta) zooms in by [ZOOM_PER_NOTCH] a notch, towards the user
 * zooms out by its inverse, so a notch out undoes a notch in. Fractional
 * deltas (high-resolution wheels, trackpads) zoom by the matching fraction.
 */
internal fun scrollZoomFactor(
    scrollDeltaY: Float,
    isCtrlPressed: Boolean,
): Float? {
    if (!isCtrlPressed || scrollDeltaY == 0f || !scrollDeltaY.isFinite()) return null
    return ZOOM_PER_NOTCH.pow(-scrollDeltaY)
}

/** One wheel zoom: scale by [factor] around [centroid]. */
internal class ZoomStep(
    val factor: Float,
    val centroid: Offset,
)

/**
 * Applies every [ZoomStep] sent to [steps], one after another and in order, until the
 * channel is closed or the caller is cancelled. Telephoto's `zoomBy` is a cancellable
 * mutation, so launching one per wheel event lets a second event cancel the first and
 * drops a notch; a single consumer runs them back to back instead. A step whose [zoom] is
 * cancelled from outside (another gesture took over) is dropped and the next one still runs;
 * cancelling the caller itself stops the loop.
 */
internal suspend fun applyZoomSteps(
    steps: ReceiveChannel<ZoomStep>,
    zoom: suspend (factor: Float, centroid: Offset) -> Unit,
) {
    for (step in steps) {
        try {
            zoom(step.factor, step.centroid)
        } catch (_: CancellationException) {
            // Rethrows when it is this coroutine that was cancelled; swallows a foreign one.
            currentCoroutineContext().ensureActive()
        }
    }
}
