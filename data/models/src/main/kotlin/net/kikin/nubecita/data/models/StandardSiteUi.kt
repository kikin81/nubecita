package net.kikin.nubecita.data.models

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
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
    /** The publication itself, or the one an article appeared in. */
    public val publication: PublicationUi?

    /** An article. Each detail is null when its author or the server left it out. */
    @Immutable
    public data class Article(
        val publishedAt: Instant?,
        val readingMinutes: Int?,
        override val publication: PublicationUi?,
    ) : StandardSiteUi

    @Immutable
    public data class Publication(
        override val publication: PublicationUi,
    ) : StandardSiteUi
}

/**
 * A standard.site publication.
 *
 * - [uri] is the site's address and [domain] its host, shown to the reader.
 * - [name] is never blank: the mapper falls back to [domain].
 * - [subscriberCount] is null rather than zero.
 * - [subscribers] are a few of them to show as pictures, people the reader follows first.
 *   It can be empty when there is a count.
 * - [platform] is the service it is published with, such as "Leaflet", or null when
 *   that is unknown or is the site itself. The server guesses it: show it, don't rely on it.
 * - [subscription] is null when the app can't tell whether the reader subscribes, or
 *   what to subscribe to. No button is offered then: a write could add a second
 *   subscription beside one the account already has.
 */
@Immutable
public data class PublicationUi(
    val uri: String,
    val domain: String,
    val name: String,
    val iconUrl: String?,
    val subscriberCount: Long?,
    val subscription: SubscriptionUi? = null,
    val subscribers: ImmutableList<AuthorUi> = persistentListOf(),
    val platform: String? = null,
) {
    /** Whether [uri] can open in a browser. The record's author writes it, so it can be anything. */
    public val isWebLink: Boolean
        get() = uri.startsWith("https://", ignoreCase = true) || uri.startsWith("http://", ignoreCase = true)
}

/**
 * The reader's subscription to a publication.
 *
 * - [publicationUri] is the `at://` address of the publication's record.
 * - [recordUri] is the address of the reader's own subscription record, which
 *   unsubscribing deletes. Null when not subscribed, and while subscribing is still
 *   being written.
 */
@Immutable
public data class SubscriptionUi(
    val publicationUri: String,
    val isSubscribed: Boolean,
    val recordUri: String? = null,
)

/** The publication behind this post's own link, or null. A quoted post's link does not count. */
public val EmbedUi.publication: PublicationUi?
    get() = linkCard?.standardSite?.publication

/** This embed with its [publication] replaced, or unchanged when it has none. */
public fun EmbedUi.withPublication(publication: PublicationUi): EmbedUi =
    when (this) {
        is EmbedUi.External -> withPublication(publication)
        is EmbedUi.RecordWithMedia -> (media as? EmbedUi.External)?.let { copy(media = it.withPublication(publication)) } ?: this
        else -> this
    }

/** What a tap on a link card opens. */
public enum class LinkCardTarget {
    /** An article published with standard.site. */
    Article,

    /** A standard.site publication, from its own card or from the foot of an article's. */
    Publication,

    /** Any other link. */
    Link,
}

/** What opening [uri] from this embed's own link card leads to. */
public fun EmbedUi.linkCardTarget(uri: String): LinkCardTarget =
    when (val site = linkCard?.standardSite) {
        is StandardSiteUi.Article -> if (uri == site.publication?.uri) LinkCardTarget.Publication else LinkCardTarget.Article
        is StandardSiteUi.Publication -> LinkCardTarget.Publication
        null -> LinkCardTarget.Link
    }

private val EmbedUi.linkCard: EmbedUi.External?
    get() = (if (this is EmbedUi.RecordWithMedia) media else this) as? EmbedUi.External

private fun EmbedUi.External.withPublication(publication: PublicationUi): EmbedUi.External =
    when (val site = standardSite) {
        is StandardSiteUi.Article -> if (site.publication == null) this else copy(standardSite = site.copy(publication = publication))
        is StandardSiteUi.Publication -> copy(standardSite = site.copy(publication = publication))
        null -> this
    }
