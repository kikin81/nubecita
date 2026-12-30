package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Where a part of the cinema layout is, seen from the wearer: [x] to the right, [y] up and [z] towards
 * them, from the middle of the video to the middle of the part.
 *
 * @property turn degrees it is turned towards the wearer: a pane sideways, the controls upwards.
 */
internal data class CinemaPlacement(
    val size: DpSize,
    val x: Dp = 0.dp,
    val y: Dp = 0.dp,
    val z: Dp = 0.dp,
    val turn: Float = 0f,
)

/**
 * The cinema layout for video in Full Space. It is laid out in metres, because it has to fill the same
 * part of the view on every headset: the numbers are YouTube's on the XREAL Aura, tried there with our
 * own content (`docs/epics/android-xr-spatial-epic.md`, 4.2 and 6.1).
 *
 * The panes hold text, so they are drawn at the smallest comfortable dp ([cinemaScale]), and everything
 * here is that many dp.
 */
internal object SpatialCinemaDefaults {
    /** The largest a video gets, 16:9. Also how wide a curved screen's radius is. */
    val ScreenSize: DpSize = DpSize(0.942f.meters, 0.530f.meters)

    /** The right pane. The left one is its mirror image. */
    val Pane = CinemaPlacement(size = DpSize(0.238f.meters, 0.298f.meters), x = 0.45f.meters, z = 0.364f.meters, turn = 45f)

    val Controls = CinemaPlacement(size = DpSize(0.334f.meters, 0.12f.meters), y = (-0.25f).meters, z = 0.269f.meters, turn = 24f)

    /** The only panel while there is no video to show: it is loading, or it failed. */
    val Status = CinemaPlacement(size = DpSize(0.4f.meters, 0.225f.meters))
}

/** What the layout has to be scaled by on a headset that draws [dpPerMeter] dp in a metre. */
internal fun cinemaScale(dpPerMeter: Float): Float = dpPerMeter * SMALLEST_DP_METERS

/** The largest screen of [aspectRatio] (width / height) that fits in [SpatialCinemaDefaults.ScreenSize]. */
internal fun cinemaScreenSize(aspectRatio: Float?): DpSize = fittedSize(aspectRatio, SpatialCinemaDefaults.ScreenSize)

/** The largest size of [aspectRatio] (width / height) inside [limit], and [limit] while it is not known. */
internal fun fittedSize(
    aspectRatio: Float?,
    limit: DpSize,
): DpSize {
    if (aspectRatio == null || !aspectRatio.isFinite() || aspectRatio <= 0f) return limit
    return if (aspectRatio >= limit.width / limit.height) {
        DpSize(limit.width, limit.width / aspectRatio)
    } else {
        DpSize(limit.height * aspectRatio, limit.height)
    }
}

/** Whether a picture made for a screen the size of [picture] is visibly out of shape on one the size of [screen]. */
internal fun isStretched(
    picture: DpSize,
    screen: DpSize,
): Boolean = abs((picture.width / picture.height) / (screen.width / screen.height) - 1f) > VISIBLE_STRETCH

/** What a post gives as its video's shape can differ from the stream's by a rounded pixel. */
private const val VISIBLE_STRETCH = 0.02f

/** A screen's shape as triangles: x, y and z per vertex, u and v per vertex, three vertices per triangle. */
internal class ArcMesh(
    val positions: FloatArray,
    val texCoords: FloatArray,
    val indices: IntArray,
)

/**
 * A screen bent around a point [radius] in front of its middle. [width] is measured along the curve, so
 * the video is not stretched. The size is in any one unit, and the mesh in the same.
 */
internal fun arcMesh(
    width: Float,
    height: Float,
    radius: Float,
    columns: Int = ARC_COLUMNS,
): ArcMesh {
    val edges = columns + 1
    val positions = FloatArray(edges * 2 * 3)
    val texCoords = FloatArray(edges * 2 * 2)
    val indices = IntArray(columns * 6)
    for (edge in 0 until edges) {
        val u = edge.toFloat() / columns
        val angle = (u - 0.5f) * width / radius
        for (top in 0..1) {
            val vertex = edge * 2 + top
            positions[vertex * 3] = radius * sin(angle)
            positions[vertex * 3 + 1] = (top - 0.5f) * height
            positions[vertex * 3 + 2] = radius * (1f - cos(angle))
            texCoords[vertex * 2] = u
            texCoords[vertex * 2 + 1] = top.toFloat()
        }
    }
    for (column in 0 until columns) {
        val first = column * 2
        intArrayOf(first, first + 2, first + 1, first + 1, first + 2, first + 3).copyInto(indices, destinationOffset = column * 6)
    }
    return ArcMesh(positions, texCoords, indices)
}

/**
 * Where a flat screen of [size] would span the opening of the same screen curved: its edges are the
 * curved one's.
 */
internal fun arcOpening(
    size: DpSize,
    radius: Dp,
): CinemaPlacement {
    val angle = size.width / radius / 2
    return CinemaPlacement(size = DpSize(radius * (2 * sin(angle)), size.height), z = radius * (1f - cos(angle)))
}

/** This many metres, as dp that [cinemaScale] draws at their real size. */
private val Float.meters: Dp get() = (this / SMALLEST_DP_METERS).dp

/** Enough that the edges between them can't be seen. */
private const val ARC_COLUMNS = 48
