package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.android.tools.screenshot.PreviewTest
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.app.bsky.richtext.FacetMention
import io.github.kikin81.atproto.app.bsky.richtext.FacetTag
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Uri
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostTranslationUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview
import java.time.ZoneOffset
import kotlin.time.Instant

/**
 * The keyboard focus state of each focusable thing inside a post (T-Drawable_Focus): the
 * highlight on a mention, a link and a tag in the body, and the ring around the avatar, the
 * author line, the translate chip, "Show original", an image, and the thread's focus-post
 * header.
 *
 * Forced through [LocalFocusShownInFixture]: the screenshot host renders one frame with no
 * focus owner, so a focus request is not deterministic there. One target per fixture, so
 * each baseline shows exactly one focused thing against its unfocused neighbours.
 */
@Composable
private fun Focused(
    target: FixtureFocus,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalFocusShownInFixture provides target, content = content)
}

@PreviewTest
@Preview(name = "post-focus-mention-light")
@Preview(name = "post-focus-mention-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusMentionPreview() {
    Focused(FixtureFocus.Mention) { PostCard(post = richPost()) }
}

@PreviewTest
@Preview(name = "post-focus-link-light")
@Preview(name = "post-focus-link-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusLinkPreview() {
    Focused(FixtureFocus.Link) { PostCard(post = richPost()) }
}

@PreviewTest
@Preview(name = "post-focus-tag-light")
@Preview(name = "post-focus-tag-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusTagPreview() {
    Focused(FixtureFocus.Tag) { PostCard(post = richPost()) }
}

@PreviewTest
@Preview(name = "post-focus-avatar-light")
@Preview(name = "post-focus-avatar-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusAvatarPreview() {
    Focused(FixtureFocus.Avatar) { PostCard(post = richPost()) }
}

@PreviewTest
@Preview(name = "post-focus-author-line-light")
@Preview(name = "post-focus-author-line-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusAuthorLinePreview() {
    Focused(FixtureFocus.AuthorLine) { PostCard(post = richPost()) }
}

@PreviewTest
@Preview(name = "post-focus-translate-chip-light")
@Preview(name = "post-focus-translate-chip-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusTranslateChipPreview() {
    Focused(FixtureFocus.TranslateChip) {
        PostCard(post = richPost(), translation = PostTranslationUi.Offered("de"))
    }
}

@PreviewTest
@Preview(name = "post-focus-show-original-light")
@Preview(name = "post-focus-show-original-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusShowOriginalPreview() {
    Focused(FixtureFocus.ShowOriginal) {
        PostCard(
            post = richPost(),
            translation = PostTranslationUi.Shown(sourceLanguage = "de", text = "Good morning, happy day", facets = persistentListOf()),
        )
    }
}

@PreviewTest
@Preview(name = "post-focus-image-light")
@Preview(name = "post-focus-image-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostFocusImagePreview() {
    Focused(FixtureFocus.Image) {
        PostCard(
            post = richPost(text = "Morning light on the ridge.", facets = persistentListOf(), embed = EmbedUi.Images(persistentListOf(IMAGE))),
            onImageClick = {},
        )
    }
}

// On the canvas, like FocusPostCard's own baselines: the focus post has no card.
@PreviewTest
@Preview(name = "focus-post-header-focused-light", showBackground = true)
@Preview(name = "focus-post-header-focused-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FocusPostHeaderFocusedPreview() {
    NubecitaCanvasPreviewTheme {
        Focused(FixtureFocus.FocusHeader) {
            FocusPostCard(post = richPost(), followState = FocusFollowState.NotFollowing, zoneId = ZoneOffset.UTC)
        }
    }
}

// "Guten Morgen @alice.bsky.social https://nubecita.app #ColorADay #Autumn"
//  0            13                 31 32                  52 53       63 64    71
private const val RICH_TEXT = "Guten Morgen @alice.bsky.social https://nubecita.app #ColorADay #Autumn"

private val RICH_FACETS: ImmutableList<Facet> =
    persistentListOf(
        Facet(features = listOf(FacetMention(did = Did("did:plc:alice000000000000000"))), index = FacetByteSlice(byteStart = 13, byteEnd = 31)),
        Facet(features = listOf(FacetLink(uri = Uri("https://nubecita.app"))), index = FacetByteSlice(byteStart = 32, byteEnd = 52)),
        Facet(features = listOf(FacetTag(tag = "ColorADay")), index = FacetByteSlice(byteStart = 53, byteEnd = 63)),
        Facet(features = listOf(FacetTag(tag = "Autumn")), index = FacetByteSlice(byteStart = 64, byteEnd = 71)),
    )

private val IMAGE =
    ImageUi(
        fullsizeUrl = "https://example.com/placeholder/0.jpg",
        thumbUrl = "https://example.com/placeholder/0.jpg",
        altText = "Placeholder image",
        aspectRatio = 1.5f,
    )

private fun richPost(
    text: String = RICH_TEXT,
    facets: ImmutableList<Facet> = RICH_FACETS,
    embed: EmbedUi = EmbedUi.Empty,
): PostUi =
    PostUi(
        id = "at://did:plc:fake/app.bsky.feed.post/focus",
        cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
        author = AuthorUi("did:plc:fake", "edith.bsky.social", "Edith", null),
        // Absolute-date bucket, so the relative time renders the same on every run.
        createdAt = Instant.parse("2025-10-15T12:00:00Z"),
        text = text,
        facets = facets,
        embed = embed,
        stats = PostStatsUi(replyCount = 2, repostCount = 5, likeCount = 15),
        viewer = ViewerStateUi(),
        repostedBy = null,
        langs = persistentListOf("de"),
    )
