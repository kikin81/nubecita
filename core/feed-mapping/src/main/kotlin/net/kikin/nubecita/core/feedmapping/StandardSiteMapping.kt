package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.embed.ExternalView
import io.github.kikin81.atproto.app.bsky.embed.ExternalViewArticle
import io.github.kikin81.atproto.app.bsky.embed.ExternalViewArticlePublication
import io.github.kikin81.atproto.runtime.parseOrNull
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi

/**
 * The standard.site article or publication behind a link embed, or null for any
 * other link. Galleries, livestreams and kinds this version does not know have no
 * card of their own, so they are null too and show as a plain link.
 *
 * [viewerIsGuest] decides what a missing `viewer` means: see [toSubscriptionUi].
 */
internal fun ExternalView.toStandardSiteUi(viewerIsGuest: Boolean): StandardSiteUi? =
    when (val linked = data) {
        is ExternalViewArticle ->
            StandardSiteUi.Article(
                publishedAt = linked.createdAt.toInstantOrNull(),
                readingMinutes = linked.readingTime?.takeIf { it in 1..Int.MAX_VALUE }?.toInt(),
                publication = linked.publisher?.toPublicationUi(viewerIsGuest),
            )
        is ExternalViewArticlePublication -> StandardSiteUi.Publication(linked.toPublicationUi(viewerIsGuest))
        else -> null
    }

/** The post's own picture, or the article's when the post has none. */
internal fun ExternalView.pictureUrl(): String? = external.thumb?.raw ?: (data as? ExternalViewArticle)?.image?.raw

private fun ExternalViewArticlePublication.toPublicationUi(viewerIsGuest: Boolean): PublicationUi {
    val domain = displayDomainOf(uri.raw)
    return PublicationUi(
        uri = uri.raw,
        domain = domain,
        name = title.trim().ifEmpty { domain },
        iconUrl = logo?.raw,
        subscriberCount = subscriptionCount?.takeIf { it > 0 },
        subscription = toSubscriptionUi(viewerIsGuest),
    )
}

/**
 * Null without the publication's record, which is what a subscription points at. Also
 * null when a signed-in reader gets no `viewer`: they may be subscribed already. A
 * guest never gets one and has no subscription, so for them it means "not subscribed".
 */
private fun ExternalViewArticlePublication.toSubscriptionUi(viewerIsGuest: Boolean): SubscriptionUi? {
    val record =
        associatedRefs?.firstOrNull {
            it.uri
                .parseOrNull()
                ?.collection
                ?.raw == PUBLICATION_NSID
        } ?: return null
    if (viewer == null && !viewerIsGuest) return null
    val subscription = viewer?.subscription?.raw
    return SubscriptionUi(publicationUri = record.uri.raw, isSubscribed = subscription != null, recordUri = subscription)
}

private const val PUBLICATION_NSID = "site.standard.publication"
