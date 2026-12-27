package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.OrbiterDefaults
import androidx.xr.compose.unit.DpVolumeOffset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NubecitaOrbiterTest {
    @Test
    fun startEdge_leftToRight_pushesLeft() {
        assertEquals(
            DpVolumeOffset((-24).dp, 0.dp, OrbiterDefaults.Elevation),
            orbiterOffset(OrbiterEdge.Start, LayoutDirection.Ltr),
        )
    }

    @Test
    fun startEdge_rightToLeft_pushesRight() {
        assertEquals(
            DpVolumeOffset(24.dp, 0.dp, OrbiterDefaults.Elevation),
            orbiterOffset(OrbiterEdge.Start, LayoutDirection.Rtl),
        )
    }

    @Test
    fun bottomEdge_pushesDown_inBothDirections() {
        LayoutDirection.entries.forEach { direction ->
            assertEquals(
                DpVolumeOffset(0.dp, 24.dp, OrbiterDefaults.Elevation),
                orbiterOffset(OrbiterEdge.Bottom, direction),
            )
        }
    }
}
