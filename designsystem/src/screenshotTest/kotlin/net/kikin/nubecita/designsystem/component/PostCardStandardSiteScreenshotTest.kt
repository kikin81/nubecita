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
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import kotlin.time.Instant

/**
 * Screenshot baselines for the standard.site cards in [PostCardExternalEmbed]: an
 * article with everything and with almost nothing, one on another host than its
 * publication, a publication on its own, text longer than its lines, a line too
 * narrow for the subscriber count, and an article in a quoted post.
 *
 * Every date is in 2024. The year shows only when it is not the current one, so a
 * date in the year of the run would change these images on New Year's Day.
 */

private val PUBLISHED = Instant.parse("2024-12-21T12:00:00Z")

private val PUBLICATION =
    PublicationUi(
        uri = "https://fieldnotes.example",
        domain = "fieldnotes.example",
        name = "Field Notes",
        iconUrl = "https://example.com/icon.jpg",
        subscriberCount = 630,
    )

private val ARTICLE = StandardSiteUi.Article(PUBLISHED, readingMinutes = 5, publication = PUBLICATION)

private const val SUMMARY = "What a year of doing less taught me about soil, patience and leaving the leaves where they fall, mostly."

@Composable
private fun Card(
    standardSite: StandardSiteUi,
    title: String = "A slow garden is still a garden",
    description: String = "",
    domain: String = PUBLICATION.domain,
    thumbUrl: String? = null,
) {
    PostCardExternalEmbed(
        uri = "https://$domain/slow",
        domain = domain,
        title = title,
        description = description,
        thumbUrl = thumbUrl,
        onTap = {},
        standardSite = standardSite,
    )
}

@Composable
private fun Cards(content: @Composable () -> Unit) {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        }
    }
}

@PreviewTest
@Preview(name = "article-light", showBackground = true)
@Preview(name = "article-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StandardSiteArticleScreenshot() {
    Cards { Card(ARTICLE, description = SUMMARY, thumbUrl = "https://example.com/cover.jpg") }
}

/** Fewer details, another host, a publication on its own, and no publication at all. */
@PreviewTest
@Preview(name = "variants-light", showBackground = true)
@Preview(name = "variants-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "variants-large-font", showBackground = true, fontScale = 2f)
@Preview(name = "variants-es", showBackground = true, locale = "b+es+419")
@Composable
private fun StandardSiteVariantsScreenshot() {
    Cards {
        Card(ARTICLE.copy(readingMinutes = null, publication = PUBLICATION.copy(iconUrl = null, subscriberCount = null)))
        Card(ARTICLE, domain = "elsewhere.example")
        Card(StandardSiteUi.Publication(PUBLICATION), description = SUMMARY)
        Card(ARTICLE.copy(publication = null))
    }
}

/** Names and addresses longer than a line, then a line with no room for the count. */
@PreviewTest
@Preview(name = "long-text-light", showBackground = true)
@Preview(name = "long-text-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "long-text-narrow", showBackground = true, widthDp = 260)
@Composable
private fun StandardSiteLongTextScreenshot() {
    Cards {
        Card(
            ARTICLE.copy(
                publication =
                    PUBLICATION.copy(
                        domain = "the-long-way-round.letters.fieldnotes.example",
                        name = "Field Notes From a Small Plot at the Edge of a Large Town",
                        subscriberCount = 1_234_567,
                    ),
            ),
            title = "Everything I got wrong about compost, in the order I got it wrong, with pictures and some regret",
        )
        Card(ARTICLE)
        Card(ARTICLE.copy(publication = PUBLICATION.copy(name = PUBLICATION.domain)))
    }
}

@PreviewTest
@Preview(name = "quoted-light", showBackground = true)
@Preview(name = "quoted-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StandardSiteInAQuotedPostScreenshot() {
    Cards {
        PostCardQuotedPost(
            quotedPost =
                QuotedPostUi(
                    uri = "at://did:plc:fixed/app.bsky.feed.post/1",
                    cid = "bafyreifakecid000000000000000000000000000000000",
                    author = AuthorUi(did = "did:plc:fixed", handle = "wren.example", displayName = "Wren Okafor", avatarUrl = null),
                    createdAt = PUBLISHED,
                    text = "New post is up.",
                    facets = persistentListOf(),
                    embed =
                        QuotedEmbedUi.External(
                            uri = "https://fieldnotes.example/slow",
                            domain = "fieldnotes.example",
                            title = "A slow garden is still a garden",
                            description = SUMMARY,
                            thumbUrl = null,
                            standardSite = ARTICLE,
                        ),
                ),
        )
    }
}
