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
 * @property lift how much nearer the photo is than the workspace it was opened from.
 */
internal data class SpatialLightboxMetrics(
    val scale: Float,
    val panelSize: DpSize,
    val lift: Dp,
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
    )
}

/**
 * How large the panel is once the wearer has dragged it to [requestedWidth], as a factor of [panelSize].
 * A factor for both directions, so it keeps its shape.
 */
internal fun resizedLightbox(
    requestedWidth: Dp,
    panelSize: DpSize,
): Float = (requestedWidth / panelSize.width).coerceIn(smallestLightbox(panelSize), LARGEST_LIGHTBOX)

/** Wider than a compact window at any rate: the viewer has another layout there, and would jump. */
internal fun smallestLightbox(panelSize: DpSize): Float = maxOf(SMALLEST_LIGHTBOX, MIN_WIDTH / panelSize.width)

private const val SMALLEST_LIGHTBOX = 0.6f
internal const val LARGEST_LIGHTBOX = 1.5f
private val MIN_WIDTH = 640.dp

/** Tried on the XREAL Aura. */
private const val LIFT_METERS = 0.1f
