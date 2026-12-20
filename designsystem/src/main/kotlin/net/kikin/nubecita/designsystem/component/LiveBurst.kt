package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The ring of surface colour between a live avatar's picture and its burst. */
val LiveBurstGap: Dp = 1.5.dp

/** How far past the picture's edge the burst's mean radius sits. */
val LiveBurstMeanOutset: Dp = 4.6.dp

/** How far each lobe rises above, and each valley dips below, the mean radius. */
val LiveBurstLobeDepth: Dp = 2.1.dp

/**
 * How far past the picture's edge the tips of the lobes reach: the room a live
 * avatar needs around it. Nothing is reserved for it in layout.
 */
val LiveBurstPeakOutset: Dp = LiveBurstMeanOutset + LiveBurstLobeDepth

/** How much larger than the burst the profile's seat is drawn, all round. */
val LiveBurstSeatOutset: Dp = 3.dp

/** Lobes on the burst. One points straight up, one straight down. */
const val LIVE_BURST_LOBES: Int = 8

private const val BURST_SAMPLES = 256

/**
 * Distance from the centre to the burst's edge at [theta] radians, where 0 is
 * 3 o'clock: a circle of radius `avatarRadiusPx + meanOutsetPx` with
 * [LIVE_BURST_LOBES] soft lobes of ±[lobeDepthPx]. A lobe tip sits at 0, so
 * with eight lobes there is also one at 12 and one at 6 o'clock.
 */
internal fun liveBurstRadius(
    avatarRadiusPx: Float,
    meanOutsetPx: Float,
    lobeDepthPx: Float,
    theta: Float,
): Float = avatarRadiusPx + meanOutsetPx + lobeDepthPx * cos(LIVE_BURST_LOBES * theta)

private fun liveBurstPath(
    center: Offset,
    avatarRadiusPx: Float,
    meanOutsetPx: Float,
    lobeDepthPx: Float,
): Path =
    Path().apply {
        for (i in 0 until BURST_SAMPLES) {
            val theta = (2.0 * PI * i / BURST_SAMPLES).toFloat()
            val r = liveBurstRadius(avatarRadiusPx, meanOutsetPx, lobeDepthPx, theta)
            val x = center.x + r * cos(theta)
            val y = center.y + r * sin(theta)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

/**
 * Draws the live mark behind a circular avatar: a filled eight-lobe burst in
 * [color], then a disc of [gapColor] that leaves a [LiveBurstGap] ring between
 * the burst and the picture.
 *
 * Apply it to the node that has the avatar's size, **before** the circle clip.
 * The burst is drawn outside that node's bounds and takes no part in layout,
 * so a live avatar measures and sits exactly where any other does; the caller
 * owns the [LiveBurstPeakOutset] of room around it, and must not clip it.
 *
 * It is static on purpose (120hz scrolling comes first). The outline is built
 * once per size and a frame only replays it: the element compares by value, so
 * recomposing the avatar with the same arguments does not touch the node, and a
 * colour change redraws without rebuilding the outline.
 *
 * @param gapColor the colour of the surface the avatar sits on. A mismatch
 *   shows as a ring, so pass the actual container colour.
 * @param seatColor when specified, the same outline is first drawn
 *   [seatOutset] larger in this colour. The profile uses it so the burst sits
 *   on the page colour where the avatar overlaps the banner.
 */
fun Modifier.liveBurst(
    color: Color,
    gapColor: Color,
    seatColor: Color = Color.Unspecified,
    seatOutset: Dp = LiveBurstSeatOutset,
): Modifier = this then LiveBurstElement(color, gapColor, seatColor, seatOutset)

/** A data class, so an unchanged burst compares equal and recomposition never updates the node. */
private data class LiveBurstElement(
    val color: Color,
    val gapColor: Color,
    val seatColor: Color,
    val seatOutset: Dp,
) : ModifierNodeElement<LiveBurstNode>() {
    override fun create() = LiveBurstNode(color, gapColor, seatColor, seatOutset)

    override fun update(node: LiveBurstNode) {
        node.color = color
        node.gapColor = gapColor
        node.seatColor = seatColor
        node.seatOutset = seatOutset
        // No invalidateDraw() here: the node auto-invalidates (draw included) after update.
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liveBurst"
        properties["color"] = color
        properties["gapColor"] = gapColor
        properties["seatColor"] = seatColor
        properties["seatOutset"] = seatOutset
    }
}

private class LiveBurstNode(
    var color: Color,
    var gapColor: Color,
    var seatColor: Color,
    var seatOutset: Dp,
) : Modifier.Node(),
    DrawModifierNode {
    private val outlines = LiveBurstOutlines(::liveBurstPath)

    override fun ContentDrawScope.draw() {
        val seatOutsetPx = if (seatColor.isSpecified) seatOutset.toPx() else null
        outlines.ensure(
            size = size,
            meanOutsetPx = LiveBurstMeanOutset.toPx(),
            lobeDepthPx = LiveBurstLobeDepth.toPx(),
            seatOutsetPx = seatOutsetPx,
        )
        outlines.seat?.let { drawPath(it, seatColor) }
        outlines.burst?.let { drawPath(it, color) }
        drawCircle(color = gapColor, radius = size.minDimension / 2f + LiveBurstGap.toPx())
        drawContent()
    }
}

/**
 * The burst's outline, and the seat's when there is one, for one avatar size:
 * rebuilt only when the size, the density (which the pixel outsets carry) or the
 * seat changes. Generic over the outline type so a JVM test can count rebuilds
 * ([builds]) without a platform `Path`.
 */
internal class LiveBurstOutlines<T : Any>(
    private val outline: (center: Offset, avatarRadiusPx: Float, meanOutsetPx: Float, lobeDepthPx: Float) -> T,
) {
    var burst: T? = null
        private set
    var seat: T? = null
        private set
    var builds: Int = 0
        private set

    private var builtSize = Size.Unspecified
    private var builtMeanOutsetPx = Float.NaN
    private var builtLobeDepthPx = Float.NaN
    private var builtSeatOutsetPx: Float? = null

    fun ensure(
        size: Size,
        meanOutsetPx: Float,
        lobeDepthPx: Float,
        seatOutsetPx: Float?,
    ) {
        if (
            burst != null &&
            size == builtSize &&
            meanOutsetPx == builtMeanOutsetPx &&
            lobeDepthPx == builtLobeDepthPx &&
            seatOutsetPx == builtSeatOutsetPx
        ) {
            return
        }
        val avatarRadius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        burst = outline(center, avatarRadius, meanOutsetPx, lobeDepthPx)
        seat = seatOutsetPx?.let { outline(center, avatarRadius, meanOutsetPx + it, lobeDepthPx) }
        builtSize = size
        builtMeanOutsetPx = meanOutsetPx
        builtLobeDepthPx = lobeDepthPx
        builtSeatOutsetPx = seatOutsetPx
        builds++
    }
}
