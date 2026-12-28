package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * The panels of the Full Space workspace. Their layouts need these widths, so they are in dp;
 * [spatialWorkspaceMetrics] holds what has to be the same size in space on every headset.
 *
 * Two panels this wide take 30 degrees on the XREAL Aura and were preferred over wider ones for
 * long browsing (`docs/epics/android-xr-spatial-epic.md`, S6).
 */
internal object SpatialWorkspaceDefaults {
    val ListPanelSize: DpSize = DpSize(400.dp, 600.dp)
    val MainPanelSize: DpSize = DpSize(560.dp, 600.dp)

    /** The narrowest panel that was tried, at a height that still shows a whole post. */
    val ListPanelMinSize: DpSize = DpSize(360.dp, 480.dp)

    /** The widest panel that was tried, and the Aura's recommended height after its text scale. */
    val ListPanelMaxSize: DpSize = DpSize(840.dp, 880.dp)
    val PanelGap: Dp = 24.dp
}

/**
 * How the workspace is drawn on this headset.
 *
 * @property scale enlarges the whole row: panels, gap, curve and text.
 * @property curveRadius the row's radius before [scale] is applied to it.
 */
internal data class SpatialWorkspaceMetrics(
    val scale: Float,
    val curveRadius: Dp,
)

/**
 * The metrics for a headset that draws [dpPerMeter] dp in a metre. That number differs a lot
 * between headsets (1,915 on the XREAL Aura, 800 on the XR emulator), so a dp says nothing about
 * how large something looks.
 *
 * - Text: 18sp was the smallest comfortable text on the Aura and post text is 17sp, so a dp is
 *   never drawn smaller than [SMALLEST_DP_METERS]. A headset with larger dp is left alone.
 * - Curve: a radius of [CURVE_RADIUS_METERS], which the system's own scaling turns into about the
 *   distance to the wearer, so both panels face them.
 */
internal fun spatialWorkspaceMetrics(dpPerMeter: Float): SpatialWorkspaceMetrics {
    val scale = (dpPerMeter * SMALLEST_DP_METERS).coerceAtLeast(1f)
    return SpatialWorkspaceMetrics(
        scale = scale,
        curveRadius = (CURVE_RADIUS_METERS * dpPerMeter / scale).dp,
    )
}

/** 1.1 times the size of a dp on the Aura. */
private const val SMALLEST_DP_METERS = 1.1f / 1_915f

private const val CURVE_RADIUS_METERS = 1f
