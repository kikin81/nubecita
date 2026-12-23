package net.kikin.nubecita.feature.videoplayer.impl.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.postinteractions.ui.comments.CommentItemUi
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsSheetContent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsState
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsStatus
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.adaptive.PostCommentsSheetScaffold
import net.kikin.nubecita.designsystem.component.FixtureFocus
import net.kikin.nubecita.designsystem.component.LocalFocusShownInFixture
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState
import kotlin.time.Instant

/**
 * Screenshot baselines for [VideoPlayerContent] covering every
 * `VideoPlayerLoadStatus` variant the screen renders × light/dark:
 *
 * - **Resolving**: centered progress indicator over black.
 * - **Ready playing**: chrome visible, pause icon active, seek bar
 *   mid-track. Player param is null — layoutlib can't construct
 *   `PlayerSurface`, and `VideoPlayerContent` skips it when player is
 *   null so the layout still renders the poster + chrome layers.
 * - **Ready paused**: same as playing but `isPlaying = false`; locks
 *   the play-icon swap.
 * - **Ready chrome hidden**: chrome `AnimatedVisibility` collapsed —
 *   guards against an accidental "always visible" regression that
 *   would block the video underneath.
 * - **Error**: centered error layout with Retry button.
 *
 * The fixed `heightDp` matches the search-feature screenshot tests so
 * the fullscreen surface renders against a phone-shaped canvas
 * instead of layoutlib's default infinite height.
 */

private const val CANVAS_HEIGHT_DP = 600
private const val SHORT_LANDSCAPE_WIDTH_DP = 880
private const val SHORT_LANDSCAPE_HEIGHT_DP = 330
private const val COMPACT_WIDTH_DP = 412
private const val MEDIUM_WIDTH_DP = 700
private const val EXPANDED_WIDTH_DP = 1000
private const val DETAIL_CANVAS_HEIGHT_DP = 640

@PreviewTest
@Preview(name = "resolving-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "resolving-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentResolvingScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state = VideoPlayerState(loadStatus = VideoPlayerLoadStatus.Resolving),
            player = null,
            onEvent = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-playing-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-playing-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyPlayingScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = true,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-popout-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-popout-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyPopOutScreenshot() {
    // Pop-out / enter-PiP affordance shown (PiP-capable device) — locks the
    // glyph into the mute + PiP utility row under play/pause (nubecita-6rdb.6);
    // when onPopOut is null (other previews) mute sits there alone.
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = true,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
            onPopOut = {},
        )
    }
}

// A folded phone in landscape (880 x 330dp, its height once the status and
// navigation bars are taken off): too short for the chrome to
// overlay its bands, so it stacks them, and too short for the utility row
// under the transport, so mute and pop-out sit beside it. Locks the pop-out
// clear of the seek bar (nubecita-96l4.2.3); before, the seek bar covered it.
@PreviewTest
@Preview(name = "ready-popout-short-landscape-light", showBackground = true, widthDp = SHORT_LANDSCAPE_WIDTH_DP, heightDp = SHORT_LANDSCAPE_HEIGHT_DP)
@Preview(
    name = "ready-popout-short-landscape-dark",
    showBackground = true,
    widthDp = SHORT_LANDSCAPE_WIDTH_DP,
    heightDp = SHORT_LANDSCAPE_HEIGHT_DP,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun VideoPlayerContentReadyPopOutShortLandscapeScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = true,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
            onPopOut = {},
        )
    }
}

// The clip has played to its end (nubecita-96l4.2.7): the play / pause button
// offers Replay (Material Symbols "replay", not the skip-back "replay_10"
// beside it) and the controls stay up.
@PreviewTest
@Preview(name = "ready-ended-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-ended-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyEndedScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = false,
                    hasEnded = true,
                    isMuted = false,
                    positionMs = 30_000L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
            onPopOut = {},
        )
    }
}

@PreviewTest
@Preview(name = "ready-paused-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-paused-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyPausedScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = false,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
        )
    }
}

