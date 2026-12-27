package net.kikin.nubecita.designsystem.spatial

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A dp is a different size on each headset: the XREAL Aura draws 1,915 of them per metre, the
 * XR emulator 800. Text has to stay readable on the first without growing on the second.
 */
class SpatialWorkspaceMetricsTest {
    @Test
    fun `where a dp is small the workspace is enlarged so post text stays readable`() {
        assertEquals(1.1f, spatialWorkspaceMetrics(dpPerMeter = AURA).scale, 0.001f)
    }

    @Test
    fun `where a dp is already large the workspace is not enlarged`() {
        assertEquals(1f, spatialWorkspaceMetrics(dpPerMeter = EMULATOR).scale)
    }

    @Test
    fun `the curve has the same radius in metres on every headset`() {
        listOf(AURA, EMULATOR).forEach { dpPerMeter ->
            val metrics = spatialWorkspaceMetrics(dpPerMeter)

            // The row is scaled as a whole, its radius included.
            assertEquals(1f, metrics.curveRadius.value * metrics.scale / dpPerMeter, 0.001f, "at $dpPerMeter dp/m")
        }
    }

    private companion object {
        const val AURA = 1_915f
        const val EMULATOR = 800f
    }
}
