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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.text.rememberCompactCount
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview
import kotlin.time.Instant

/**
 * The card of a shared standard.site article: today's link card, its date and
 * reading time, and a row for the publication it appeared in.
 *
 * The article and the publication are two links, so the card itself is not one.
 * [onSubscribe] adds the publication's Subscribe button.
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
    onSubscribe: (() -> Unit)? = null,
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
                    onSubscribe = onSubscribe,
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

/**
 * The card of a publication shared on its own: its cover, who it is, what it is about,
 * and who reads it beside the Subscribe button. The whole card opens it.
 */
@Composable
internal fun PostCardPublication(
    publication: PublicationUi,
    description: String,
    thumbUrl: String?,
    onTap: ((uri: String) -> Unit)?,
    modifier: Modifier = Modifier,
    cover: MediaCover? = null,
    onSubscribe: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = LINK_CARD_SHAPE,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().then(publication.linkModifier(LINK_CARD_SHAPE, onTap))) {
            LinkCardPicture(thumbUrl, cover)
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PublicationIdentity(
                    publication = publication,
                    iconSize = 48.dp,
                    nameStyle = MaterialTheme.typography.titleMedium,
                    nameMaxLines = 2,
                    detail = publication.platform,
                )
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PublicationReaders(publication, onSubscribe)
            }
        }
    }
}

/** The subscribers and the Subscribe button, on one line when they fit. Nothing when there is neither. */
@Composable
private fun PublicationReaders(
    publication: PublicationUi,
    onSubscribe: (() -> Unit)?,
) {
    val subscribers = subscribersText(publication.subscriberCount)
    val subscription = publication.subscription.takeIf { onSubscribe != null }
    if (subscribers == null && subscription == null) return
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (subscribers != null) {
            Row(
                modifier = Modifier.padding(end = ROW_GAP),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (publication.subscribers.isNotEmpty()) {
                    AvatarGroup(
                        members = publication.subscribers,
                        contentDescription = null,
                        // Pictures of some of the people the count beside them covers. Without
                        // this a screen reader would spell out the initials of those with none.
                        modifier = Modifier.clearAndSetSemantics {},
                        avatarSize = SUBSCRIBER_SIZE,
                        ringColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        // Sized in dp: the picture doesn't grow with the reader's text size, so its letter can't.
                        initialTextStyle = MaterialTheme.typography.labelSmall.copy(fontSize = with(LocalDensity.current) { 11.dp.toSp() }),
                    )
                }
                Text(
                    text = subscribers,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onSubscribe != null && subscription != null) {
            SubscribeButton(publication.name, subscription.isSubscribed, onSubscribe)
        }
    }
}

/** An article's publication, with its button when [onSubscribe] is wired and the reader's subscription is known. */
@Composable
private fun PublicationRow(
    publication: PublicationUi,
    iconSize: Dp,
    onSubscribe: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val subscription = publication.subscription
    val identity: @Composable (Modifier) -> Unit = {
        PublicationIdentity(
            publication = publication,
            iconSize = iconSize,
            nameStyle = MaterialTheme.typography.titleSmall,
            nameMaxLines = 1,
            detail = subscribersText(publication.subscriberCount),
            modifier = it,
        )
    }
    if (onSubscribe == null || subscription == null) {
        identity(modifier)
    } else {
        // Measured in the name's own text size: Android scales large sp values far less than
        // small ones, so a width in sp would hardly grow with the reader's font size.
        val minNameWidth =
            with(LocalDensity.current) {
                MaterialTheme.typography.titleSmall.fontSize
                    .toDp()
            } * MIN_NAME_EMS
        BesideOrBelow(
            minMainWidth = iconSize + ROW_GAP + minNameWidth,
            gap = ROW_GAP,
            modifier = modifier,
            main = { identity(Modifier) },
            action = { SubscribeButton(publication.name, subscription.isSubscribed, onSubscribe) },
        )
    }
}

/**
 * [main] with [action] after it on the same line, or on a line of its own when that
 * would leave [main] less than [minMainWidth].
 */
@Composable
private fun BesideOrBelow(
    minMainWidth: Dp,
    gap: Dp,
    main: @Composable () -> Unit,
    action: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(main, action), modifier = modifier) { (mainSlot, actionSlot), constraints ->
        val button = actionSlot.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val besideWidth = constraints.maxWidth - button.width - gap.roundToPx()
        val fits = besideWidth >= minMainWidth.roundToPx()
        val text = mainSlot.first().measure(Constraints.fixedWidth(if (fits) besideWidth else constraints.maxWidth))
        val height = (if (fits) maxOf(text.height, button.height) else text.height + STACKED_GAP.roundToPx() + button.height).coerceAtLeast(constraints.minHeight)
        layout(constraints.maxWidth, height) {
            if (fits) {
                text.placeRelative(0, (height - text.height) / 2)
                button.placeRelative(constraints.maxWidth - button.width, (height - button.height) / 2)
            } else {
                text.placeRelative(0, 0)
                button.placeRelative(0, height - button.height)
            }
        }
    }
}