/**
 * The centre play / pause button's keyboard focus ring (T-Drawable_Focus). Forced through
 * [LocalFocusShownInFixture]: the screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "ready-focus-play-pause-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-focus-play-pause-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyFocusPlayPauseScreenshot() {
    NubecitaCanvasPreviewTheme {
        CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.PlayPause) {
            VideoPlayerContent(
                state =
                    VideoPlayerState(
                        loadStatus = VideoPlayerLoadStatus.Ready,
                        aspectRatio = 16f / 9f,
                        isPlaying = false,
                        isMuted = false,
                        positionMs = 5_400L,
                        durationMs = 30_000L,
                        chromeVisible = true,
                    ),
                player = null,
                onEvent = {},
            )
        }
    }
}

/**
 * The seek bar's keyboard focus ring (T-Drawable_Focus). Forced through
 * [LocalFocusShownInFixture]: the screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "ready-focus-seek-bar-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-focus-seek-bar-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyFocusSeekBarScreenshot() {
    NubecitaCanvasPreviewTheme {
        CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.SeekBar) {
            VideoPlayerContent(
                state =
                    VideoPlayerState(
                        loadStatus = VideoPlayerLoadStatus.Ready,
                        aspectRatio = 16f / 9f,
                        isPlaying = false,
                        isMuted = false,
                        positionMs = 5_400L,
                        durationMs = 30_000L,
                        chromeVisible = true,
                    ),
                player = null,
                onEvent = {},
            )
        }
    }
}

/**
 * The like button's keyboard focus ring, inside the like / repost / comments pill (T-Drawable_Focus). Forced through
 * [LocalFocusShownInFixture]: the screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "ready-focus-like-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-focus-like-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyFocusLikeScreenshot() {
    NubecitaCanvasPreviewTheme {
        CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.VideoPlayerLike) {
            VideoPlayerContent(
                state =
                    VideoPlayerState(
                        loadStatus = VideoPlayerLoadStatus.Ready,
                        aspectRatio = 16f / 9f,
                        isPlaying = false,
                        isMuted = false,
                        positionMs = 5_400L,
                        durationMs = 30_000L,
                        chromeVisible = true,
                    ),
                player = null,
                onEvent = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "ready-chrome-hidden-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "ready-chrome-hidden-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentReadyChromeHiddenScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = true,
                    isMuted = true,
                    positionMs = 12_000L,
                    durationMs = 30_000L,
                    chromeVisible = false,
                ),
            player = null,
            onEvent = {},
        )
    }
}

@PreviewTest
@Preview(name = "pip-chrome-suppressed-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "pip-chrome-suppressed-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentPipScreenshot() {
    // In PiP the chrome is suppressed even though `chromeVisible = true` — the
    // floating window shows only the video. Distinct from ready-chrome-hidden
    // (which hides via chromeVisible = false); this locks the isInPip override.
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    aspectRatio = 16f / 9f,
                    isPlaying = true,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
            isInPip = true,
        )
    }
}

@PreviewTest
@Preview(name = "error-network-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "error-network-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentErrorScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Error(error = VideoPlayerError.Network),
                ),
            player = null,
            onEvent = {},
        )
    }
}

// Posture fixtures (nubecita-z5ok). Both render the same Ready state at the same
// landscape-foldable size; only the simulated window posture differs, so the
// pair discriminates the Grid's two configurations: controller overlaid on the
// video (flat) vs. video in the top half and controller in the bottom half
// (tabletop).
@OptIn(ExperimentalMediaQueryApi::class)
@PreviewTest
@Preview(name = "posture-flat", showBackground = true, widthDp = POSTURE_PREVIEW_WIDTH_DP, heightDp = POSTURE_PREVIEW_HEIGHT_DP)
@Composable
private fun VideoPlayerFlatPostureScreenshot() {
    VideoPlayerPosturePreview(posture = flatWindowPosture())
}

@OptIn(ExperimentalMediaQueryApi::class)
@PreviewTest
@Preview(name = "posture-tabletop", showBackground = true, widthDp = POSTURE_PREVIEW_WIDTH_DP, heightDp = POSTURE_PREVIEW_HEIGHT_DP)
@Composable
private fun VideoPlayerTabletopPostureScreenshot() {
    VideoPlayerPosturePreview(posture = tabletopWindowPosture())
}

// Flex mode on a flip-style foldable: the narrowest, shortest tabletop panel.
// Guards the stacked controls against clipping or overlap there.
@OptIn(ExperimentalMediaQueryApi::class)
@PreviewTest
@Preview(name = "posture-tabletop-flip", showBackground = true, widthDp = FLIP_PREVIEW_WIDTH_DP, heightDp = FLIP_PREVIEW_HEIGHT_DP)
@Composable
private fun VideoPlayerTabletopFlipPostureScreenshot() {
    VideoPlayerPosturePreview(
        posture = tabletopWindowPosture(),
        windowWidth = FLIP_PREVIEW_WIDTH_DP.dp,
        windowHeight = FLIP_PREVIEW_HEIGHT_DP.dp,
    )
}

private fun sampleComment(
    id: String,
    handle: String,
    displayName: String,
    text: String,
    likeCount: Long = 0,
    isLiked: Boolean = false,
    depth: Int = 1,
): CommentItemUi {
    val author =
        AuthorUi(
            did = "did:plc:$id",
            handle = handle,
            displayName = displayName,
            avatarUrl = null,
        )
    val post =
        PostUi(
            id = id,
            cid = "cid_$id",
            author = author,
            createdAt = Instant.parse("2026-10-20T10:00:00Z"),
            text = text,
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(likeCount = likeCount.toInt()),
            viewer =
                ViewerStateUi(
                    isLikedByViewer = isLiked,
                    likeUri = if (isLiked) "at://like/$id" else null,
                ),
            repostedBy = null,
        )
    return CommentItemUi(
        id = id,
        cid = "cid_$id",
        author = author,
        text = text,
        createdAt = Instant.parse("2026-10-20T10:00:00Z"),
        likeCount = likeCount,
        isLiked = isLiked,
        depth = depth,
        post = post,
    )
}

private fun sampleCommentsState(): PostCommentsState =
    PostCommentsState(
        status =
            PostCommentsStatus.Loaded(
                comments =
                    persistentListOf(
                        sampleComment(
                            id = "c1",
                            handle = "alice.bsky.social",
                            displayName = "Alice",
                            text = "This player and comments sheet look incredible!",
                            likeCount = 12,
                            isLiked = true,
                        ),
                        sampleComment(
                            id = "c2",
                            handle = "bob.bsky.social",
                            displayName = "Bob",
                            text = "120Hz smooth animations across phone and foldable.",
                            likeCount = 4,
                            isLiked = false,
                        ),
                    ),
            ),
    )

private fun sampleVideoPlayerState(isCommentsOpen: Boolean = true): VideoPlayerState =
    VideoPlayerState(
        loadStatus = VideoPlayerLoadStatus.Ready,
        aspectRatio = 16f / 9f,
        isPlaying = true,
        isMuted = false,
        positionMs = 5_400L,
        durationMs = 30_000L,
        chromeVisible = true,
        isCommentsOpen = isCommentsOpen,
        author =
            AuthorUi(
                did = "did:plc:sana",
                handle = "sana.nubecita.app",
                displayName = "Sana Okafor",
                avatarUrl = null,
            ),
        stats =
            PostStatsUi(
                likeCount = 2400,
                repostCount = 128,
                replyCount = 42,
            ),
        viewer =
            ViewerStateUi(
                isLikedByViewer = true,
                isRepostedByViewer = false,
            ),
    )

@OptIn(ExperimentalMaterial3Api::class)
@PreviewTest
@Preview(name = "detail-player-comments-compact", widthDp = COMPACT_WIDTH_DP, heightDp = DETAIL_CANVAS_HEIGHT_DP)
@Composable
private fun VideoPlayerDetailWithCommentsCompactScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostCommentsSheetScaffold(
            isCommentsOpen = true,
            onDismiss = {},
            commentsContent = {
                PostCommentsSheetContent(
                    state = sampleCommentsState(),
                    onLikeClick = {},
                    onRetryClick = {},
                    onRefresh = {},
                    onOpenComposer = {},
                    onAuthorClick = {},
                    onCommentClick = {},
                )
            },
            content = {
                VideoPlayerContent(
                    state = sampleVideoPlayerState(isCommentsOpen = true),
                    player = null,
                    onEvent = {},
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@PreviewTest
@Preview(name = "detail-player-comments-medium", widthDp = MEDIUM_WIDTH_DP, heightDp = DETAIL_CANVAS_HEIGHT_DP)
@Composable
private fun VideoPlayerDetailWithCommentsMediumScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostCommentsSheetScaffold(
            isCommentsOpen = true,
            onDismiss = {},
            commentsContent = {
                PostCommentsSheetContent(
                    state = sampleCommentsState(),
                    onLikeClick = {},
                    onRetryClick = {},
                    onRefresh = {},
                    onOpenComposer = {},
                    onAuthorClick = {},
                    onCommentClick = {},
                )
            },
            content = {
                VideoPlayerContent(
                    state = sampleVideoPlayerState(isCommentsOpen = true),
                    player = null,
                    onEvent = {},
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@PreviewTest
@Preview(name = "detail-player-comments-expanded", widthDp = EXPANDED_WIDTH_DP, heightDp = DETAIL_CANVAS_HEIGHT_DP)
@Composable
private fun VideoPlayerDetailWithCommentsExpandedScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostCommentsSheetScaffold(
            isCommentsOpen = true,
            onDismiss = {},
            commentsContent = {
                PostCommentsSheetContent(
                    state = sampleCommentsState(),
                    onLikeClick = {},
                    onRetryClick = {},
                    onRefresh = {},
                    onOpenComposer = {},
                    onAuthorClick = {},
                    onCommentClick = {},
                )
            },
            content = {
                VideoPlayerContent(
                    state = sampleVideoPlayerState(isCommentsOpen = true),
                    player = null,
                    onEvent = {},
                )
            },
        )
    }
}

private val XR_READY_STATE =
    VideoPlayerState(
        loadStatus = VideoPlayerLoadStatus.Ready,
        aspectRatio = 16f / 9f,
        isPlaying = true,
        isMuted = false,
        positionMs = 5_400L,
        durationMs = 30_000L,
        chromeVisible = true,
    )

// Android XR Home Space (nubecita-h6kf.5): the overlay chrome as on a phone, plus the
// Theater Mode button at the end of the mute / pop-out row.
@PreviewTest
@Preview(name = "xr-theater-button-light", showBackground = true, heightDp = CANVAS_HEIGHT_DP)
@Preview(name = "xr-theater-button-dark", showBackground = true, heightDp = CANVAS_HEIGHT_DP, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerContentXrTheaterButtonScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerContent(
            state = XR_READY_STATE,
            player = null,
            onEvent = {},
            onPopOut = {},
            onTheaterModeToggle = {},
        )
    }
}

// Android XR Full Space: the chrome as laid out inside the controls Orbiter below the
// panel, content-sized and in Theater Mode (exit glyph). The Orbiter itself only exists in
// an XR session, so the fixture renders its content on the same black background.
@PreviewTest
@Preview(name = "xr-orbiter-chrome-light", showBackground = true)
@Preview(name = "xr-orbiter-chrome-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VideoPlayerChromeXrOrbiterScreenshot() {
    NubecitaCanvasPreviewTheme {
        VideoPlayerChrome(
            state = XR_READY_STATE,
            onEvent = {},
            modifier = Modifier.background(Color.Black),
            layout = VideoPlayerChromeLayout.Orbiter,
            isTheaterMode = true,
            onTheaterModeToggle = {},
        )
    }
}
