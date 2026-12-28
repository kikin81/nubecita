package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max

/**
 * How the photo viewer is drawn in Full Space on this headset.
 *
 * @property scale enlarges all of it, text included.
 * @property panelSize the main panel, which holds the largest photo of any shape. Before [scale].
 * @property lift how far the photo is in front of its neighbours, which are where the workspace was.
 * @property peek how much of a neighbour is in view beside the photo.
 */
internal data class SpatialLightboxMetrics(
    val scale: Float,
    val panelSize: DpSize,
    val lift: Dp,
    val peek: Dp,
)

/**
 * The metrics for a headset that draws [dpPerMeter] dp in a metre. A photo gets the space a video gets
 * ([SpatialCinemaDefaults.ScreenSize]), which was tried on the XREAL Aura. On a headset with larger dp
 * that would be less than the workspace had, so there it gets the workspace's.
 */
internal fun spatialLightboxMetrics(dpPerMeter: Float): SpatialLightboxMetrics {
    val scale = spatialWorkspaceMetrics(dpPerMeter).scale
    val dpInAMeter = dpPerMeter / scale
    val screen = SpatialCinemaDefaults.ScreenSize * (SMALLEST_DP_METERS * dpInAMeter)
    val list = SpatialWorkspaceDefaults.ListPanelSize
    val main = SpatialWorkspaceDefaults.MainPanelSize
    return SpatialLightboxMetrics(
        scale = scale,
        panelSize =
            DpSize(
                width = max(screen.width, list.width + SpatialWorkspaceDefaults.PanelGap + main.width),
                height = max(screen.height, main.height),
            ),
        lift = (LIFT_METERS * dpInAMeter).dp,
        peek = (PEEK_METERS * dpInAMeter).dp,
    )
}

/**
 * Where the photo after the one on [panelSize] is: behind it and to the right, with [peek] of it in
 * view. The photo before it is the mirror image.
 */
internal fun lightboxNeighbour(
    panelSize: DpSize,
    photoAspectRatio: Float?,
    neighbourAspectRatio: Float?,
    peek: Dp,
): CinemaPlacement {
    val photo = fittedSize(photoAspectRatio, panelSize)
    // Not wider than this, or it would be seen on the other side of the photo as well.
    val size = fittedSize(neighbourAspectRatio, DpSize(photo.width + peek, photo.height * NEIGHBOUR_HEIGHT))
    return CinemaPlacement(size = size, x = photo.width / 2 + peek - size.width / 2)
}

/** The neighbours' height, of the photo's. */
private const val NEIGHBOUR_HEIGHT = 0.8f

/** Not tried on a headset yet. */
private const val LIFT_METERS = 0.1f

/** Narrow enough that a neighbour is in view on the Aura without turning, for most photos. */
private const val PEEK_METERS = 0.12f
