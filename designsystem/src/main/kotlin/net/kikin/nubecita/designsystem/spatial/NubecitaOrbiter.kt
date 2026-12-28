package net.kikin.nubecita.designsystem.spatial

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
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
    val offset = orbiterOffset(edge)
    // An Orbiter that leaves composes its content once more in a window nobody sees, as a SpatialPanel
    // does (see SidePanel in SpatialWorkspace.kt). A navigation bar left there would still take keys.
    var isShown by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { isShown = false } }
    Orbiter(
        position =
            when (edge) {
                OrbiterEdge.Start ->
                    OrbiterPosition.CenterStart(horizontalEdgeAlignment = EdgeAlignment.Outside, offset = offset)
                OrbiterEdge.Bottom ->
                    OrbiterPosition.BottomCenter(verticalEdgeAlignment = EdgeAlignment.Outside, offset = offset)
            },
        shape = SpatialRoundedCornerShape(CornerSize(cornerRadius)),
        content = { if (isShown) content() },
    )
}

/**
 * The offset that leaves the gap between [edge] and an Orbiter aligned outside it. Positive y is
 * up. x is relative to the layout direction: the library mirrors it for right-to-left.
 *
 * Keep to the `EdgeAlignment` positions: the deprecated `OrbiterOffsetType` overload measures
 * the offset to the Orbiter's far edge, which pulls it over the panel's content.
 */
internal fun orbiterOffset(edge: OrbiterEdge): DpVolumeOffset =
    when (edge) {
        OrbiterEdge.Start -> DpVolumeOffset(x = -ORBITER_GAP, y = 0.dp, z = OrbiterDefaults.Elevation)
        OrbiterEdge.Bottom -> DpVolumeOffset(x = 0.dp, y = -ORBITER_GAP, z = OrbiterDefaults.Elevation)
    }

private val ORBITER_GAP = 24.dp
