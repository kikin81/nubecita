package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState

// The panels of the cinema layout (Android XR Full Space), each at its own size. How they are placed
// around the video can't be drawn here. No light variants: the player is always dark.

@PreviewTest
@Preview(name = "cinema-post", widthDp = CINEMA_PANE_WIDTH_DP, heightDp = CINEMA_PANE_HEIGHT_DP)
@Composable
private fun CinemaPostPaneScreenshot() {
    CinemaMainPanel(CinemaFixtures.state)
}

@PreviewTest
@Preview(name = "cinema-loading", widthDp = CINEMA_STATUS_WIDTH_DP, heightDp = CINEMA_STATUS_HEIGHT_DP)
@Composable
private fun CinemaLoadingScreenshot() {
    CinemaMainPanel(VideoPlayerState(loadStatus = VideoPlayerLoadStatus.Resolving))
}

@PreviewTest
@Preview(name = "cinema-error", widthDp = CINEMA_STATUS_WIDTH_DP, heightDp = CINEMA_STATUS_HEIGHT_DP)
@Composable
private fun CinemaErrorScreenshot() {
    CinemaMainPanel(VideoPlayerState(loadStatus = VideoPlayerLoadStatus.Error(VideoPlayerError.Network)))
}

@PreviewTest
@Preview(name = "cinema-more-videos", widthDp = CINEMA_PANE_WIDTH_DP, heightDp = CINEMA_PANE_HEIGHT_DP)
@Composable
private fun CinemaMoreVideosScreenshot() {
    CinemaMoreVideosPane(videos = CinemaFixtures.state.moreVideos, onVideoClick = {})
}

@PreviewTest
@Preview(name = "cinema-up-next", widthDp = CINEMA_PANE_WIDTH_DP, heightDp = CINEMA_PANE_HEIGHT_DP)
@Composable
private fun CinemaUpNextScreenshot() {
    CinemaMoreVideosPane(videos = CinemaFixtures.queueState.moreVideos, onVideoClick = {}, isQueue = true)
}

/** Flat, on a see-through display: no Theater Mode button. */
@PreviewTest
@Preview(name = "cinema-controls-flat", widthDp = CINEMA_CONTROLS_WIDTH_DP, heightDp = CINEMA_CONTROLS_HEIGHT_DP)
@Composable
private fun CinemaControlsFlatScreenshot() {
    CinemaControls(state = CinemaFixtures.state, onEvent = {})
}

/** Curved, and every button there can be. */
@PreviewTest
@Preview(name = "cinema-controls-curved", widthDp = CINEMA_CONTROLS_WIDTH_DP, heightDp = CINEMA_CONTROLS_HEIGHT_DP)
@Composable
private fun CinemaControlsCurvedScreenshot() {
    CinemaControls(
        state = CinemaFixtures.state.copy(isScreenCurved = true),
        onEvent = {},
        onTheaterModeToggle = {},
    )
}

/** Opened from a feed, at its first video: nothing to go back to, and every other button there can be. */
@PreviewTest
@Preview(name = "cinema-controls-queue", widthDp = CINEMA_CONTROLS_WIDTH_DP, heightDp = CINEMA_CONTROLS_HEIGHT_DP)
@Composable
private fun CinemaControlsQueueScreenshot() {
    CinemaControls(
        state = CinemaFixtures.queueState,
        onEvent = {},
        onTheaterModeToggle = {},
    )
}

/** What CinemaPlayer puts around the pane in the app's own window. */
@Composable
private fun CinemaMainPanel(state: VideoPlayerState) {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CinemaPostPane(
                state = state,
                onEvent = {},
                onAuthorClick = {},
                onPostClick = {},
                comments = { Text("Comments") },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
