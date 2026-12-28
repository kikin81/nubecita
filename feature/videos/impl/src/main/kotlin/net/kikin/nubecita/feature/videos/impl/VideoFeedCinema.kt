package net.kikin.nubecita.feature.videos.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute
import net.kikin.nubecita.feature.videoplayer.api.VideoQueue
import net.kikin.nubecita.feature.videos.api.VideoFeed

/**
 * [route]'s feed: [screen] everywhere but in Android XR Full Space, where the player's cinema takes
 * over with the same feed, from the video being watched. A tall video swiped by hand is made for a
 * phone; there it would be one more flat panel, with nothing beside it but the feed it came from.
 *
 * Entering Full Space with the feed open does the same. [screen] says which video is being watched
 * through its parameter; a feed opened without a video first has to find out what it starts with.
 */
@Composable
internal fun VideoFeedOrCinema(
    route: VideoFeed,
    screen: @Composable (onWatch: (postUri: String) -> Unit) -> Unit,
) {
    // Read in Full Space only, so that a swipe doesn't recompose the entry elsewhere.
    var watching by rememberSaveable { mutableStateOf(route.startPostUri) }
    val postUri = if (rememberSpatialSessionEnvironment().isSpatialUiEnabled) watching else null
    if (postUri == null) {
        screen { watching = it }
        return
    }
    val navState = LocalMainShellNavState.current
    val navigator = LocalAppNavigator.current
    LaunchedEffect(Unit) {
        // Closing the cinema leads back to where the feed was opened, as closing the feed does.
        if (navState.backStack.lastOrNull() == route) navState.removeLast()
        navigator.goTo(VideoPlayerRoute(postUri = postUri, queue = VideoQueue(authorDid = route.authorDid)))
    }
}
