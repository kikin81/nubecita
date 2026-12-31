package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

internal class SpatialCinemaMetricsTest {
    @Test
    fun `the video is as wide in space on every headset`() {
        listOf(AURA, EMULATOR).forEach { dpPerMeter ->
            assertEquals(0.94f, metersOf(SpatialCinemaDefaults.ScreenSize.width, dpPerMeter), 0.005f)
            assertEquals(0.53f, metersOf(SpatialCinemaDefaults.ScreenSize.height, dpPerMeter), 0.005f)
        }
    }

    @Test
    fun `a wide video fills the width and a portrait one the height`() {
        val wide = cinemaScreenSize(aspectRatio = 2.4f)
        assertEquals(SpatialCinemaDefaults.ScreenSize.width, wide.width)
        assertEquals(2.4f, wide.width / wide.height, 0.01f)

        val portrait = cinemaScreenSize(aspectRatio = 9f / 16f)
        assertEquals(SpatialCinemaDefaults.ScreenSize.height, portrait.height)
        assertEquals(9f / 16f, portrait.width / portrait.height, 0.01f)
    }

    @Test
    fun `an unknown or broken shape gets the whole screen`() {
        listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach {
            assertEquals(SpatialCinemaDefaults.ScreenSize, cinemaScreenSize(it))
        }
    }

    @Test
    fun `the panes are in front of the video and stay inside the view`() {
        val pane = SpatialCinemaDefaults.Pane
        // The far corner, turned towards the wearer.
        val halfWidth = pane.size.width / 2
        val outerX = pane.x + halfWidth * cos(pane.turn * PI.toFloat() / 180f)
        assertTrue(pane.z - halfWidth > 0.dp, "a pane goes through the video")
        assertTrue(outerX > SpatialCinemaDefaults.ScreenSize.width / 2, "the panes cover the middle")
    }

    @Test
    fun `the controls are below the middle of the video and in front of it`() {
        val controls = SpatialCinemaDefaults.Controls
        assertTrue(controls.y < 0.dp)
        assertTrue(controls.z > 0.dp)
        assertTrue(controls.size.width < SpatialCinemaDefaults.ScreenSize.width)
    }

    @Test
    fun `the curved screen lies on a circle around a point in front of it`() {
        val radius = 0.94f
        val mesh = arcMesh(width = 0.94f, height = 0.53f, radius = radius, columns = 8)

        mesh.vertices { x, y, z ->
            assertEquals(radius, hypot(x, radius - z), 1e-4f)
            assertEquals(0.265f, kotlin.math.abs(y), 1e-4f)
        }
    }

    @Test
    fun `the curve does not stretch the video`() {
        val mesh = arcMesh(width = 0.94f, height = 0.53f, radius = 0.94f, columns = 64)

        var length = 0f
        for (column in 1..64) {
            val from = (column - 1) * 6
            val to = column * 6
            length += hypot(mesh.positions[to] - mesh.positions[from], mesh.positions[to + 2] - mesh.positions[from + 2])
        }

        assertEquals(0.94f, length, 1e-3f)
    }

    @Test
    fun `the curved screen shows the whole picture the right way round`() {
        val mesh = arcMesh(width = 1f, height = 1f, radius = 1f, columns = 4)

        assertEquals(mesh.positions.size / 3, mesh.texCoords.size / 2)
        assertEquals(4 * 6, mesh.indices.size)
        assertTrue(mesh.indices.all { it in 0 until mesh.positions.size / 3 })
        for (vertex in 0 until mesh.positions.size / 3) {
            val x = mesh.positions[vertex * 3]
            val y = mesh.positions[vertex * 3 + 1]
            assertEquals(x < -1e-6f, mesh.texCoords[vertex * 2] < 0.5f - 1e-6f)
            assertEquals(if (y > 0) 1f else 0f, mesh.texCoords[vertex * 2 + 1])
        }
    }

    @Test
    fun `a picture is stretched on a screen of another shape`() {
        val wide = cinemaScreenSize(16f / 9f)
        val tall = cinemaScreenSize(9f / 16f)

        assertTrue(isStretched(picture = wide, screen = tall))
        assertTrue(isStretched(picture = tall, screen = wide))
        assertTrue(isStretched(picture = wide, screen = cinemaScreenSize(4f / 3f)))
    }

    @Test
    fun `a picture is not stretched on a screen of its own shape`() {
        assertFalse(isStretched(picture = cinemaScreenSize(9f / 16f), screen = cinemaScreenSize(9f / 16f)))
        // A post gives 1080 x 1920, and the stream turns out to be 360 x 638.
        assertFalse(isStretched(picture = cinemaScreenSize(360f / 638f), screen = cinemaScreenSize(1080f / 1920f)))
    }

    private fun metersOf(
        size: Dp,
        dpPerMeter: Float,
    ) = size.value * cinemaScale(dpPerMeter) / dpPerMeter

    private fun ArcMesh.vertices(check: (Float, Float, Float) -> Unit) {
        for (i in positions.indices step 3) check(positions[i], positions[i + 1], positions[i + 2])
    }

    private companion object {
        const val AURA = 1_915f
        const val EMULATOR = 800f
    }

    @Test
    fun `the opening of a curved screen ends where the screen does`() {
        val opening = arcOpening(DpSize(1000.dp, 500.dp), radius = 1000.dp)
        val mesh = arcMesh(width = 1000f, height = 500f, radius = 1000f, columns = 8)

        val lastVertex = mesh.positions.size - 3
        assertEquals(mesh.positions[lastVertex], opening.size.width.value / 2, 0.5f)
        assertEquals(mesh.positions[lastVertex + 2], opening.z.value, 0.5f)
        assertEquals(500.dp, opening.size.height)
    }
}
