package net.kikin.nubecita.designsystem.spatial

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
    fun `the photo is nearer than the workspace by the same distance on every headset`() {
        listOf(AURA, EMULATOR).forEach { dpPerMeter ->
            val metrics = spatialLightboxMetrics(dpPerMeter)
            assertEquals(0.1f, metrics.lift.value * metrics.scale / dpPerMeter, 0.001f)
        }
    }

    @Test
    fun `dragging the handle makes the panel as wide as asked for and keeps its shape`() {
        val panel = spatialLightboxMetrics(AURA).panelSize
        val resized = panel * resizedLightbox(panel.width * 1.2f, panel)
        assertEquals(panel.width.value * 1.2f, resized.width.value, 0.5f)
        assertEquals(panel.width / panel.height, resized.width / resized.height, 0.001f)
    }

    @Test
    fun `the panel stops at the smallest and the largest size`() {
        val panel = spatialLightboxMetrics(AURA).panelSize
        assertEquals(0.6f, resizedLightbox(10.dp, panel))
        assertEquals(1.5f, resizedLightbox(panel.width * 9, panel))
    }

    @Test
    fun `the smallest panel is never a compact window, where the viewer has another layout`() {
        listOf(AURA, EMULATOR).forEach {
            val panel = spatialLightboxMetrics(it).panelSize
            assertTrue((panel * resizedLightbox(1.dp, panel)).width >= 600.dp)
        }
    }

    private companion object {
        const val AURA = 1_915f
        const val EMULATOR = 800f
    }
}
