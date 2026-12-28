package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class SpatialLightboxMetricsTest {
    @Test
    fun `on the glasses a photo gets the space a video gets`() {
        val metrics = spatialLightboxMetrics(AURA)
        assertEquals(0.94f, metrics.panelSize.width.value * metrics.scale / AURA, 0.005f)
        assertEquals(0.53f, metrics.panelSize.height.value * metrics.scale / AURA, 0.005f)
    }

    @Test
    fun `the panel is never smaller than the workspace it replaces`() {
        val metrics = spatialLightboxMetrics(EMULATOR)
        assertEquals(1f, metrics.scale)
        assertEquals(DpSize(984.dp, 600.dp), metrics.panelSize)
    }

    @Test
    fun `text is drawn at the workspace's size`() {
        listOf(AURA, EMULATOR).forEach { assertEquals(spatialWorkspaceMetrics(it).scale, spatialLightboxMetrics(it).scale) }
    }

    @Test
    fun `the photo is nearer than its neighbours by the same distance on every headset`() {
        listOf(AURA, EMULATOR).forEach { dpPerMeter ->
            val metrics = spatialLightboxMetrics(dpPerMeter)
            assertEquals(0.1f, metrics.lift.value * metrics.scale / dpPerMeter, 0.001f)
        }
    }

    @Test
    fun `a neighbour looks out from behind the photo by the same amount for any shape`() {
        for (photo in SHAPES) {
            for (neighbour in SHAPES) {
                val placement = lightboxNeighbour(PANEL, photo, neighbour, peek = 100.dp)
                val photoEdge = fittedSize(photo, PANEL).width / 2
                assertEquals(100f, (placement.outerEdge() - photoEdge).value, 0.5f, "photo $photo, neighbour $neighbour")
            }
        }
    }

    @Test
    fun `the rest of a neighbour is hidden behind the photo`() {
        for (photo in SHAPES) {
            for (neighbour in SHAPES) {
                val placement = lightboxNeighbour(PANEL, photo, neighbour, peek = 100.dp)
                val photoSize = fittedSize(photo, PANEL)
                val innerEdge = placement.x - placement.size.width / 2
                assertTrue(innerEdge < photoSize.width / 2, "a gap: photo $photo, neighbour $neighbour")
                assertTrue(innerEdge >= -photoSize.width / 2 - 0.5.dp, "seen on the other side: photo $photo, neighbour $neighbour")
                assertTrue(placement.size.height < photoSize.height, "taller than the photo: photo $photo, neighbour $neighbour")
            }
        }
    }

    @Test
    fun `a neighbour keeps its shape`() {
        for (neighbour in SHAPES) {
            val size = lightboxNeighbour(PANEL, photoAspectRatio = 1.5f, neighbour, peek = 100.dp).size
            assertEquals(neighbour, size.width / size.height, 0.01f)
        }
    }

    private fun CinemaPlacement.outerEdge(): Dp = x + size.width / 2

    private companion object {
        const val AURA = 1_915f
        const val EMULATOR = 800f
        val PANEL = DpSize(1_640.dp, 923.dp)

        /** Panorama, landscape, square, portrait and a phone screenshot. */
        val SHAPES = listOf(3f, 1.5f, 1f, 0.75f, 0.46f)
    }
}
