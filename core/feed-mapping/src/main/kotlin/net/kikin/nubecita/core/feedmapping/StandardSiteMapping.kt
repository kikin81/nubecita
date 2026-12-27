package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.embed.ExternalView
import io.github.kikin81.atproto.app.bsky.embed.ExternalViewArticle
import io.github.kikin81.atproto.app.bsky.embed.ExternalViewArticlePublication
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi

/**
 * The standard.site article or publication behind a link embed, or null for any
 * other link. Galleries, livestreams and kinds this version does not know have no
 * card of their own, so they are null too and show as a plain link.
 */
internal fun ExternalView.toStandardSiteUi(): StandardSiteUi? =
    when (val linked = data) {
        is ExternalViewArticle ->
            StandardSiteUi.Article(
                publishedAt = linked.createdAt.toInstantOrNull(),
                readingMinutes = linked.readingTime?.takeIf { it in 1..Int.MAX_VALUE }?.toInt(),
                publication = linked.publisher?.toPublicationUi(),
            )
        is ExternalViewArticlePublication -> StandardSiteUi.Publication(linked.toPublicationUi())
        else -> null
    }

/** The post's own picture, or the article's when the post has none. */
internal fun ExternalView.pictureUrl(): String? = external.thumb?.raw ?: (data as? ExternalViewArticle)?.image?.raw

private fun ExternalViewArticlePublication.toPublicationUi(): PublicationUi {
    val domain = displayDomainOf(uri.raw)
    return PublicationUi(
        uri = uri.raw,
        domain = domain,
        name = title.trim().ifEmpty { domain },
        iconUrl = logo?.raw,
        subscriberCount = subscriptionCount?.takeIf { it > 0 },
    )
}
