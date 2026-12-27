package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview

/**
 * The card of an embedded record that is not a post: a feed, a list, a starter
 * pack or a labeler.
 *
 * Shows the record's picture, its name, what it is and who made it, and up to two
 * lines of description. The picture and the description are left out when the
 * record has none. `surfaceContainerLow` is the recessed-inset role inside a post
 * card, as for [PostCardQuotedPost] and [PostCardExternalEmbed].
 *
 * The whole card is one tap target. With a null [onTap] it has none, so the
 * gesture falls through to the post around it.
 */
@Composable
public fun PostCardRecordCard(
    card: EmbedUi.RecordCard,
    onTap: ((EmbedUi.RecordCard) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = CARD_SHAPE,
        modifier =
            modifier
                .fillMaxWidth()
                // Clipped before the clickable, so the ripple keeps the corners.
                .clip(CARD_SHAPE)
                .then(
                    if (onTap == null) {
                        Modifier
                    } else {
                        Modifier
                            .keyboardFocusRing(CARD_SHAPE, MaterialTheme.colorScheme.primary)
                            .clickable { onTap(card) }
                    },
                ),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (card.avatarUrl != null) {
                NubecitaAsyncImage(
                    model = card.avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp).clip(PICTURE_SHAPE),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(card.kind.bylineRes(), card.creatorHandle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                card.description?.let { description ->
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@StringRes
private fun EmbedUi.RecordCard.Kind.bylineRes(): Int =
    when (this) {
        EmbedUi.RecordCard.Kind.Feed -> R.string.postcard_record_feed_by
        EmbedUi.RecordCard.Kind.List -> R.string.postcard_record_list_by
        EmbedUi.RecordCard.Kind.ModerationList -> R.string.postcard_record_moderation_list_by
        EmbedUi.RecordCard.Kind.StarterPack -> R.string.postcard_record_starter_pack_by
        EmbedUi.RecordCard.Kind.Labeler -> R.string.postcard_record_labeler_by
    }

private val CARD_SHAPE = RoundedCornerShape(12.dp)
private val PICTURE_SHAPE = RoundedCornerShape(8.dp)

@Preview(name = "RecordCard — moderation list", showBackground = true)
@Preview(name = "RecordCard — moderation list — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardRecordCardListPreview() {
    PostCardRecordCard(
        card =
            EmbedUi.RecordCard(
                uri = "at://did:plc:preview/app.bsky.graph.list/1",
                kind = EmbedUi.RecordCard.Kind.ModerationList,
                title = "Spam and reply bots",
                creatorHandle = "preview.bsky.social",
                description = "Accounts that answer every post with the same link. Updated weekly.",
                avatarUrl = "https://example.com/list.jpg",
            ),
        onTap = {},
    )
}

@Preview(name = "RecordCard — starter pack, no picture", showBackground = true)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun PostCardRecordCardStarterPackPreview() {
    PostCardRecordCard(
        card =
            EmbedUi.RecordCard(
                uri = "at://did:plc:preview/app.bsky.graph.starterpack/1",
                kind = EmbedUi.RecordCard.Kind.StarterPack,
                title = "Android developers",
                creatorHandle = "preview.bsky.social",
            ),
        onTap = {},
    )
}
