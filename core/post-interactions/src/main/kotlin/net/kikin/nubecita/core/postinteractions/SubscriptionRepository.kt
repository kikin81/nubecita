package net.kikin.nubecita.core.postinteractions

/**
 * Writes the reader's `site.standard.graph.subscription` records: which standard.site
 * publications (blogs, newsletters) their account subscribes to.
 *
 * Headless, like [FollowRepository]. The records are public, and other standard.site
 * apps read them too.
 */
interface SubscriptionRepository {
    /** Subscribes to the publication record at [publicationUri]; returns the new subscription's `at://` address. */
    suspend fun subscribe(publicationUri: String): Result<String>

    /** Deletes the subscription record at [subscriptionUri]. */
    suspend fun unsubscribe(subscriptionUri: String): Result<Unit>
}
