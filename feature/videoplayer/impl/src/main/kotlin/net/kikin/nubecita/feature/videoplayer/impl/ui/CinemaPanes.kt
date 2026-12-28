package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.video
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.NubecitaAsyncImage
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.NubecitaOverlayIconButton
import net.kikin.nubecita.designsystem.component.keyboardFocusRing
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.savedListFocus
import net.kikin.nubecita.designsystem.semanticColors
import net.kikin.nubecita.designsystem.spacing
import net.kikin.nubecita.feature.videoplayer.impl.R
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState

/** The cinema layout's left pane: the post, and its [comments] below. Without a video, why not. */
@Composable
internal fun CinemaPostPane(
    state: VideoPlayerState,
    onEvent: (VideoPlayerEvent) -> Unit,
    onAuthorClick: () -> Unit,
    onPostClick: () -> Unit,
    comments: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.loadStatus != VideoPlayerLoadStatus.Ready) {
        CinemaStatus(state.loadStatus, onEvent, modifier)
        return
    }
    Column(modifier = modifier) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.s4),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s2),
        ) {
            state.author?.let { CinemaAuthorRow(author = it, onClick = onAuthorClick) }
            if (state.text.isNotBlank()) {
                Text(
                    text = state.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = POST_TEXT_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = MIN_TOUCH_HEIGHT)
                            .keyboardFocusRing(MaterialTheme.shapes.small, MaterialTheme.colorScheme.onSurface)
                            .clickable(
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.video_player_open_post),
                                onClick = onPostClick,
                            ),
                )
            }
            VideoPlayerActionGroup(state = state, onEvent = onEvent, hasCommentsAction = false, hasBookmarkAndShareActions = true)
        }
        Box(modifier = Modifier.weight(1f)) { comments() }
    }
}

@Composable
private fun CinemaStatus(
    status: VideoPlayerLoadStatus,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(modifier = modifier) {
        if (status is VideoPlayerLoadStatus.Error) {
            VideoPlayerErrorBody(
                error = status.error,
                onRetry = { onEvent(VideoPlayerEvent.RetryClicked) },
                modifier = Modifier.fillMaxSize(),
                containerColor = containerColor,
            )
        } else {
            VideoPlayerLoadingBody(modifier = Modifier.fillMaxSize(), containerColor = containerColor)
        }
        CloseButton(onEvent, Modifier.align(Alignment.TopStart).padding(MaterialTheme.spacing.s2))
    }
}

@Composable
private fun CinemaAuthorRow(
    author: AuthorUi,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s2),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MIN_TOUCH_HEIGHT)
                .keyboardFocusRing(CircleShape, MaterialTheme.colorScheme.onSurface)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.video_player_open_profile),
                    onClick = onClick,
                ),
    ) {
        NubecitaAvatar(model = author.avatarUrl, contentDescription = null)
        Column {
            Text(
                text = author.displayName.ifBlank { author.handle },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "@${author.handle}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The cinema layout's right pane: [videos] as still images. Only one video plays at a time, and
 * moving pictures beside it would compete with it. [isQueue]: they come one after the other.
 */
@Composable
internal fun CinemaMoreVideosPane(
    videos: ImmutableList<PostUi>,
    onVideoClick: (PostUi) -> Unit,
    modifier: Modifier = Modifier,
    isQueue: Boolean = false,
    onEndReach: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val currentVideos by rememberUpdatedState(videos)
    val currentOnEndReach by rememberUpdatedState(onEndReach)
    LaunchedEffect(listState) {
        // By key: an index would still point at the end of the list before the last page came in.
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.key
        }.collect { last ->
            if (last != null && currentVideos.takeLast(END_IN_SIGHT).any { it.id == last }) currentOnEndReach()
        }
    }
    CinemaPane(modifier) {
        Column {
            Text(
                text = stringResource(if (isQueue) R.string.video_player_up_next else R.string.video_player_more_videos),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(MaterialTheme.spacing.s4).semantics { heading() },
            )
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = MaterialTheme.spacing.s4),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .savedListFocus(LocalKeyboardFocusAnchors.current)
                        .testTag("video_player_more_videos"),
            ) {
                items(videos, key = { it.id }) { post ->
                    MoreVideoRow(post = post, onClick = { onVideoClick(post) })
                }
            }
        }
    }
}

