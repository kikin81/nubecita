package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.OrbiterDefaults
import androidx.xr.compose.unit.DpVolumeOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The signs the XR library expects, read from its `Orbiter` source and measured on the emulator
 * with `dumpsys spf_cpm`: y points up, and x points to the end edge, mirrored by the library.
 */
class NubecitaOrbiterTest {
    @Test
    fun `the start edge pushes away from the panel, before the start`() {
        assertEquals(DpVolumeOffset((-24).dp, 0.dp, OrbiterDefaults.Elevation), orbiterOffset(OrbiterEdge.Start))
    }

    @Test
    fun `the bottom edge pushes below the panel`() {
        assertEquals(DpVolumeOffset(0.dp, (-24).dp, OrbiterDefaults.Elevation), orbiterOffset(OrbiterEdge.Bottom))
    }
}
