package net.kikin.nubecita.data.models

import androidx.compose.runtime.Immutable
import kotlin.time.Instant

/**
 * What a link card points at when the link is published with standard.site: an
 * article, or a whole publication (a blog, a newsletter).
 *
 * The server resolves it from the records the post refers to. The card's link,
 * title, summary and picture still come from the post itself.
 */
@Immutable
public sealed interface StandardSiteUi {
    /** An article. Each detail is null when its author or the server left it out. */
    @Immutable
    public data class Article(
        val publishedAt: Instant?,
        val readingMinutes: Int?,
        val publication: PublicationUi?,
    ) : StandardSiteUi

    @Immutable
    public data class Publication(
        val publication: PublicationUi,
    ) : StandardSiteUi
}

/**
 * A standard.site publication.
 *
 * - [uri] is the site's address and [domain] its host, shown to the reader.
 * - [name] is never blank: the mapper falls back to [domain].
 * - [subscriberCount] is null rather than zero.
 */
@Immutable
public data class PublicationUi(
    val uri: String,
    val domain: String,
    val name: String,
    val iconUrl: String?,
    val subscriberCount: Long?,
) {
    /** Whether [uri] can open in a browser. The record's author writes it, so it can be anything. */
    public val isWebLink: Boolean
        get() = uri.startsWith("https://", ignoreCase = true) || uri.startsWith("http://", ignoreCase = true)
}
