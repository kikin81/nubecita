package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.actor.StatusView
import io.github.kikin81.atproto.app.bsky.actor.ViewerState
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * The rule for trusting a live status ([toLiveStatusUi]): one case per check,
 * decoded from wire JSON so the test reads what the AppView actually sends.
 */
internal class LiveStatusMappingTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    private fun externalEmbed(
        link: String,
        title: String = "Title",
        thumb: String? = "https://cdn.test/t.jpg",
    ): String {
        val thumbField = thumb?.let { ""","thumb":"$it"""" }.orEmpty()
        return """{"${'$'}type":"app.bsky.embed.external#view","external":{"uri":"$link","title":"$title","description":""$thumbField}}"""
    }

    private fun status(
        status: String = "app.bsky.actor.status#live",
        expiresAt: String? = "2099-01-01T00:00:00Z",
        uri: String? = STATUS_URI,
        embed: String? = externalEmbed(LINK),
        extra: String = "",
    ): StatusView {
        val fields =
            listOfNotNull(
                """"status":"$status"""",
                """"record":{"${'$'}type":"app.bsky.actor.status","status":"$status","createdAt":"2026-12-19T10:00:00Z"}""",
                expiresAt?.let { """"expiresAt":"$it"""" },
                uri?.let { """"uri":"$it"""" },
                embed?.let { """"embed":$it""" },
            ).joinToString(",")
        return json.decodeFromString(StatusView.serializer(), "{$fields$extra}")
    }

    private fun viewer(body: String): ViewerState = json.decodeFromString(ViewerState.serializer(), "{$body}")

    @Test
    fun `maps a trusted status`() {
        val live = checkNotNull(status().toLiveStatusUi())

        assertEquals(STATUS_URI, live.uri)
        assertNull(live.cid)
        assertEquals(Instant.parse("2099-01-01T00:00:00Z"), live.expiresAt)
        assertEquals(LINK, live.link)
        assertEquals("stream.place", live.domain)
        assertEquals("Title", live.title)
        assertEquals("https://cdn.test/t.jpg", live.thumbUrl)
    }

    @Test
    fun `carries the cid`() {
        assertEquals("bafyreistatus", status(extra = ""","cid":"bafyreistatus"""").toLiveStatusUi()?.cid)
    }

    @Test
    fun `a blank title falls back to the link`() {
        assertEquals(LINK, status(embed = externalEmbed(LINK, title = "  ")).toLiveStatusUi()?.title)
    }

    @Test
    fun `no thumb maps to null`() {
        val live = status(embed = externalEmbed(LINK, thumb = null)).toLiveStatusUi()

        assertNotNull(live)
        assertNull(live?.thumbUrl)
    }

    @Test
    fun `the display domain drops www and keeps other subdomains`() {
        assertEquals("twitch.tv", status(embed = externalEmbed("https://www.twitch.tv/a")).toLiveStatusUi()?.domain)
        assertEquals("m.youtube.com", status(embed = externalEmbed("https://m.youtube.com/watch?v=1")).toLiveStatusUi()?.domain)
    }

    @Test
    fun `an expired status still maps, the clock is not the mapper's job`() {
        val live = status(expiresAt = "2020-01-01T00:00:00Z").toLiveStatusUi()

        assertEquals(Instant.parse("2020-01-01T00:00:00Z"), live?.expiresAt)
    }

    @Test
    fun `explicitly active and not disabled maps`() {
        assertNotNull(status(extra = ""","isActive":true,"isDisabled":false""").toLiveStatusUi())
    }

    @Test
    fun `another status type is not live`() {
        assertNull(status(status = "app.bsky.actor.status#away").toLiveStatusUi())
    }

    @Test
    fun `a disabled status is not live`() {
        assertNull(status(extra = ""","isDisabled":true""").toLiveStatusUi())
    }

    @Test
    fun `an inactive status is not live`() {
        assertNull(status(extra = ""","isActive":false""").toLiveStatusUi())
    }

    @Test
    fun `no record uri is not live`() {
        assertNull(status(uri = null).toLiveStatusUi())
    }

    @Test
    fun `no expiry is not live`() {
        assertNull(status(expiresAt = null).toLiveStatusUi())
    }

    @Test
    fun `an expiry that is not a date is not live`() {
        assertNull(status(expiresAt = "soon").toLiveStatusUi())
    }

    @Test
    fun `no embed is not live`() {
        assertNull(status(embed = null).toLiveStatusUi())
    }

    @Test
    fun `an embed the app does not know is not live`() {
        assertNull(status(embed = """{"${'$'}type":"app.bsky.embed.somethingNew#view","x":1}""").toLiveStatusUi())
    }

    @Test
    fun `an http link is not live`() {
        assertNull(status(embed = externalEmbed("http://twitch.tv/a")).toLiveStatusUi())
    }

    @Test
    fun `a link off the list is not live`() {
        assertNull(status(embed = externalEmbed("https://example.com/live")).toLiveStatusUi())
    }

    @Test
    fun `look-alike hosts are not live`() {
        listOf(
            "https://nottwitch.tv/a",
            "https://twitch.tv.evil.example/a",
            "https://twitch.tv@evil.example/a",
        ).forEach { link ->
            assertNull(status(embed = externalEmbed(link)).toLiveStatusUi(), link)
        }
    }

    @Test
    fun `relationships hide a live status`() {
        val list = """{"uri":"at://did:plc:x/app.bsky.graph.list/1","cid":"bafyreilist","name":"L","purpose":"app.bsky.graph.defs#modlist"}"""
        listOf(
            """"blocking":"at://did:plc:me/app.bsky.graph.block/1"""",
            """"blockedBy":true""",
            """"muted":true""",
            """"blockingByList":$list""",
            """"mutedByList":$list""",
        ).forEach { relationship ->
            assertNull(status().toLiveStatusUi(viewer(relationship)), relationship)
        }
    }

    @Test
    fun `following or being followed does not hide it`() {
        val relationship =
            viewer(
                """"following":"at://did:plc:me/app.bsky.graph.follow/1","followedBy":"at://did:plc:a/app.bsky.graph.follow/1","muted":false,"blockedBy":false""",
            )

        assertNotNull(status().toLiveStatusUi(relationship))
    }

    @Test
    fun `no status is not live`() {
        assertNull((null as StatusView?).toLiveStatusUi())
    }

    private companion object {
        const val STATUS_URI = "at://did:plc:a/app.bsky.actor.status/self"
        const val LINK = "https://stream.place/a.test"
    }
}
