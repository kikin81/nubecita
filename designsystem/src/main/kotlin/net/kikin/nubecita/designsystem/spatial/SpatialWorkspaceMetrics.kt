package net.kikin.nubecita.designsystem.spatial

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.LocalSession
import androidx.xr.runtime.Session
import androidx.xr.scenecore.scene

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

    /** As narrow as was readable: it is for glancing at, and three panels have to fit in view. */
    val CompanionPanelSize: DpSize = DpSize(360.dp, 600.dp)
    val PanelGap: Dp = 24.dp
}

/**
 * How the workspace is drawn on this headset.
 *
 * @property scale enlarges the whole row: panels, gap, curve and text.
 * @property curveRadius the row's radius before [scale] is applied to it.
 * @property companionSetback how far the companion panel sits behind the others, before [scale].
 */
internal data class SpatialWorkspaceMetrics(
    val scale: Float,
    val curveRadius: Dp,
    val companionSetback: Dp,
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
        companionSetback = (COMPANION_SETBACK_METERS * dpPerMeter / scale).dp,
    )
}

/**
 * Whether this headset can show a third panel beside the list and the main one without the wearer
 * having to turn their head. False without an XR session.
 */
@Composable
fun canShowCompanionPanel(): Boolean {
    val session = LocalSession.current ?: return false
    return companionPanelFits(session.dpPerMeter())
}

/** How many dp this headset draws in a metre. */
@Composable
internal fun Session.dpPerMeter(): Float = scene.virtualPixelDensity.pixelsPerMeter / LocalDensity.current.density

/** Whether a row with the narrowest list panel leaves room for the companion. */
internal fun companionPanelFits(dpPerMeter: Float): Boolean = maxListPanelWidth(dpPerMeter, hasCompanion = true) >= SpatialWorkspaceDefaults.ListPanelMinSize.width

/** How wide the list panel may get. Beside a companion, only until the row is [MAX_ROW_METERS] wide. */
internal fun maxListPanelWidth(
    dpPerMeter: Float,
    hasCompanion: Boolean,
): Dp {
    val limit = SpatialWorkspaceDefaults.ListPanelMaxSize.width
    if (!hasCompanion) return limit
    val rest = SpatialWorkspaceDefaults.MainPanelSize.width + SpatialWorkspaceDefaults.CompanionPanelSize.width + SpatialWorkspaceDefaults.PanelGap * 2
    return minOf(limit, (MAX_ROW_METERS * dpPerMeter).dp - rest)
}

/** 1.1 times the size of a dp on the Aura. */
internal const val SMALLEST_DP_METERS = 1.1f / 1_915f

private const val CURVE_RADIUS_METERS = 1f

/** The widest row that was tried on the Aura, and it fitted. Before the text scale, as measured. */
private const val MAX_ROW_METERS = 0.76f

/** Enough to read as further away than the panel being read. Not measured on a headset yet. */
private const val COMPANION_SETBACK_METERS = 0.03f
