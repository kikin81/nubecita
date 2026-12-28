package net.kikin.nubecita.designsystem.spatial

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The bounds measured on the XREAL Aura (`docs/epics/android-xr-spatial-epic.md`, S6). */
class SpatialWorkspaceStateTest {
    @Test
    fun `a size within the bounds is kept`() {
        assertEquals(DpSize(500.dp, 700.dp), resizedListPanel(DpSize(500.dp, 700.dp)))
    }

    @Test
    fun `the list panel stops at its smallest and largest size`() {
        assertEquals(DpSize(360.dp, 480.dp), resizedListPanel(DpSize(100.dp, 100.dp)))
        assertEquals(DpSize(840.dp, 880.dp), resizedListPanel(DpSize(2000.dp, 2000.dp)))
    }

    @Test
    fun `each side is bounded on its own`() {
        assertEquals(DpSize(360.dp, 800.dp), resizedListPanel(DpSize(200.dp, 800.dp)))
    }
}
