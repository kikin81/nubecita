package net.kikin.nubecita.data.models

import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

internal class StandardSiteUiTest {
    private val before =
        PublicationUi(
            uri = "https://fieldnotes.example",
            domain = "fieldnotes.example",
            name = "Field Notes",
            iconUrl = null,
            subscriberCount = 630,
            subscription = SubscriptionUi(publicationUri = "at://did:plc:a/site.standard.publication/1", isSubscribed = false),
        )
    private val after = before.copy(subscriberCount = 631, subscription = before.subscription?.copy(isSubscribed = true))

    private val article = StandardSiteUi.Article(publishedAt = null, readingMinutes = 5, publication = before)
    private val quotedPost = EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound)

    @Test
    fun `an article keeps its own details when its publication is replaced`() {
        val updated = link(article).withPublication(after)

        assertEquals(link(article.copy(publication = after)), updated)
        assertEquals(after, updated.publication)
    }

    @Test
    fun `a publication shared on its own is replaced`() {
        val updated = link(StandardSiteUi.Publication(before)).withPublication(after)

        assertEquals(link(StandardSiteUi.Publication(after)), updated)
        assertEquals(after, updated.publication)
    }

    @Test
    fun `a link beside a quoted post is replaced and the quoted post stays`() {
        val embed = EmbedUi.RecordWithMedia(record = quotedPost, media = link(article))
        assertEquals(before, embed.publication)

        val updated = embed.withPublication(after)

        assertEquals(EmbedUi.RecordWithMedia(record = quotedPost, media = link(article.copy(publication = after))), updated)
        assertEquals(after, updated.publication)
    }

    @Test
    fun `an embed without a publication is left alone`() {
        val embeds =
            listOf(
                EmbedUi.Empty,
                link(standardSite = null),
                link(article.copy(publication = null)),
                EmbedUi.RecordWithMedia(record = quotedPost, media = EmbedUi.Images(items = persistentListOf())),
            )

        embeds.forEach { embed ->
            assertNull(embed.publication)
            assertSame(embed, embed.withPublication(after))
        }
    }

    @Test
    fun `an article's card opens the article, or the publication at its foot`() {
        val card = link(article)

        listOf(card, EmbedUi.RecordWithMedia(record = quotedPost, media = card)).forEach { embed ->
            assertEquals(LinkCardTarget.Article, embed.linkCardTarget(card.uri))
            assertEquals(LinkCardTarget.Publication, embed.linkCardTarget(before.uri))
        }
        assertEquals(LinkCardTarget.Article, link(article.copy(publication = null)).linkCardTarget(card.uri))
    }

    @Test
    fun `a publication's own card opens the publication`() {
        assertEquals(LinkCardTarget.Publication, link(StandardSiteUi.Publication(before)).linkCardTarget(before.uri))
    }

    @Test
    fun `any other card opens a link`() {
        val card = link(standardSite = null)

        assertEquals(LinkCardTarget.Link, card.linkCardTarget(card.uri))
    }

    private fun link(standardSite: StandardSiteUi?): EmbedUi.External =
        EmbedUi.External(
            uri = "https://fieldnotes.example/slow-garden",
            domain = "fieldnotes.example",
            title = "A slow garden is still a garden",
            description = "",
            thumbUrl = null,
            standardSite = standardSite,
        )
}