@Composable
private fun SubscribeButton(
    publicationName: String,
    isSubscribed: Boolean,
    onClick: () -> Unit,
) {
    // A click label, as on Follow: the button's own text doesn't say which publication.
    val clickLabel =
        stringResource(
            if (isSubscribed) R.string.postcard_publication_unsubscribe_label else R.string.postcard_publication_subscribe_label,
            publicationName,
        )
    val semantics = Modifier.semantics { onClick(label = clickLabel, action = null) }
    if (isSubscribed) {
        OutlinedButton(onClick = onClick, modifier = semantics) {
            Text(stringResource(R.string.postcard_publication_subscribed), maxLines = 1)
        }
    } else {
        Button(onClick = onClick, modifier = semantics) {
            Text(stringResource(R.string.postcard_publication_subscribe), maxLines = 1)
        }
    }
}

/** The icon and name, over the address and [detail]. */
@Composable
private fun PublicationIdentity(
    publication: PublicationUi,
    iconSize: Dp,
    nameStyle: TextStyle,
    nameMaxLines: Int,
    detail: String?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ROW_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PublicationIcon(publication, Modifier.size(iconSize).clip(ICON_SHAPE))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = publication.name,
                style = nameStyle,
                maxLines = nameMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
            AddressAndDetail(
                // A publication without a name goes by its address, which is not worth saying twice.
                address = publication.domain.takeUnless { it == publication.name },
                detail = detail,
            )
        }
    }
}

/**
 * The address and [detail] on one line. They are two texts in a flow of
 * a single line, so a detail that does not fit beside the address moves to a second
 * line that is never drawn: it goes whole, separator included, and is never cut
 * short. Only an address too long on its own ends in an ellipsis.
 */
@Composable
private fun AddressAndDetail(
    address: String?,
    detail: String?,
) {
    FlowRow(maxLines = 1) {
        listOfNotNull(address, detail?.let { if (address == null) it else SEPARATOR + it }).forEach { text ->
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

/** "630 subscribers", or null when the count is unknown. */
@Composable
private fun subscribersText(count: Long?): String? =
    count?.let {
        pluralStringResource(
            R.plurals.postcard_publication_subscribers,
            it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            rememberCompactCount(it),
        )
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
private val ROW_GAP = 12.dp
private val SUBSCRIBER_SIZE = 24.dp

/** Room for a short name beside the button, in multiples of its font size. */
private const val MIN_NAME_EMS = 7
private val STACKED_GAP = 4.dp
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
        subscription = SubscriptionUi("at://did:plc:fixed/site.standard.publication/1", isSubscribed = false),
        subscribers =
            persistentListOf(
                AuthorUi(did = "did:plc:wren", handle = "wren.example", displayName = "Wren Okafor", avatarUrl = null),
                AuthorUi(did = "did:plc:ilse", handle = "ilse.example", displayName = "Ilse Marin", avatarUrl = null),
                AuthorUi(did = "did:plc:tomas", handle = "tomas.example", displayName = "Tomas Reyes", avatarUrl = null),
            ),
        platform = "Leaflet",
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
        onSubscribe = {},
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
        thumbUrl = "https://example.com/cover.jpg",
        onTap = {},
        onSubscribe = {},
    )
}
