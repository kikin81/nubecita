package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.kikin81.atproto.compose.material3.rememberBlueskyAnnotatedString
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.time.rememberRelativeTimeText
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R
import kotlin.time.Instant

/**
 * Renders a Bluesky `app.bsky.embed.record#viewRecord` as a nested
 * "quote post" card. Density matches the official Bluesky Android
 * client: parent layout minus the action row, smaller (32 dp) avatar,
 * single-line author treatment, full body text (no truncation), and
 * an embed slot that dispatches the quoted post's own embed.
 *
 * **Tap target.** When [onTap] is non-null the Surface is wrapped in
 * `Modifier.clickable(onClick = onTap)` so the quoted region carries
 * its own ripple + click semantics. Compose's clickable consumes the
 * gesture, so a host PostCard's outer `Modifier.clickable` will NOT
 * fire when the user taps the quoted region. When [onTap] is null
 * the Surface stays inert — preserving the preview / screenshot path
 * and any non-interactive call site.
 *
 * **Recursion bound.** [QuotedPostUi.embed] is typed as
 * [QuotedEmbedUi] which deliberately excludes a `Record` variant —
 * the one-level quote-of-quote bound is enforced at the type system,
 * not by runtime guards. A nested record on the wire produces
 * [QuotedEmbedUi.QuotedThreadChip] at the mapper boundary which
 * renders as a "View thread" placeholder here.
 *
 * **Video render.** Quoted-post videos route through
 * [quotedVideoEmbedSlot] — the host-supplied slot lambda that lives
 * in `:feature:feed:impl` and binds the FeedScreen-scoped
 * `FeedVideoPlayerCoordinator`. Default `null` keeps `:designsystem`
 * Media3-free for previews / screenshot tests.
 */
@Composable
public fun PostCardQuotedPost(
    quotedPost: QuotedPostUi,
    modifier: Modifier = Modifier,
    onTap: (() -> Unit)? = null,
    // Tap on one of the quoted post's OWN images. When non-null the image cell
    // intercepts the gesture and opens the media viewer for the quoted post;
    // when null the image stays inert so the tap falls through to [onTap] (the
    // quoted-post detail) — preserving the previous whole-card behavior and the
    // `:designsystem` preview / screenshot path.
    onImageClick: ((imageIndex: Int) -> Unit)? = null,
    quotedVideoEmbedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)? = null,
) {
    // Surface (not Column + clip + background) so LocalContentColor
    // resolves to the right contrast against surfaceContainerLow and
    // tonal-elevation semantics match other embed cards in the design
    // system (PostCardExternalEmbed, PostCardImageEmbed).
    val tapModifier = if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = QUOTED_CARD_SHAPE,
        modifier = modifier.fillMaxWidth().then(tapModifier),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            QuotedAuthorLine(quotedPost = quotedPost)
            Spacer(Modifier.height(4.dp))
            QuotedBodyText(quotedPost = quotedPost)
            QuotedEmbedSlot(
                embed = quotedPost.embed,
                onImageClick = onImageClick,
                quotedVideoEmbedSlot = quotedVideoEmbedSlot,
            )
        }
    }
}

/**
 * Single non-wrapping row: 32 dp avatar, displayName + handle +
 * relative-time on one visual line. Same right-pinned-timestamp
 * behavior as parent [PostCard.AuthorLine] — handle takes
 * `weight(1f)` so a long handle ellipsizes only when it would
 * otherwise overflow.
 */
@Composable
private fun QuotedAuthorLine(quotedPost: QuotedPostUi) {
    val timestamp by rememberRelativeTimeText(then = quotedPost.createdAt)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NubecitaAvatar(
            model = quotedPost.author.avatarUrl,
            contentDescription = quotedPost.author.displayName,
            size = 32.dp,
        )
        Text(
            text = quotedPost.author.displayName,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.postcard_handle, quotedPost.author.handle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.postcard_relative_time, timestamp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (quotedPost.editedAt != null) EditedMarker()
    }
}

/**
 * Body text with facet-styled annotations (mentions, links, tags) —
 * same `rememberBlueskyAnnotatedString` helper the parent post body
 * uses, just at the smaller `bodyMedium` style. NO `maxLines` cap;
 * the official client renders quoted posts in full.
 */
@Composable
private fun QuotedBodyText(quotedPost: QuotedPostUi) {
    val annotated = rememberBlueskyAnnotatedString(text = quotedPost.text, facets = quotedPost.facets)
    val position = quotedPost.threadPosition
    val spokenPosition = position?.let { stringResource(R.string.thread_position_a11y, it.index, it.count) }
    val body =
        remember(annotated, spokenPosition) {
            if (spokenPosition != null) annotated.withThreadPositionSlot(spokenPosition) else annotated
        }
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        inlineContent = rememberThreadPositionInlineContent(position),
    )
}

