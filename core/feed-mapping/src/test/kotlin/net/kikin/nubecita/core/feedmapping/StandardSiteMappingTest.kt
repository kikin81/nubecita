package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.github.kikin81.atproto.runtime.XrpcClient
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi
import net.kikin.nubecita.data.models.publication
import net.kikin.nubecita.data.models.withPublication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/** What a link card says about a standard.site article or publication, from the wire shape of a post. */
class StandardSiteMappingTest {
    @Test
    fun `an article carries its date, reading time and publication`() {
        val embed = external(article(""""createdAt": "2026-12-21T15:00:00Z", "readingTime": 5, "publisher": $PUBLICATION"""))
        assertEquals(StandardSiteUi.Article(Instant.parse("2026-12-21T15:00:00Z"), 5, FIELD_NOTES), embed.standardSite)
        // The card is still the post's own link, not the article record's.
        assertEquals("https://fieldnotes.example/slow#quote", embed.uri)
        assertEquals("The post's title", embed.title)
        assertEquals("The post's summary", embed.description)
        assertEquals("https://cdn.example/post.jpg", embed.thumbUrl)
    }

    @Test
    fun `an article with nothing but its required fields`() {
        assertEquals(StandardSiteUi.Article(null, null, null), external(article()).standardSite)
    }

    @Test
    fun `zero reading time and zero subscribers are left out`() {
        val publication = PUBLICATION.replace("630", "0")
        val article = external(article(""""readingTime": 0, "publisher": $publication""")).standardSite as StandardSiteUi.Article
        assertNull(article.readingMinutes)
        assertNull(article.publication?.subscriberCount)
    }

    @Test
    fun `a malformed date is left out`() {
        val article = external(article(""""createdAt": "last Tuesday", "readingTime": 5""")).standardSite as StandardSiteUi.Article
        assertNull(article.publishedAt)
        assertEquals(5, article.readingMinutes)
    }

