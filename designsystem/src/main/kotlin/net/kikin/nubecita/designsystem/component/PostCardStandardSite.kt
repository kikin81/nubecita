package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.common.text.rememberCompactCount
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview
import kotlin.time.Instant

/**
 * The card of a shared standard.site article: today's link card, its date and
 * reading time, and a row for the publication it appeared in.
 *
 * The article and the publication are two links, so the card itself is not one.
 * The link's own address is left out when the publication row already shows it,
 * and kept when they differ, so the card never hides where a link goes.
 */
@Composable
internal fun PostCardArticle(
    article: StandardSiteUi.Article,
    uri: String,
    domain: String,
    title: String,
    description: String,
    thumbUrl: String?,
    onTap: ((uri: String) -> Unit)?,
    modifier: Modifier = Modifier,
    cover: MediaCover? = null,
) {
    val publication = article.publication
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = LINK_CARD_SHAPE,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            LinkCardContent(
                title = title,
                description = description,
                thumbUrl = thumbUrl,
                cover = cover,
                domain = domain.takeUnless { it.equals(publication?.domain, ignoreCase = true) },
                details = articleDetails(article),
                modifier =
                    Modifier.fillMaxWidth().then(
                        if (onTap == null) {
                            Modifier
                        } else {
                            Modifier.cardLink(if (publication == null) LINK_CARD_SHAPE else TOP_SHAPE) { onTap(uri) }
                        },
                    ),
            )
            if (publication != null) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                PublicationRow(
                    publication = publication,
                    iconSize = 32.dp,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(publication.linkModifier(BOTTOM_SHAPE, onTap))
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/** The card of a publication shared on its own. The whole card opens it. */
@Composable
internal fun PostCardPublication(
    publication: PublicationUi,
    description: String,
    onTap: ((uri: String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = LINK_CARD_SHAPE,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(publication.linkModifier(LINK_CARD_SHAPE, onTap))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PublicationRow(publication = publication, iconSize = 40.dp)
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PublicationRow(
    publication: PublicationUi,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PublicationIcon(publication, Modifier.size(iconSize).clip(ICON_SHAPE))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = publication.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AddressAndSubscribers(
                // A publication without a name goes by its address, which is not worth saying twice.
                address = publication.domain.takeUnless { it == publication.name },
                subscriberCount = publication.subscriberCount,
            )
        }
    }
}

/**
 * The address and the subscriber count on one line. They are two texts in a flow of
 * a single line, so a count that does not fit beside the address moves to a second
 * line that is never drawn: it goes whole, separator included, and is never cut
 * short. Only an address too long on its own ends in an ellipsis.
 */
@Composable
private fun AddressAndSubscribers(
    address: String?,
    subscriberCount: Long?,
) {
    val subscribers =
        subscriberCount?.let { count ->
            pluralStringResource(
                R.plurals.postcard_publication_subscribers,
                count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                rememberCompactCount(count),
            )
        }
    FlowRow(maxLines = 1) {
        listOfNotNull(address, subscribers?.let { if (address == null) it else SEPARATOR + it }).forEach { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PublicationIcon(
    publication: PublicationUi,
    modifier: Modifier = Modifier,
) {
    if (publication.iconUrl != null) {
        NubecitaAsyncImage(model = publication.iconUrl, contentDescription = null, modifier = modifier)
    } else {
        Box(
            // The letter stands in for a picture; the name beside it is what gets read out.
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            publication.name.firstOrNull { it.isLetterOrDigit() }?.let { initial ->
                Text(
                    text = initial.uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "Dec 21 · 5 min read", or whichever half is known. */
@Composable
private fun articleDetails(article: StandardSiteUi.Article): String? =
    listOfNotNull(
        article.publishedAt?.let { rememberPublishedDate(it) },
        article.readingMinutes?.let { stringResource(R.string.postcard_article_reading_time, it) },
    ).joinToString(SEPARATOR).ifEmpty { null }

/** Makes this the publication's link, unless its address could not open in a browser. */
@Composable
private fun PublicationUi.linkModifier(
    shape: Shape,
    onTap: ((uri: String) -> Unit)?,
): Modifier =
    if (onTap == null || !isWebLink) {
        Modifier
    } else {
        Modifier.cardLink(shape, stringResource(R.string.postcard_publication_open)) { onTap(uri) }
    }

@Composable
private fun Modifier.cardLink(
    shape: Shape,
    label: String? = null,
    onClick: () -> Unit,
): Modifier = keyboardFocusRing(shape, MaterialTheme.colorScheme.primary).clickable(onClickLabel = label, onClick = onClick)

private const val SEPARATOR = " · "
private val TOP_SHAPE = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val BOTTOM_SHAPE = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
private val ICON_SHAPE = RoundedCornerShape(8.dp)

private val PREVIEW_PUBLICATION =
    PublicationUi(
        uri = "https://fieldnotes.example",
        domain = "fieldnotes.example",
        name = "Field Notes",
        iconUrl = null,
        subscriberCount = 630,
    )

@Preview(name = "Article", showBackground = true)
@Preview(name = "Article — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardArticlePreview() {
    PostCardArticle(
        article = StandardSiteUi.Article(Instant.parse("2024-12-21T12:00:00Z"), 5, PREVIEW_PUBLICATION),
        uri = "https://fieldnotes.example/slow",
        domain = "fieldnotes.example",
        title = "A slow garden is still a garden",
        description = "What a year of doing less taught me about soil, patience and leaving the leaves where they fall.",
        thumbUrl = "https://example.com/cover.jpg",
        onTap = {},
    )
}

@Preview(name = "Publication", showBackground = true)
@Preview(name = "Publication — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardPublicationPreview() {
    PostCardPublication(
        publication = PREVIEW_PUBLICATION,
        description = "Letters from a small plot, once a fortnight. Gardening, weather and the occasional recipe.",
        onTap = {},
    )
}