/**
 * Exhaustive dispatch over [QuotedEmbedUi]. Reuses parent leaf
 * composables for [QuotedEmbedUi.Images] and [QuotedEmbedUi.External]
 * (their payloads are structurally identical to the parent variants).
 * Video routes through [quotedVideoEmbedSlot] — a default-null lambda
 * keeps `:designsystem` Media3-free.
 *
 * No `else` branch — `QuotedEmbedUi` is sealed, and adding a future
 * variant becomes a compile error here.
 */
@Composable
private fun QuotedEmbedSlot(
    embed: QuotedEmbedUi,
    onImageClick: ((imageIndex: Int) -> Unit)?,
    quotedVideoEmbedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)?,
) {
    when (embed) {
        QuotedEmbedUi.Empty -> Unit
        is QuotedEmbedUi.ImageContainerEmbed -> {
            Spacer(Modifier.height(8.dp))
            // Images and Gallery share the carousel; wrapper-type
            // duplication, payload reuse — the inner ImmutableList<ImageUi>
            // is the same shape the parent's EmbedUi.ImageContainerEmbed carries.
            PostCardImageEmbed(items = embed.items, onImageClick = onImageClick)
        }
        is QuotedEmbedUi.External -> {
            Spacer(Modifier.height(8.dp))
            PostCardExternalEmbed(
                uri = embed.uri,
                domain = embed.domain,
                title = embed.title,
                description = embed.description,
                thumbUrl = embed.thumbUrl,
                // Null onTap → PostCardExternalEmbed omits Modifier.clickable
                // entirely. Tap behavior for the quoted card as a whole is
                // owned by the host via PostCardQuotedPost's outer onTap —
                // wiring lands on the whole card surface, not on each inner
                // affordance, so a tap anywhere on the quoted region routes
                // to the quoted post's PostDetail.
                onTap = null,
                standardSite = embed.standardSite,
            )
        }
        is QuotedEmbedUi.Gif -> {
            Spacer(Modifier.height(8.dp))
            PostCardGifEmbed(gifUrl = embed.gifUrl, aspectRatio = embed.aspectRatio, alt = embed.alt)
        }
        is QuotedEmbedUi.Video -> {
            if (quotedVideoEmbedSlot != null) {
                Spacer(Modifier.height(8.dp))
                quotedVideoEmbedSlot(embed)
            }
        }
        QuotedEmbedUi.QuotedThreadChip -> {
            Spacer(Modifier.height(8.dp))
            QuotedThreadChip()
        }
        is QuotedEmbedUi.RecordWithMedia -> {
            Spacer(Modifier.height(8.dp))
            QuotedRecordWithMediaSlot(
                media = embed.media,
                onImageClick = onImageClick,
                quotedVideoEmbedSlot = quotedVideoEmbedSlot,
            )
        }
        is QuotedEmbedUi.Unsupported -> {
            Spacer(Modifier.height(8.dp))
            PostCardUnsupportedEmbed(typeUri = embed.typeUri)
        }
    }
}

/**
 * Renders the inner-quote `recordWithMedia` composition: media leaf
 * on top, then a one-level [QuotedThreadChip] standing in for the
 * doubly-quoted sub-quote (the recursion bound — see [QuotedEmbedUi]).
 *
 * Mirrors [PostCardRecordWithMediaEmbed] at the outer level, minus the
 * record/unavailable branch (collapsed to the chip here) and minus the
 * outer-tap plumbing (the host [PostCardQuotedPost]'s `onTap` already
 * owns the whole quoted region's click target). The media's Video
 * branch routes through [quotedVideoEmbedSlot] for the same Media3-free
 * `:designsystem` reason that [PostCardQuotedPost] does.
 *
 * Exhaustive `when` over [QuotedEmbedUi.MediaEmbed] — no `else` branch.
 */
@Composable
private fun QuotedRecordWithMediaSlot(
    media: QuotedEmbedUi.MediaEmbed,
    onImageClick: ((imageIndex: Int) -> Unit)?,
    quotedVideoEmbedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)?,
) {
    Column {
        val mediaRendered: Boolean =
            when (media) {
                is QuotedEmbedUi.ImageContainerEmbed -> {
                    PostCardImageEmbed(items = media.items, onImageClick = onImageClick)
                    true
                }
                is QuotedEmbedUi.External -> {
                    PostCardExternalEmbed(
                        uri = media.uri,
                        domain = media.domain,
                        title = media.title,
                        description = media.description,
                        thumbUrl = media.thumbUrl,
                        // Null onTap mirrors the plain-record QuotedEmbedSlot's
                        // External branch: the host PostCardQuotedPost's outer
                        // onTap owns the whole quoted region's click target.
                        onTap = null,
                        standardSite = media.standardSite,
                    )
                    true
                }
                is QuotedEmbedUi.Gif -> {
                    PostCardGifEmbed(gifUrl = media.gifUrl, aspectRatio = media.aspectRatio, alt = media.alt)
                    true
                }
                is QuotedEmbedUi.Video ->
                    if (quotedVideoEmbedSlot != null) {
                        quotedVideoEmbedSlot(media)
                        true
                    } else {
                        false
                    }
            }
        if (mediaRendered) Spacer(Modifier.height(8.dp))
        QuotedThreadChip()
    }
}

