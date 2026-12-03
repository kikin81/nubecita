package net.kikin.nubecita.feature.mediaviewer.impl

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
