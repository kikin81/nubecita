package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.EmbedUi.RecordCard.Kind
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.designsystem.NubecitaTheme

/**
 * Screenshot baselines for [PostCardRecordCard]: every kind's byline, with and
 * without a picture and a description, text longer than its lines, and the card
 * under a post's own picture.
 */

private const val HANDLE = "creator.bsky.social"
private const val PICTURE = "https://example.com/picture.jpg"

private val CARDS =
    listOf(
        EmbedUi.RecordCard(
            uri = "at://did:plc:fixed/app.bsky.graph.list/1",
            kind = Kind.ModerationList,
            title = "Reply bots",
            creatorHandle = HANDLE,
            description = "Accounts that answer every post with the same link. Updated weekly, with appeals handled in my replies.",
            avatarUrl = PICTURE,
        ),
        EmbedUi.RecordCard(
            uri = "at://did:plc:fixed/app.bsky.graph.list/2",
            kind = Kind.List,
            title = "Friends",
            creatorHandle = HANDLE,
        ),
        EmbedUi.RecordCard(
            uri = "at://did:plc:fixed/app.bsky.feed.generator/1",
            kind = Kind.Feed,
            title = "A feed whose name is long enough to need a second line and then some more after that",
            creatorHandle = "a-rather-long-handle-that-does-not-fit.creators.example.com",
            avatarUrl = PICTURE,
        ),
        EmbedUi.RecordCard(
            uri = "at://did:plc:fixed/app.bsky.graph.starterpack/1",
            kind = Kind.StarterPack,
            title = "Home cooks worth following",
            creatorHandle = HANDLE,
            description = "Bread, stews and the odd disaster.",
        ),
        EmbedUi.RecordCard(
            uri = "at://did:plc:fixed/app.bsky.labeler.service/self",
            kind = Kind.Labeler,
            title = "Spoiler labels",
            creatorHandle = HANDLE,
            description = "Marks posts that give away an ending.",
            avatarUrl = PICTURE,
        ),
    )

@PreviewTest
@Preview(name = "kinds-light", showBackground = true)
@Preview(name = "kinds-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "kinds-large-font", showBackground = true, fontScale = 2f)
@Composable
private fun PostCardRecordCardKindsScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CARDS.forEach { card -> PostCardRecordCard(card = card, onTap = {}) }
            }
        }
    }
}

@PreviewTest
@Preview(name = "with-images-light", showBackground = true)
@Preview(name = "with-images-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardRecordCardWithImagesScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            PostCardRecordWithMediaEmbed(
                record = CARDS.first(),
                media =
                    EmbedUi.Images(
                        items =
                            persistentListOf(
                                ImageUi(fullsizeUrl = PICTURE, thumbUrl = PICTURE, altText = null, aspectRatio = 16f / 9f),
                            ),
                    ),
            )
        }
    }
}
