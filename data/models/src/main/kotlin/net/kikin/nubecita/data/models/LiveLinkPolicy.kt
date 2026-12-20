package net.kikin.nubecita.data.models

import java.net.URI
import java.net.URISyntaxException

/**
 * Which links a live status may point at.
 *
 * A live status is a link the author chose, shown as a button on someone
 * else's screen, so it is only trusted on streaming sites. The same check
 * runs when the status is mapped and again right before the link is opened.
 */
public object LiveLinkPolicy {
    /**
     * Bluesky's `DEFAULT_ALLOWED_DOMAINS` (social-app,
     * `src/features/liveNow/utils.ts`), as read on 2026-12-19. The official
     * client also takes extra hosts from its server config; this app does not.
     */
    public val allowedDomains: List<String> =
        listOf("twitch.tv", "stream.place", "bluecast.app", "youtube.com", "substack.com", "beehiiv.com")

    /**
     * The host to show for [link] (lowercase, without a leading `www.`) when
     * the link is `https` and its host is an allowed domain or a subdomain of
     * one; null for anything else, including a link that does not parse.
     *
     * The host comes from the parsed URI, never from the text, so
     * `https://twitch.tv@evil.example/` is judged as `evil.example`.
     */
    public fun displayDomainOf(link: String): String? {
        val uri =
            try {
                URI(link)
            } catch (_: URISyntaxException) {
                return null
            }
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        if (allowedDomains.none { host == it || host.endsWith(".$it") }) return null
        return host.removePrefix("www.")
    }
}
