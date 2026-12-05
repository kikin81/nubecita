package net.kikin.nubecita.feature.videos.impl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.NubecitaTheme

/**
 * A 9:16 single-colour poster as a `data:` URI: layoutlib has no network, and a
 * remote URL would fall back to the black painter, making the with-poster
 * baseline identical to the plain one.
 */
private const val LOADING_POSTER_9X16 =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAkAAAAQCAIAAABLKsIUAAAAF0lEQVR42mOsWPWfAQdgYsANRuUGhxwA0uQCQS3T4GYAAAAASUVORK5CYII="

/** Black at every theme, like the feed's Scaffold; see VideoFeedPageScreenshotTest. */
@Composable
private fun LoadingCanvas(content: @Composable () -> Unit) {
    NubecitaTheme(dynamicColor = false) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { content() }
    }
}

/** Opened from a carousel thumbnail: its poster, dimmed, under the indicator. */
@PreviewTest
@Preview(name = "loading-with-poster", showBackground = true, heightDp = 600)
@Composable
private fun VideoFeedLoadingWithPosterPreview() {
    LoadingCanvas { VideoFeedLoading(posterUrl = LOADING_POSTER_9X16) }
}

/** Opened with no poster to carry over (e.g. from a profile): black canvas, indicator only. */
@PreviewTest
@Preview(name = "loading-no-poster", showBackground = true, heightDp = 600)
@Composable
private fun VideoFeedLoadingNoPosterPreview() {
    LoadingCanvas { VideoFeedLoading(posterUrl = null) }
}
