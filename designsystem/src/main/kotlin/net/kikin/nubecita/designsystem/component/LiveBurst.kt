package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.isSpecified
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
 * It is static on purpose (120hz scrolling comes first): both paths are built
 * once per size inside `drawWithCache`, and a frame only replays them.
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
): Modifier =
    drawWithCache {
        val avatarRadius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val meanOutset = LiveBurstMeanOutset.toPx()
        val lobeDepth = LiveBurstLobeDepth.toPx()
        val burst = liveBurstPath(center, avatarRadius, meanOutset, lobeDepth)
        val seat =
            if (seatColor.isSpecified) {
                liveBurstPath(center, avatarRadius, meanOutset + seatOutset.toPx(), lobeDepth)
            } else {
                null
            }
        val gapRadius = avatarRadius + LiveBurstGap.toPx()
        onDrawBehind {
            if (seat != null) drawPath(seat, seatColor)
            drawPath(burst, color)
            drawCircle(color = gapColor, radius = gapRadius)
        }
    }
