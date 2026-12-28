package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.media3.common.Player
import net.kikin.nubecita.core.common.input.handleMediaKey
import net.kikin.nubecita.core.common.input.isChromeActivityKey
import net.kikin.nubecita.core.common.input.mediaKeyShortcuts
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import net.kikin.nubecita.designsystem.spatial.SpatialCinema
import net.kikin.nubecita.designsystem.spatial.SpatialCinemaPhase
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.WorkspacePanel
import net.kikin.nubecita.designsystem.spatial.rememberSpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.rememberWorkspacePanelWindowInfo
import net.kikin.nubecita.designsystem.spatial.workspacePanelKeys
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState

/**
 * The player in Android XR Full Space: the video on a screen of its own, the post and its [comments]
 * on the left, more videos on the right and the controls below. See [SpatialCinema].
 *
 * Selecting the video hides or shows everything around it; nothing fades by itself, because the panes
 * are there to be read. With a hardware keyboard any key shows them again and the playback keys work
 * from every pane.
 */
@Composable
internal fun CinemaPlayer(
    state: VideoPlayerState,
    player: Player?,
    phase: SpatialCinemaPhase,
    hasHardwareKeyboard: Boolean,
    onEvent: (VideoPlayerEvent) -> Unit,
    onAuthorClick: () -> Unit,
    onPostClick: () -> Unit,
    isTheaterMode: Boolean,
    onTheaterModeToggle: (() -> Unit)?,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    comments: @Composable () -> Unit,
) {
    val panels =
        rememberSpatialWorkspaceState(
            onShortcut = { event -> event.handleMediaKey { onEvent(VideoPlayerEvent.MediaKey(it)) } },
        )
    val surface = remember(player) { CinemaSurface(player) }
    // Out here: the pane leaves with the controls, and should come back where it was.
    val moreVideosListState = rememberLazyListState()
    val anchors = remember { KeyboardFocusAnchors() }
    // The panes that are windows of their own take keys only where there are anchors.
    CompositionLocalProvider(
        LocalKeyboardFocusAnchors provides if (hasHardwareKeyboard) anchors else null,
        LocalWindowInfo provides rememberWorkspacePanelWindowInfo(panels, WorkspacePanel.Main),
    ) {
        SpatialCinema(
            state = panels,
            phase = phase,
            hasVideo = state.loadStatus == VideoPlayerLoadStatus.Ready,
            arePanesShown = state.chromeVisible,
            aspectRatio = state.aspectRatio,
            screenDescription = state.altText,
            isCurved = state.isScreenCurved,
            onSurfaceChange = surface::set,
            onScreenClick = { onEvent(VideoPlayerEvent.ToggleChrome) },
            sidePane =
                if (state.moreVideos.isEmpty()) {
                    null
                } else {
                    {
                        CinemaMoreVideosPane(
                            videos = state.moreVideos,
                            onVideoClick = { onEvent(VideoPlayerEvent.MoreVideoClicked(it)) },
                            listState = moreVideosListState,
                        )
                    }
                },
            controls = {
                CinemaControls(
                    state = state,
                    onEvent = onEvent,
                    isTheaterMode = isTheaterMode,
                    onTheaterModeToggle = onTheaterModeToggle,
                )
            },
            modifier = modifier,
        ) {
            // The post's cards would take J, K and L, which are the player's.
            CompositionLocalProvider(LocalKeyboardFocusAnchors provides null) {
                NubecitaTheme(darkTheme = true, dynamicColor = false) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        modifier = cinemaKeys(panels, anchors, hasHardwareKeyboard, arePanesShown = state.chromeVisible, onEvent),
                    ) { innerPadding ->
                        CinemaPostPane(
                            state = state,
                            onEvent = onEvent,
                            onAuthorClick = onAuthorClick,
                            onPostClick = onPostClick,
                            comments = comments,
                            modifier = Modifier.fillMaxSize().padding(innerPadding),
                        )
                    }
                }
            }
        }
    }
}

/** Hands the player the cinema's surface, and takes back only that one: another may have replaced it. */
private class CinemaSurface(
    private val player: Player?,
) {
    private var surface: android.view.Surface? = null

    fun set(newSurface: android.view.Surface?) {
        if (newSurface == null) {
            player?.clearVideoSurface(surface)
        } else if (player != null) {
            player.setVideoSurface(newSurface)
            // A finished clip has no frame left to draw, and there would be no screen to see.
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(player.currentPosition)
        }
        surface = newSurface
    }
}

/** For the root of the app's own window. The panes that are windows of their own have it built in. */
private fun cinemaKeys(
    panels: SpatialWorkspaceState,
    anchors: KeyboardFocusAnchors,
    hasHardwareKeyboard: Boolean,
    arePanesShown: Boolean,
    onEvent: (VideoPlayerEvent) -> Unit,
): Modifier {
    if (!hasHardwareKeyboard) return Modifier
    return Modifier
        .workspacePanelKeys(panels, WorkspacePanel.Main, anchors)
        .onPreviewKeyEvent { event ->
            val showsPanes =
                isChromeActivityKey(
                    key = event.key,
                    type = event.type,
                    isRepeat = event.nativeKeyEvent.repeatCount > 0,
                    isChromeVisible = arePanesShown,
                )
            if (showsPanes) onEvent(VideoPlayerEvent.KeyboardActivity)
            false
        }.mediaKeyShortcuts { onEvent(VideoPlayerEvent.MediaKey(it)) }
        .keyboardFocusAnchor(enabled = true, anchors = anchors)
}

/** Where the player is in its navigation transition. Null: a host without one, so it is open. */
internal fun Transition<EnterExitState>?.cinemaPhase(): SpatialCinemaPhase = if (this == null) SpatialCinemaPhase.Open else cinemaPhase(currentState, targetState)

internal fun cinemaPhase(
    current: EnterExitState,
    target: EnterExitState,
): SpatialCinemaPhase =
    when {
        target != EnterExitState.Visible -> SpatialCinemaPhase.Closing
        current != EnterExitState.Visible -> SpatialCinemaPhase.Opening
        else -> SpatialCinemaPhase.Open
    }