@Composable
private fun MoreVideoRow(
    post: PostUi,
    onClick: () -> Unit,
) {
    val video = post.embed.video
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s3),
        modifier =
            Modifier
                .fillMaxWidth()
                .keyboardFocusRing(MaterialTheme.shapes.medium, MaterialTheme.colorScheme.onSurface)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.video_player_play_content_description),
                    onClick = onClick,
                ).padding(horizontal = MaterialTheme.spacing.s4, vertical = MaterialTheme.spacing.s2),
    ) {
        Box(
            modifier =
                Modifier
                    .width(THUMBNAIL_WIDTH)
                    .aspectRatio(THUMBNAIL_ASPECT_RATIO)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            NubecitaAsyncImage(
                model = video?.posterUrl,
                contentDescription = video?.altText,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            video?.durationSeconds?.let { seconds ->
                Text(
                    text = formatPositionMs(seconds * MILLIS_PER_SECOND),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.semanticColors.onVideoOverlay,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(MaterialTheme.spacing.s1)
                            .clip(MaterialTheme.shapes.extraSmall)
                            .background(MaterialTheme.semanticColors.videoOverlayScrim)
                            .padding(horizontal = MaterialTheme.spacing.s1),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            if (post.text.isNotBlank()) {
                Text(
                    text = post.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = post.author.displayName.ifBlank { post.author.handle },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The cinema layout's controls: [VideoPlayerChrome]'s, in the shape of the panel below the video. No
 * pop-out button: the system ignores picture-in-picture in Full Space.
 */
@Composable
internal fun CinemaControls(
    state: VideoPlayerState,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    isTheaterMode: Boolean = false,
    onTheaterModeToggle: (() -> Unit)? = null,
) {
    CinemaPane(modifier.testTag("video_player_controller")) {
        Column(
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.s6, vertical = MaterialTheme.spacing.s3),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.align(Alignment.CenterStart)) {
                    CloseButton(onEvent)
                    NubecitaOverlayIconButton(
                        icon = NubecitaIconName.PanoramaHorizontal,
                        accessibilityLabel = stringResource(R.string.video_player_curved_screen),
                        onClick = { onEvent(VideoPlayerEvent.CurvedScreenClicked) },
                        toggleable = true,
                        active = state.isScreenCurved,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s2),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    if (state.hasQueue) {
                        NubecitaOverlayIconButton(
                            icon = NubecitaIconName.SkipPrevious,
                            accessibilityLabel = stringResource(R.string.video_player_previous_video),
                            onClick = { onEvent(VideoPlayerEvent.PreviousVideoClicked) },
                            enabled = state.hasPreviousVideo,
                        )
                    }
                    TransportRow(
                        state = state,
                        onEvent = onEvent,
                        // Five buttons have to fit between those at the sides.
                        gap = if (state.hasQueue) MaterialTheme.spacing.s2 else MaterialTheme.spacing.s4,
                    )
                    if (state.hasQueue) {
                        NubecitaOverlayIconButton(
                            icon = NubecitaIconName.SkipNext,
                            accessibilityLabel = stringResource(R.string.video_player_next_video),
                            onClick = { onEvent(VideoPlayerEvent.NextVideoClicked) },
                            enabled = state.moreVideos.isNotEmpty(),
                        )
                    }
                }
                Row(modifier = Modifier.align(Alignment.CenterEnd)) {
                    MuteButton(isMuted = state.isMuted, onClick = { onEvent(VideoPlayerEvent.MuteClicked) })
                    if (onTheaterModeToggle != null) TheaterModeButton(isActive = isTheaterMode, onClick = onTheaterModeToggle)
                }
            }
            VideoPlayerSeekBar(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                onSeek = { onEvent(VideoPlayerEvent.SeekTo(it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = formatPositionMs(state.positionMs), style = MaterialTheme.typography.labelMedium)
                Text(
                    text = formatPositionMs(state.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CloseButton(
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    NubecitaOverlayIconButton(
        icon = NubecitaIconName.Close,
        accessibilityLabel = stringResource(R.string.video_player_back_content_description),
        onClick = { onEvent(VideoPlayerEvent.BackClicked) },
        modifier = modifier,
    )
}

/** Dark whatever the app's theme is, like the rest of the player, and light enough to be solid on see-through glasses. */
@Composable
private fun CinemaPane(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            content = content,
        )
    }
}

@Preview(widthDp = CINEMA_CONTROLS_WIDTH_DP, heightDp = CINEMA_CONTROLS_HEIGHT_DP)
@Composable
private fun CinemaControlsPreview() {
    CinemaControls(state = CinemaFixtures.state, onEvent = {}, onTheaterModeToggle = {})
}

@Preview(widthDp = CINEMA_CONTROLS_WIDTH_DP, heightDp = CINEMA_CONTROLS_HEIGHT_DP)
@Composable
private fun CinemaControlsQueuePreview() {
    CinemaControls(state = CinemaFixtures.queueState, onEvent = {}, onTheaterModeToggle = {})
}

@Preview(widthDp = CINEMA_PANE_WIDTH_DP, heightDp = CINEMA_PANE_HEIGHT_DP)
@Composable
private fun CinemaMoreVideosPanePreview() {
    CinemaMoreVideosPane(videos = CinemaFixtures.state.moreVideos, onVideoClick = {})
}

private const val POST_TEXT_MAX_LINES = 3

/** With one of the last few rows in view, more videos are asked for. */
private const val END_IN_SIGHT = 3
private const val THUMBNAIL_ASPECT_RATIO = 16f / 9f
private const val MILLIS_PER_SECOND = 1_000L
private val THUMBNAIL_WIDTH = 152.dp
private val MIN_TOUCH_HEIGHT = 48.dp
