package net.kikin.nubecita.feature.videoplayer.impl.ui

import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VideoPlayerKeysTest {
    @Test
    fun readyWithHiddenControls_holdsTheTab() {
        assertTrue(holdsTabToRevealControls(VideoPlayerLoadStatus.Ready, areControlsVisible = false, isInPip = false))
    }

    @Test
    fun readyWithControlsShown_letsTheTabThrough() {
        assertFalse(holdsTabToRevealControls(VideoPlayerLoadStatus.Ready, areControlsVisible = true, isInPip = false))
    }

    @Test
    fun errorState_letsTheTabReachRetry() {
        val error = VideoPlayerLoadStatus.Error(VideoPlayerError.Network)
        assertFalse(holdsTabToRevealControls(error, areControlsVisible = false, isInPip = false))
        assertFalse(holdsTabToRevealControls(error, areControlsVisible = true, isInPip = false))
    }

    @Test
    fun pictureInPicture_letsTheTabThrough() {
        // The controls never show in PiP, so a held Tab would never be replayed.
        assertFalse(holdsTabToRevealControls(VideoPlayerLoadStatus.Ready, areControlsVisible = false, isInPip = true))
    }

    @Test
    fun loadingStates_letTheTabThrough() {
        assertFalse(holdsTabToRevealControls(VideoPlayerLoadStatus.Idle, areControlsVisible = false, isInPip = false))
        assertFalse(holdsTabToRevealControls(VideoPlayerLoadStatus.Resolving, areControlsVisible = false, isInPip = false))
    }
}
