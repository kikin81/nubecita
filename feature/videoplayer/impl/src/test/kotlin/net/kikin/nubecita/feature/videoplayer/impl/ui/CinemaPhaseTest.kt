package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.animation.EnterExitState
import net.kikin.nubecita.designsystem.spatial.SpatialCinemaPhase
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CinemaPhaseTest {
    @Test
    fun `the cinema waits until the screen below has left`() {
        assertEquals(SpatialCinemaPhase.Opening, cinemaPhase(EnterExitState.PreEnter, EnterExitState.Visible))
        assertEquals(SpatialCinemaPhase.Open, cinemaPhase(EnterExitState.Visible, EnterExitState.Visible))
    }

    @Test
    fun `the cinema goes as soon as the player starts to leave`() {
        assertEquals(SpatialCinemaPhase.Closing, cinemaPhase(EnterExitState.Visible, EnterExitState.PostExit))
    }

    @Test
    fun `a player opened and closed again before it has entered never shows the cinema`() {
        assertEquals(SpatialCinemaPhase.Closing, cinemaPhase(EnterExitState.PreEnter, EnterExitState.PostExit))
    }
}
