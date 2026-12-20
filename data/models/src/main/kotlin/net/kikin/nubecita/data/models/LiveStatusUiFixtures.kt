package net.kikin.nubecita.data.models

import kotlin.time.Instant

/**
 * Fixture factory for [LiveStatusUi], for previews, screenshot tests and unit
 * tests. Lives in `src/main` so downstream modules can reach it.
 *
 * The default expiry is far in the future, so a preview that asks
 * [LiveStatusUi.isLiveAt] with the real clock renders the same on any day.
 */
public object LiveStatusUiFixtures {
    public val FAR_FUTURE: Instant = Instant.parse("2099-01-01T00:00:00Z")

    public fun live(
        expiresAt: Instant = FAR_FUTURE,
        link: String = "https://stream.place/marisol.dev",
        title: String = "Shape morphing in Compose, from scratch",
        thumbUrl: String? = null,
        cid: String? = "bafyreibenchlivestatus",
    ): LiveStatusUi =
        LiveStatusUi(
            uri = "at://did:plc:marisol/app.bsky.actor.status/self",
            cid = cid,
            expiresAt = expiresAt,
            link = link,
            domain = LiveLinkPolicy.displayDomainOf(link) ?: link,
            title = title,
            thumbUrl = thumbUrl,
        )
}
