package net.kikin.nubecita.data.models

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

internal class LiveLinkPolicyTest {
    @Test
    fun `allowed https links give their display domain`() {
        val cases =
            mapOf(
                "https://stream.place/marisol.dev" to "stream.place",
                "https://www.twitch.tv/x" to "twitch.tv",
                "https://m.youtube.com/watch?v=1" to "m.youtube.com",
                "https://TWITCH.TV/x" to "twitch.tv",
                "HTTPS://twitch.tv/x" to "twitch.tv",
                "https://news.substack.com/p/a" to "news.substack.com",
                "https://bluecast.app" to "bluecast.app",
                "https://www.beehiiv.com/live?x=1#y" to "beehiiv.com",
                "https://twitch.tv:443/x" to "twitch.tv",
            )
        cases.forEach { (link, expected) ->
            assertEquals(expected, LiveLinkPolicy.displayDomainOf(link), link)
        }
    }

    @Test
    fun `everything else is refused`() {
        val refused =
            listOf(
                "http://twitch.tv/x", // not https
                "https://nottwitch.tv/x", // look-alike
                "https://twitch.tv.evil.example/x", // allowed name on the wrong side
                "https://twitch.tv@evil.example/x", // allowed name as userinfo
                "https://evil.example/?u=twitch.tv", // allowed name in the query
                "https://evil.example/twitch.tv", // allowed name in the path
                "https://evil.example#twitch.tv", // allowed name in the fragment
                "https://twitch.tv./x", // trailing dot
                "https://tv/x", // a bare suffix of an entry
                "https://example.com/live", // off the list
                "intent://twitch.tv/#Intent;scheme=https;end",
                "javascript:alert(1)",
                "twitch.tv/x",
                "//twitch.tv/x",
                "",
                "not a url",
                "https://",
                "https:///x",
            )
        refused.forEach { link ->
            assertNull(LiveLinkPolicy.displayDomainOf(link), link)
        }
    }

    @Test
    fun `the list is Bluesky's six`() {
        assertEquals(
            listOf("twitch.tv", "stream.place", "bluecast.app", "youtube.com", "substack.com", "beehiiv.com"),
            LiveLinkPolicy.allowedDomains,
        )
    }
}
