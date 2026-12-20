package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview
import java.time.ZoneOffset
import kotlin.time.Instant

/**
 * A live author on a post card and on the focus post.
 *
 * Post lists are drawn on `surface`, so these fixtures paint that under the card:
 * the ring between picture and mark must disappear into it. The fixture status
 * ends in 2099, so the mark does not depend on the day the baseline was made.
 */
private fun livePost(
    live: Boolean = true,
    name: String = "Marisol Vega",
    text: String = "Shape morphing in Compose, from scratch. Starting in a minute.",
): PostUi =
    PostUi(
        id = "at://did:plc:marisol/app.bsky.feed.post/live-$name-$live",
        cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
        author =
            AuthorUi(
                did = "did:plc:marisol",
                handle = "marisol.dev",
                displayName = name,
                avatarUrl = null,
                liveStatus = if (live) LiveStatusUiFixtures.live() else null,
            ),
        createdAt = Instant.parse("2025-10-15T12:00:00Z"),
        text = text,
        facets = persistentListOf(),
        embed = EmbedUi.Empty,
        stats = PostStatsUi(replyCount = 3, repostCount = 1, likeCount = 24),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

@Composable
private fun OnSurface(content: @Composable () -> Unit) {
    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) { content() }
}

@PreviewTest
@Preview(name = "live-light", showBackground = true)
@Preview(name = "live-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardLiveScreenshot() {
    OnSurface { PostCard(post = livePost()) }
}

/**
 * A live reply between two plain posts: the thread line stops clear of the mark, and the three pictures line up.
 *
 * The Spanish and Portuguese labels are the wide ones ("EN VIVO", "AO VIVO"):
 * the pill must stay clear of the text column. At twice the font size it stops
 * growing at 1.3, so it still leaves most of the picture showing.
 */
@PreviewTest
@Preview(name = "live-in-thread-light", showBackground = true)
@Preview(name = "live-in-thread-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "live-in-thread-es419", showBackground = true, locale = "b+es+419")
@Preview(name = "live-in-thread-ptBR", showBackground = true, locale = "pt-rBR")
@Preview(name = "live-in-thread-es419-font-scale-2", showBackground = true, locale = "b+es+419", fontScale = 2f)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardLiveInThreadScreenshot() {
    OnSurface {
        PostCard(post = livePost(live = false, name = "Alice Chen", text = "Anyone streaming tonight?"), connectBelow = true)
        PostCard(post = livePost(text = "I am, right now."), connectAbove = true, connectBelow = true)
        PostCard(post = livePost(live = false, name = "Alice Chen", text = "On my way."), connectAbove = true)
    }
}

/** Keyboard focus on a live avatar: the ring sits outside the mark. */
@PreviewTest
@Preview(name = "live-avatar-focused-light", showBackground = true)
@Preview(name = "live-avatar-focused-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardLiveAvatarFocusedScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.Avatar) {
        OnSurface { PostCard(post = livePost()) }
    }
}

/** A host that paints its cards another colour passes it, and the ring follows. */
@PreviewTest
@Preview(name = "live-on-container-light", showBackground = true)
@Preview(name = "live-on-container-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardLiveOnContainerScreenshot() {
    PostCard(post = livePost(), avatarGapColor = MaterialTheme.colorScheme.surfaceContainer)
}

@PreviewTest
@Preview(name = "focus-live-light", showBackground = true)
@Preview(name = "focus-live-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "focus-live-es419", showBackground = true, locale = "b+es+419")
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun FocusPostCardLiveScreenshot() {
    OnSurface {
        FocusPostCard(
            post = livePost(),
            followState = FocusFollowState.NotFollowing,
            zoneId = ZoneOffset.UTC,
            connectAbove = true,
        )
    }
}
