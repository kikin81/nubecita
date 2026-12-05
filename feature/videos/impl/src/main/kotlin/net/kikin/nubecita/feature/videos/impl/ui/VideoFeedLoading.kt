package net.kikin.nubecita.feature.videos.impl.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import coil3.compose.AsyncImage
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.feature.videos.impl.VideoFeedTestTags

/**
 * The feed while its first page loads. With [posterUrl] (the thumbnail the user
 * tapped to get here) the poster fills the canvas, dimmed, under the loading
 * indicator, so the open continues from that thumbnail instead of cutting to
 * black. The page that replaces this draws the same poster at full strength,
 * from Coil's cache, so the hand-off reads as the video brightening in place.
 *
 * Without a poster it is the plain black canvas the feed has always shown.
 * Coil's AsyncImage directly, with black painters, for the reason
 * [VideoFeedPage] gives: the design-system image wrapper's light placeholder
 * would flash a grey rectangle on this always-black canvas.
 */
@Composable
internal fun VideoFeedLoading(
    posterUrl: String?,
    modifier: Modifier = Modifier,
) {
    val blackPainter = remember { ColorPainter(Color.Black) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (posterUrl != null) {
            AsyncImage(
                model = posterUrl,
                contentDescription = null,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .alpha(LOADING_POSTER_ALPHA)
                        .testTag(VideoFeedTestTags.LOADING_POSTER),
                contentScale = ContentScale.Fit,
                placeholder = blackPainter,
                error = blackPainter,
                fallback = blackPainter,
            )
        }
        NubecitaWavyProgressIndicator()
    }
}

/**
 * Dim enough that the loading indicator reads over a bright frame and the frame
 * reads as "not playing yet", bright enough to stay recognisably the video
 * that was tapped.
 */
private const val LOADING_POSTER_ALPHA = 0.5f
