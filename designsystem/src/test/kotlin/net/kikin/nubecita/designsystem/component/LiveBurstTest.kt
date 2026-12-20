package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

/**
 * The burst's geometry, in dp at density 1 for a 40dp avatar (radius 20): the
 * numbers the look was chosen with, so a change here is a change of design.
 */
class LiveBurstTest {
    private val avatarRadius = 20f
    private val mean = LiveBurstMeanOutset.value
    private val lobe = LiveBurstLobeDepth.value

    private fun radiusAt(degrees: Double): Float = liveBurstRadius(avatarRadius, mean, lobe, (degrees * PI / 180.0).toFloat())

    @Test
    fun `lobe tips reach 6_7dp past the picture, every 45 degrees`() {
        listOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0).forEach { degrees ->
            assertEquals(26.7f, radiusAt(degrees), 0.001f, "$degrees°")
        }
        assertEquals(6.7f, LiveBurstPeakOutset.value, 0.001f)
    }

    @Test
    fun `valleys sit 2_5dp past the picture, halfway between tips`() {
        listOf(22.5, 67.5, 112.5, 337.5).forEach { degrees ->
            assertEquals(22.5f, radiusAt(degrees), 0.001f, "$degrees°")
        }
    }

    @Test
    fun `there is a tip straight up and straight down, where a thread line would meet it`() {
        assertEquals(radiusAt(0.0), radiusAt(90.0), 0.001f)
        assertEquals(radiusAt(0.0), radiusAt(270.0), 0.001f)
    }

    @Test
    fun `the burst never dips into the gap`() {
        val shallowest = (0 until 360).minOf { radiusAt(it.toDouble()) } - avatarRadius

        assertTrue(shallowest > LiveBurstGap.value) { "valley $shallowest dp vs gap ${LiveBurstGap.value} dp" }
    }

    @Test
    fun `the shape scales with the avatar but its thickness does not`() {
        val big = liveBurstRadius(48f, mean, lobe, 0f)

        assertEquals(48f + 6.7f, big, 0.001f)
    }

    @Test
    fun `eight lobes`() {
        assertEquals(8, LIVE_BURST_LOBES)
    }

    // --- built once, replayed ------------------------------------------------

    private fun outlines() = LiveBurstOutlines { _, avatarRadiusPx, meanOutsetPx, _ -> avatarRadiusPx + meanOutsetPx }

    private fun LiveBurstOutlines<Float>.ensure40dp(
        density: Float = 1f,
        seatOutsetPx: Float? = null,
    ) = ensure(
        size = Size(40f * density, 40f * density),
        meanOutsetPx = mean * density,
        lobeDepthPx = lobe * density,
        seatOutsetPx = seatOutsetPx,
    )

    @Test
    fun `the outline is built once and replayed for every later frame`() {
        val outlines = outlines()
        repeat(120) { outlines.ensure40dp() }
        assertEquals(1, outlines.builds)
        assertEquals(24.6f, outlines.burst)
        assertEquals(null, outlines.seat)
    }

    @Test
    fun `a new size or density rebuilds the outline`() {
        val outlines = outlines()
        outlines.ensure40dp()
        outlines.ensure(Size(96f, 96f), mean, lobe, null)
        assertEquals(2, outlines.builds)
        assertEquals(52.6f, outlines.burst)
        outlines.ensure(Size(96f, 96f), mean * 2f, lobe * 2f, null)
        assertEquals(3, outlines.builds)
    }

    @Test
    fun `the seat is the same outline 3dp larger, built only when asked for`() {
        val outlines = outlines()
        outlines.ensure40dp(seatOutsetPx = LiveBurstSeatOutset.value)
        assertEquals(24.6f, outlines.burst)
        assertEquals(27.6f, outlines.seat)
        outlines.ensure40dp(seatOutsetPx = LiveBurstSeatOutset.value)
        assertEquals(1, outlines.builds)
        outlines.ensure40dp(seatOutsetPx = null)
        assertEquals(2, outlines.builds)
        assertEquals(null, outlines.seat)
    }

    @Test
    fun `the same arguments make an equal modifier, so recomposition leaves the node alone`() {
        val red = Color(0xFFC62828)
        val page = Color(0xFFFDFBFF)
        assertEquals(Modifier.liveBurst(red, page), Modifier.liveBurst(red, page))
        assertEquals(Modifier.liveBurst(red, page, seatColor = page), Modifier.liveBurst(red, page, seatColor = page))
        assertNotEquals(Modifier.liveBurst(red, page), Modifier.liveBurst(red, Color.Black))
        assertNotEquals(Modifier.liveBurst(red, page), Modifier.liveBurst(red, page, seatColor = page))
    }
}
