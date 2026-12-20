package net.kikin.nubecita.designsystem.component

import org.junit.jupiter.api.Assertions.assertEquals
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
}
