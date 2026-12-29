package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName

/**
 * Renders a Bluesky `app.bsky.embed.external` link card natively in Compose.
 *
 * The whole `Surface` is a single tap target — taps anywhere open the URI
 * via the host-supplied [onTap] callback (typically a `CustomTabsIntent`
 * launcher provided by the screen).
 *
 * Layout:
 * - Optional thumbnail at 1.91:1 (OG-image standard) using [ContentScale.Crop],
 *   clipped to the card's top corners. When [thumbUrl] is null the section
 *   is omitted entirely (text-only card; no placeholder, no gradient).
 * - Title (titleMedium), description (bodyMedium) — each capped at 2 lines
 *   with ellipsis. Empty strings are skipped (no empty `Text` row).
 * - Domain footer: globe icon + [domain] (precomputed at mapping time so
 *   no `Uri.parse` runs per recomposition during scroll).
 *
 * [onTap] is nullable. A non-null lambda makes the whole surface a tap
 * target via `Modifier.clickable` (with the standard ripple). A `null`
 * lambda omits the clickable entirely — the surface paints with no tap
 * affordance and no ripple feedback. Quoted-post slot in
 * `PostCardQuotedPost` passes null; the in-feed parent path passes the
 * `PostCallbacks.onExternalEmbedTap` lambda which the host wires to a
 * `CustomTabsIntent` launcher.
 *
 * [standardSite] is the article or publication behind the link, when there is one:
 * see [PostCardArticle] and [PostCardPublication]. Without it the card is the plain
 * one described above. [onSubscribe] toggles the reader's subscription to that
 * publication; null leaves its button out.
 */
@Composable
fun PostCardExternalEmbed(
    uri: String,
    domain: String,
    title: String,
    description: String,
    thumbUrl: String?,
    onTap: ((uri: String) -> Unit)?,
    modifier: Modifier = Modifier,
    cover: MediaCover? = null,
    standardSite: StandardSiteUi? = null,
    onSubscribe: (() -> Unit)? = null,
) {
    when (standardSite) {
        is StandardSiteUi.Article ->
            PostCardArticle(
                article = standardSite,
                uri = uri,
                domain = domain,
                title = title,
                description = description,
                thumbUrl = thumbUrl,
                onTap = onTap,
                modifier = modifier,
                cover = cover,
                onSubscribe = onSubscribe,
            )
        is StandardSiteUi.Publication ->
            PostCardPublication(
                publication = standardSite.publication,
                description = description,
                thumbUrl = thumbUrl,
                onTap = onTap,
                modifier = modifier,
                cover = cover,
                onSubscribe = onSubscribe,
            )
        null ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = LINK_CARD_SHAPE,
                modifier =
                    if (onTap == null) {
                        modifier.fillMaxWidth()
                    } else {
                        modifier.fillMaxWidth().clickable { onTap(uri) }
                    },
            ) {
                LinkCardContent(title = title, description = description, thumbUrl = thumbUrl, cover = cover, domain = domain)
            }
    }
}

/**
 * What every link card shows: the picture, the title, the description, then
 * [details] (an article's date and reading time) and the globe with [domain].
 * A null [details] or [domain] leaves its line out.
 */
@Composable
internal fun LinkCardContent(
    title: String,
    description: String,
    thumbUrl: String?,
    cover: MediaCover?,
    domain: String?,
    modifier: Modifier = Modifier,
    details: String? = null,
) {
    Column(modifier = modifier) {
        LinkCardPicture(thumbUrl, cover)
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (title.isNotBlank()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (details != null) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (domain != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    NubecitaIcon(
                        name = NubecitaIconName.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        opticalSize = 16.dp,
                    )
                    Text(
                        text = domain,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The picture across the top of a link card, or nothing without a [thumbUrl]. It is the
 * card's only media, so [cover] hides just the picture and the text below stays visible.
 */
@Composable
internal fun LinkCardPicture(
    thumbUrl: String?,
    cover: MediaCover?,
) {
    if (thumbUrl == null) return
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(THUMB_ASPECT)
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
    ) {
        NubecitaAsyncImage(
            model = if (cover != null) null else thumbUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        if (cover != null) {
            MediaContentWarningCover(cover, Modifier.matchParentSize())
        }
    }
}

internal val LINK_CARD_SHAPE = RoundedCornerShape(16.dp)
private const val THUMB_ASPECT: Float = 1.91f

@Preview(name = "External embed — with thumb", showBackground = true)
@Composable
private fun PostCardExternalEmbedWithThumbPreview() {
    NubecitaTheme {
        PostCardExternalEmbed(
            uri = PREVIEW_URI,
            domain = PREVIEW_DOMAIN,
            title = PREVIEW_TITLE,
            description = PREVIEW_DESCRIPTION,
            thumbUrl = PREVIEW_THUMB,
            onTap = {},
        )
    }
}

@Preview(name = "External embed — no thumb", showBackground = true)
@Composable
private fun PostCardExternalEmbedNoThumbPreview() {
    NubecitaTheme {
        PostCardExternalEmbed(
            uri = PREVIEW_URI,
            domain = PREVIEW_DOMAIN,
            title = PREVIEW_TITLE,
            description = PREVIEW_DESCRIPTION,
            thumbUrl = null,
            onTap = {},
        )
    }
}

private const val PREVIEW_URI: String = "https://www.theverge.com/tech/elon-altman-court-battle"
private const val PREVIEW_DOMAIN: String = "theverge.com"
private const val PREVIEW_TITLE: String = "Elon Musk and Sam Altman's court battle over the future of OpenAI"
private const val PREVIEW_DESCRIPTION: String = "The billionaire battle goes to court."
private const val PREVIEW_THUMB: String = "https://example.com/preview-external-thumb.jpg"
