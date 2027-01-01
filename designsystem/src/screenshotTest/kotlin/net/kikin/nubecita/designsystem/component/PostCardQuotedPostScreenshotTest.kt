package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.time.LocalClock
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Screenshot baselines for [PostCardQuotedPost] covering the four
 * non-video inner-embed shapes (text-only / images / external /
 * thread-chip) across light + dark themes — 8 baselines total. The
 * with-video baseline lands in task 5 alongside the coordinator
 * extension, since it requires the host-supplied
 * `quotedVideoEmbedSlot` lambda.
 *
 * The with-image baseline uses NubecitaAsyncImage's placeholder
 * painter (preview tooling doesn't hit the network), so the
 * baseline verifies card geometry + layout rather than actual
 * image content.
 */

private val FIXED_CREATED_AT: Instant = Instant.parse("2026-04-26T10:00:00Z")

private val FIXED_AUTHOR: AuthorUi =
    AuthorUi(
        did = "did:plc:fixed",
        handle = "acyn.bsky.social",
        displayName = "Acyn",
        avatarUrl = null,
    )

private const val FIXED_TEXT: String =
    "Quoted-post rendering needs to match the official Android client: " +
        "parent layout minus the action row, smaller avatar, full body " +
        "text without truncation, and inline embed dispatch."

private fun fixedQuoted(embed: QuotedEmbedUi): QuotedPostUi =
    QuotedPostUi(
        uri = "at://did:plc:fixed/app.bsky.feed.post/q",
        cid = "bafyreifixedquotedcid000000000000000000000000000",
        author = FIXED_AUTHOR,
        createdAt = FIXED_CREATED_AT,
        text = FIXED_TEXT,
        facets = persistentListOf(),
        embed = embed,
    )

@PreviewTest
@Preview(name = "text-only-light", showBackground = true)
@Preview(name = "text-only-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostTextOnlyScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(quotedPost = fixedQuoted(QuotedEmbedUi.Empty))
    }
}

@PreviewTest
@Preview(name = "with-image-light", showBackground = true)
@Preview(name = "with-image-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostWithImageScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost =
                fixedQuoted(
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

@PreviewTest
@Preview(name = "with-external-light", showBackground = true)
@Preview(name = "with-external-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostWithExternalScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost =
                fixedQuoted(
                    QuotedEmbedUi.External(
                        uri = "https://www.theverge.com/article",
                        domain = "theverge.com",
                        title = "An article headline goes here",
                        description = "Short description copy for the link card.",
                        thumbUrl = null,
                    ),
                ),
        )
    }
}

@PreviewTest
@Preview(name = "view-thread-light", showBackground = true)
@Preview(name = "view-thread-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostViewThreadScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(quotedPost = fixedQuoted(QuotedEmbedUi.QuotedThreadChip))
    }
}

// Guards against Modifier-ordering regressions when onTap is supplied:
// the clickable wraps Surface, NOT the inner Column, so the rendered
// layout must be byte-identical to the text-only baseline (clickable
// adds no draw). If a future refactor wraps the clickable inside the
// Surface's content slot or applies it after .padding(), the captured
// pixels would differ and these baselines would catch it.
@PreviewTest
@Preview(name = "tappable-light", showBackground = true)
@Preview(name = "tappable-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostTappableScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost = fixedQuoted(QuotedEmbedUi.Empty),
            onTap = {},
        )
    }
}

// recordWithMedia inside a quoted post: media leaf on top of a
// "View thread" chip. Two baselines below (images, external); the
// video case is omitted for the same reason as the with-video baseline
// at the top of this file — it requires a host-supplied
// quotedVideoEmbedSlot lambda that lives in :feature:feed:impl.
@PreviewTest
@Preview(name = "record-with-media-images-light", showBackground = true)
@Preview(name = "record-with-media-images-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostRecordWithMediaImagesScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost =
                fixedQuoted(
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

@PreviewTest
@Preview(name = "record-with-media-external-light", showBackground = true)
@Preview(name = "record-with-media-external-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostRecordWithMediaExternalScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost =
                fixedQuoted(
                    QuotedEmbedUi.RecordWithMedia(
                        media =
                            QuotedEmbedUi.External(
                                uri = "https://www.theverge.com/article",
                                domain = "theverge.com",
                                title = "An article headline goes here",
                                description = "Short description copy for the link card.",
                                thumbUrl = null,
                            ),
                    ),
                ),
        )
    }
}

@PreviewTest
@Preview(name = "edited-light", showBackground = true)
@Preview(name = "edited-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardQuotedPostEditedScreenshot() {
    FixtureTheme {
        PostCardQuotedPost(
            quotedPost = fixedQuoted(QuotedEmbedUi.Empty).copy(editedAt = Instant.parse("2026-04-25T12:02:00Z")),
        )
    }
}

/** A fixed "now" in the fixtures' own year, so their dates never gain a year as time passes. */
private val FIXED_CLOCK: Clock =
    object : Clock {
        override fun now(): Instant = Instant.parse("2026-12-15T12:00:00Z")
    }

@Composable
private fun FixtureTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalClock provides FIXED_CLOCK) {
        NubecitaTheme(dynamicColor = false, content = content)
    }
}
