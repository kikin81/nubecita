package net.kikin.nubecita.feature.videoplayer.impl.ui

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState
import kotlin.time.Instant

// The panels' sizes in Full Space (SpatialCinemaDefaults), for previews and screenshot tests: a panel
// itself can't be drawn there.
internal const val CINEMA_PANE_WIDTH_DP = 414
internal const val CINEMA_PANE_HEIGHT_DP = 518
internal const val CINEMA_CONTROLS_WIDTH_DP = 581
internal const val CINEMA_CONTROLS_HEIGHT_DP = 209
internal const val CINEMA_STATUS_WIDTH_DP = 696
internal const val CINEMA_STATUS_HEIGHT_DP = 392

/** Sample content for the cinema layout's previews and screenshot tests. */
internal object CinemaFixtures {
    private val author = AuthorUi(did = "did:plc:maya", handle = "maya.example.com", displayName = "Maya Chen", avatarUrl = null)

    val state =
        VideoPlayerState(
            postUri = "at://did:plc:maya/app.bsky.feed.post/0",
            loadStatus = VideoPlayerLoadStatus.Ready,
            aspectRatio = 16f / 9f,
            isPlaying = true,
            isMuted = false,
            positionMs = 5_400L,
            durationMs = 30_000L,
            chromeVisible = true,
            author = author,
            stats = PostStatsUi(replyCount = 12, repostCount = 48, likeCount = 1_204),
            viewer = ViewerStateUi(isLikedByViewer = true),
            text =
                "First light over the ridge this morning. Two hours of climbing in the dark, a thermos of coffee and " +
                    "frozen fingers, and then the whole valley turned gold at once. I would do it all again tomorrow.",
            moreVideos =
                persistentListOf(
                    video(1, "Fog rolling through the pines", 42),
                    video(2, "How I pack for a winter summit: every layer, every snack and why", 187),
                    video(3, "", 9),
                    video(4, "The descent", null),
                    video(5, "Camp kitchen tour", 64),
                    video(6, "Snow report", 31),
                ),
        )

    /** Opened from a feed of videos, at its first one. */
    val queueState = state.copy(hasQueue = true, moreVideos = state.moreVideos.take(3).toImmutableList())

    private fun video(
        index: Int,
        text: String,
        durationSeconds: Int?,
    ) = PostUi(
        id = "at://did:plc:maya/app.bsky.feed.post/$index",
        cid = "cid-$index",
        author = author,
        createdAt = Instant.parse("2026-12-01T12:00:00Z"),
        text = text,
        facets = persistentListOf(),
        embed =
            EmbedUi.Video(
                posterUrl = null,
                playlistUrl = "https://video.example.com/$index.m3u8",
                aspectRatio = 16f / 9f,
                durationSeconds = durationSeconds,
                altText = null,
            ),
        stats = PostStatsUi(),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )
}