    @Test
    fun `the article's picture is used only when the post has none`() {
        val data = article(""""image": "https://cdn.example/article.jpg"""")
        assertEquals("https://cdn.example/post.jpg", external(data).thumbUrl)
        assertEquals("https://cdn.example/article.jpg", external(data, thumb = null).thumbUrl)
    }

    @Test
    fun `a publication maps to Publication`() {
        assertEquals(StandardSiteUi.Publication(FIELD_NOTES), external(PUBLICATION).standardSite)
    }

    @Test
    fun `a publication's own picture is used only when the post has none`() {
        val data = publicationWith(""""image": "https://cdn.example/publication.jpg"""")
        assertEquals("https://cdn.example/post.jpg", external(data).thumbUrl)
        assertEquals("https://cdn.example/publication.jpg", external(data, thumb = null).thumbUrl)
    }

    @Test
    fun `subscribers the reader follows come first, three at most and nobody twice`() {
        val subscribers = """"subscribers": [${profile("a")}, ${profile("b")}, ${profile("c")}]"""
        val known = """"viewer": {"knownSubscribers": [${profile("c")}, ${profile("d")}]}"""
        assertEquals(listOf("a", "b", "c"), subscribersOf(subscribers))
        assertEquals(listOf("c", "d", "a"), subscribersOf(subscribers, known))
    }

    @Test
    fun `muted and blocked subscribers are left out`() {
        val list = """{"uri": "at://did:plc:me/app.bsky.graph.list/1", "cid": "$CID", "name": "List", "purpose": "app.bsky.graph.defs#modlist"}"""
        val hidden =
            listOf(
                profile("a", """"muted": true"""),
                profile("b", """"blockedBy": true"""),
                profile("c", """"blocking": "at://did:plc:me/app.bsky.graph.block/1""""),
                profile("d", """"mutedByList": $list"""),
                profile("e", """"blockingByList": $list"""),
                profile("f", """"muted": false, "blockedBy": false"""),
            )
        assertEquals(listOf("f"), subscribersOf(""""subscribers": [${hidden.joinToString()}]"""))
    }

    @Test
    fun `the platform goes by its own name, or by its domain`() {
        fun platformOf(id: String) = publicationOf(publicationWith(""""providerId": "$id"""")).platform
        assertEquals("Leaflet", platformOf("leaflet.pub"))
        assertEquals("Offprint", platformOf("offprint.app"))
        assertEquals("pckt", platformOf("PCKT.blog"))
        assertEquals("press.example", platformOf("press.example"))
    }

    @Test
    fun `a site that is its own platform has none`() {
        listOf("fieldnotes.example", " ").forEach { id ->
            assertNull(publicationOf(publicationWith(""""providerId": "$id"""")).platform)
        }
    }

    @Test
    fun `a blank publication name falls back to its address`() {
        assertEquals("fieldnotes.example", publicationOf(PUBLICATION.replace("Field Notes", " ")).name)
    }

    @Test
    fun `no data, a gallery, a livestream and an unknown type stay a plain link card`() {
        val gallery = """{"${'$'}type": "app.bsky.embed.external#viewGallery", "uri": "https://a.example", "title": "", "description": "", "items": []}"""
        val livestream = """{"${'$'}type": "app.bsky.embed.external#viewLivestream", "uri": "https://a.example", "title": "", "description": "", "active": true}"""
        val unknown = """{"${'$'}type": "app.bsky.embed.external#viewRecipe", "servings": 4}"""
        listOf(null, gallery, livestream, unknown).forEach { data ->
            val embed = external(data)
            assertNull(embed.standardSite, data)
            assertEquals("The post's title", embed.title)
        }
    }

    @Test
    fun `a GIF link stays a GIF whatever data says`() {
        val post = post(externalView(article(), uri = "https://static.klipy.com/x/Y.gif?hh=498&ww=463"))
        assertInstanceOf(EmbedUi.Gif::class.java, post.embed)
    }

    @Test
    fun `a publication that is not on the web is not a link`() {
        fun isLink(uri: String) = publicationOf(PUBLICATION.replace("https://www.fieldnotes.example", uri)).isWebLink
        assertFalse(isLink("at://did:plc:fake/site.standard.publication/1"))
        assertFalse(isLink("javascript:alert(1)"))
        assertTrue(isLink("HTTPS://fieldnotes.example"))
    }

    @Test
    fun `an article in a quoted post`() {
        val record = """{"${'$'}type": "app.bsky.embed.record#view", "record": ${quoted(externalView(PUBLICATION))}}"""
        val quoted = assertInstanceOf(EmbedUi.Record::class.java, post(record).embed).quotedPost
        val embed = assertInstanceOf(QuotedEmbedUi.External::class.java, quoted.embed)
        assertEquals(StandardSiteUi.Publication(FIELD_NOTES), embed.standardSite)
    }

    @Test
    fun `an article beside a quote`() {
        val both =
            """{"${'$'}type": "app.bsky.embed.recordWithMedia#view", "record": {"record": ${quoted(null)}}, "media": ${externalView(PUBLICATION)}}"""
        val media = assertInstanceOf(EmbedUi.RecordWithMedia::class.java, post(both).embed).media
        assertEquals(StandardSiteUi.Publication(FIELD_NOTES), (media as EmbedUi.External).standardSite)
    }

    @Test
    fun `an account that subscribes carries its subscription`() {
        val viewer = """"viewer": {"subscription": "at://did:plc:me/site.standard.graph.subscription/1"}"""
        assertEquals(
            SubscriptionUi(PUBLICATION_RECORD, isSubscribed = true, recordUri = "at://did:plc:me/site.standard.graph.subscription/1"),
            publicationOf(publicationWith(REFS, viewer)).subscription,
        )
    }

    @Test
    fun `an account that does not subscribe can`() {
        assertEquals(SubscriptionUi(PUBLICATION_RECORD, isSubscribed = false), publicationOf(publicationWith(REFS, """"viewer": {}""")).subscription)
    }

    @Test
    fun `without a viewer only a guest can subscribe`() {
        val embed = externalView(article(""""publisher": ${publicationWith(REFS)}"""))
        assertNull(post(embed).embed.publication?.subscription)
        assertEquals(SubscriptionUi(PUBLICATION_RECORD, isSubscribed = false), post(embed, viewerIsGuest = true).embed.publication?.subscription)
    }

    @Test
    fun `without the publication's record nobody can subscribe`() {
        val article = """"associatedRefs": [{"uri": "at://did:plc:fake/site.standard.document/1", "cid": "$CID"}]"""
        listOf(publicationWith(""""viewer": {}"""), publicationWith(article, """"viewer": {}""")).forEach {
            assertNull(publicationOf(it).subscription)
        }
    }

    @Test
    fun `a guest can subscribe from a link beside a quote`() {
        val both =
            """{"${'$'}type": "app.bsky.embed.recordWithMedia#view", "record": {"record": ${quoted(null)}}, "media": ${externalView(publicationWith(REFS))}}"""
        assertEquals(
            PUBLICATION_RECORD,
            post(both, viewerIsGuest = true)
                .embed.publication
                ?.subscription
                ?.publicationUri,
        )
    }

    @Test
    fun `replacing a publication keeps the rest of the card`() {
        val renamed = FIELD_NOTES.copy(name = "Renamed")
        val article = external(article(""""readingTime": 5, "publisher": $PUBLICATION"""))
        assertEquals(article.copy(standardSite = StandardSiteUi.Article(null, 5, renamed)), article.withPublication(renamed))
        val withoutOne = external(article())
        assertEquals(withoutOne, withoutOne.withPublication(renamed))
    }

    private fun publicationWith(vararg fields: String) = PUBLICATION.dropLast(1) + fields.joinToString("") { ", $it" } + "}"

    private fun subscribersOf(vararg fields: String) = publicationOf(publicationWith(*fields)).subscribers.map { it.handle.substringBefore('.') }

    private fun profile(
        name: String,
        viewer: String = "",
    ) = """{"did": "did:plc:$name", "handle": "$name.example", "viewer": {$viewer}}"""

    private fun publicationOf(data: String) = (external(data).standardSite as StandardSiteUi.Publication).publication

    private fun external(
        data: String?,
        thumb: String? = "https://cdn.example/post.jpg",
    ) = assertInstanceOf(EmbedUi.External::class.java, post(externalView(data, thumb = thumb)).embed)

    private fun post(
        embed: String,
        viewerIsGuest: Boolean = false,
    ) = checkNotNull(
        XrpcClient.DefaultJson
            .decodeFromString(
                PostView.serializer(),
                """{"uri": "at://did:plc:fake/app.bsky.feed.post/1", "cid": "$CID", "author": $AUTHOR,
                    "indexedAt": "2026-12-21T16:00:00Z", "record": $POST_RECORD, "embed": $embed}""",
            ).toPostUiCore(viewerIsGuest = viewerIsGuest),
    )

    private fun quoted(embed: String?) =
        """{"${'$'}type": "app.bsky.embed.record#viewRecord", "uri": "at://did:plc:fake/app.bsky.feed.post/2", "cid": "$CID",
        "author": $AUTHOR, "indexedAt": "2026-12-21T16:00:00Z", "value": $POST_RECORD, "embeds": [${embed.orEmpty()}]}"""

    private fun externalView(
        data: String?,
        uri: String = "https://fieldnotes.example/slow#quote",
        thumb: String? = null,
    ) = """{"${'$'}type": "app.bsky.embed.external#view", ${data?.let { "\"data\": $it," }.orEmpty()}
        "external": {"uri": "$uri", ${thumb?.let { "\"thumb\": \"$it\"," }.orEmpty()}
        "title": "The post's title", "description": "The post's summary"}}"""

    private fun article(extra: String = "") =
        """{"${'$'}type": "app.bsky.embed.external#viewArticle", "uri": "https://fieldnotes.example/slow",
        "title": "The article's title", "description": "The article's summary"${if (extra.isEmpty()) "" else ", $extra"}}"""

    private companion object {
        const val CID = "bafyreifakecid000000000000000000000000000000000"
        const val AUTHOR = """{"did": "did:plc:fake", "handle": "fake.bsky.social"}"""
        const val POST_RECORD = """{"${'$'}type": "app.bsky.feed.post", "text": "New post is up.", "createdAt": "2026-12-21T16:00:00Z"}"""
        const val PUBLICATION =
            """{"${'$'}type": "app.bsky.embed.external#viewArticlePublication", "uri": "https://www.fieldnotes.example",
            "title": "Field Notes", "description": "Letters from a small plot.", "logo": "https://cdn.example/logo.jpg", "subscriptionCount": 630}"""
        const val PUBLICATION_RECORD = "at://did:plc:fake/site.standard.publication/1"
        const val REFS =
            """"associatedRefs": [{"uri": "at://did:plc:fake/site.standard.document/1", "cid": "$CID"}, {"uri": "$PUBLICATION_RECORD", "cid": "$CID"}]"""
        val FIELD_NOTES =
            PublicationUi(
                uri = "https://www.fieldnotes.example",
                domain = "fieldnotes.example",
                name = "Field Notes",
                iconUrl = "https://cdn.example/logo.jpg",
                subscriberCount = 630,
            )
    }
}
