package net.kikin.nubecita.designsystem.spatial

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterDefaults
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.spatial.OrbiterPosition.EdgeAlignment
import androidx.xr.compose.subspace.layout.SpatialRoundedCornerShape
import androidx.xr.compose.unit.DpVolumeOffset

/** The panel edge a [NubecitaOrbiter] floats off, centred along it. */
enum class OrbiterEdge {
    Start,
    Bottom,
}

/**
 * An [Orbiter] that floats fully outside the panel's [edge], with the app's standard gap, so
 * it never covers the panel's content. Only meaningful in Full Space, where Orbiters exist:
 * call it only when [SpatialSessionEnvironment.isSpatialUiEnabled].
 *
 * It attaches to the nearest enclosing panel. Never call it inside a plain Compose `Dialog`:
 * the XR library crashes there.
 *
 * The content brings its own background; the Orbiter only rounds it to [cornerRadius].
 */
@Composable
fun NubecitaOrbiter(
    edge: OrbiterEdge,
    cornerRadius: Dp,
    content: @Composable () -> Unit,
) {
    val offset = orbiterOffset(edge, LocalLayoutDirection.current)
    Orbiter(
        position =
            when (edge) {
                OrbiterEdge.Start ->
                    OrbiterPosition.CenterStart(horizontalEdgeAlignment = EdgeAlignment.Outside, offset = offset)
                OrbiterEdge.Bottom ->
                    OrbiterPosition.BottomCenter(verticalEdgeAlignment = EdgeAlignment.Outside, offset = offset)
            },
        shape = SpatialRoundedCornerShape(CornerSize(cornerRadius)),
        content = content,
    )
}

/**
 * The offset that leaves the gap between [edge] and an Orbiter aligned outside it. Orbiter
 * offsets are absolute: x is not mirrored for right-to-left, and positive y is down.
 *
 * Keep to the `EdgeAlignment` positions: the deprecated `OrbiterOffsetType` overload measures
 * the offset to the Orbiter's far edge, which pulls it over the panel's content.
 */
internal fun orbiterOffset(
    edge: OrbiterEdge,
    layoutDirection: LayoutDirection,
): DpVolumeOffset =
    when (edge) {
        OrbiterEdge.Start ->
            DpVolumeOffset(
                x = if (layoutDirection == LayoutDirection.Ltr) -ORBITER_GAP else ORBITER_GAP,
                y = 0.dp,
                z = OrbiterDefaults.Elevation,
            )
        OrbiterEdge.Bottom -> DpVolumeOffset(x = 0.dp, y = ORBITER_GAP, z = OrbiterDefaults.Elevation)
    }

private val ORBITER_GAP = 24.dp
