package net.kikin.nubecita.designsystem.spatial

import androidx.compose.animation.EnterExitState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SpatialRoutePhaseTest {
    @Test
    fun `the cinema waits until the screen below has left`() {
        assertEquals(SpatialRoutePhase.Opening, spatialRoutePhase(EnterExitState.PreEnter, EnterExitState.Visible))
        assertEquals(SpatialRoutePhase.Open, spatialRoutePhase(EnterExitState.Visible, EnterExitState.Visible))
    }

    @Test
    fun `the cinema goes as soon as the player starts to leave`() {
        assertEquals(SpatialRoutePhase.Closing, spatialRoutePhase(EnterExitState.Visible, EnterExitState.PostExit))
    }

    @Test
    fun `a player opened and closed again before it has entered never shows the cinema`() {
        assertEquals(SpatialRoutePhase.Closing, spatialRoutePhase(EnterExitState.PreEnter, EnterExitState.PostExit))
    }
}