/**
 * Recursion-bounded placeholder rendered when a quoted post itself
 * quotes another post (one-level bound). Mirrors
 * [PostCardRecordUnavailable]'s surface treatment with different
 * copy ("View thread") to signal "there's more behind this — open
 * the parent quoted post to see the chain."
 */
@Composable
private fun QuotedThreadChip(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.postcard_quoted_post_view_thread),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            modifier
                .clip(CHIP_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private val QUOTED_CARD_SHAPE = RoundedCornerShape(12.dp)
private val CHIP_SHAPE = RoundedCornerShape(8.dp)

// ---------- Previews ----------

private val PREVIEW_CREATED_AT: Instant = Instant.parse("2026-04-26T10:00:00Z")

private val PREVIEW_AUTHOR: AuthorUi =
    AuthorUi(
        did = "did:plc:preview",
        handle = "preview.bsky.social",
        displayName = "Preview Author",
        avatarUrl = null,
    )

private val PREVIEW_TEXT: String =
    "This is a preview of a quoted post. It carries non-trivial body " +
        "copy so the layout's full-text rendering (no maxLines cap) " +
        "exercises wrap behavior at the typical post width."

private fun previewQuoted(embed: QuotedEmbedUi): QuotedPostUi =
    QuotedPostUi(
        uri = "at://did:plc:preview/app.bsky.feed.post/q",
        cid = "bafyreifakecid000000000000000000000000000000000",
        author = PREVIEW_AUTHOR,
        createdAt = PREVIEW_CREATED_AT,
        text = PREVIEW_TEXT,
        facets = persistentListOf(),
        embed = embed,
    )

@Preview(name = "QuotedPost — text only", showBackground = true)
@Preview(
    name = "QuotedPost — text only — dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PostCardQuotedPostTextOnlyPreview() {
    NubecitaTheme {
        PostCardQuotedPost(quotedPost = previewQuoted(QuotedEmbedUi.Empty))
    }
}

@Preview(name = "QuotedPost — with image", showBackground = true)
@Composable
private fun PostCardQuotedPostWithImagePreview() {
    NubecitaTheme {
        PostCardQuotedPost(
            quotedPost =
                previewQuoted(
                    QuotedEmbedUi.Images(
                        items =
                            persistentListOf(
                                ImageUi(
                                    fullsizeUrl = "https://example.com/preview.jpg",
                                    thumbUrl = "https://example.com/preview.jpg",
                                    altText = null,
                                    aspectRatio = 16f / 9f,
                                ),
                            ),
                    ),
                ),
        )
    }
}

@Preview(name = "QuotedPost — with external", showBackground = true)
@Composable
private fun PostCardQuotedPostWithExternalPreview() {
    NubecitaTheme {
        PostCardQuotedPost(
            quotedPost =
                previewQuoted(
                    QuotedEmbedUi.External(
                        uri = "https://www.theverge.com/article",
                        domain = "theverge.com",
                        title = "Headline goes here",
                        description = "Short description.",
                        thumbUrl = null,
                    ),
                ),
        )
    }
}

@Preview(name = "QuotedPost — view thread (recursion-bound)", showBackground = true)
@Composable
private fun PostCardQuotedPostViewThreadPreview() {
    NubecitaTheme {
        PostCardQuotedPost(quotedPost = previewQuoted(QuotedEmbedUi.QuotedThreadChip))
    }
}

@Preview(name = "QuotedPost — unsupported inner embed", showBackground = true)
@Composable
private fun PostCardQuotedPostUnsupportedPreview() {
    NubecitaTheme {
        PostCardQuotedPost(
            quotedPost = previewQuoted(QuotedEmbedUi.Unsupported(typeUri = "app.bsky.embed.recordWithMedia")),
        )
    }
}

@Preview(name = "QuotedPost — recordWithMedia images", showBackground = true)
@Composable
private fun PostCardQuotedPostRecordWithMediaImagesPreview() {
    NubecitaTheme {
        PostCardQuotedPost(
            quotedPost =
                previewQuoted(
                    QuotedEmbedUi.RecordWithMedia(
                        media =
                            QuotedEmbedUi.Images(
                                items =
                                    persistentListOf(
                                        ImageUi(
                                            fullsizeUrl = "https://example.com/preview.jpg",
                                            thumbUrl = "https://example.com/preview.jpg",
                                            altText = null,
                                            aspectRatio = 16f / 9f,
                                        ),
                                    ),
                            ),
                    ),
                ),
        )
    }
}

@Preview(name = "QuotedPost — recordWithMedia external", showBackground = true)
@Composable
private fun PostCardQuotedPostRecordWithMediaExternalPreview() {
    NubecitaTheme {
        PostCardQuotedPost(
            quotedPost =
                previewQuoted(
                    QuotedEmbedUi.RecordWithMedia(
                        media =
                            QuotedEmbedUi.External(
                                uri = "https://www.theverge.com/article",
                                domain = "theverge.com",
                                title = "Headline goes here",
                                description = "Short description.",
                                thumbUrl = null,
                            ),
                    ),
                ),
        )
    }
}
