package net.kikin.nubecita.core.postinteractions.internal

import kotlinx.coroutines.CompletableDeferred
import net.kikin.nubecita.core.postinteractions.SubscriptionRepository

/** Records calls; [gate], when set, holds every call open until completed. */
internal class FakeSubscriptionRepository : SubscriptionRepository {
    val subscribed = mutableListOf<String>()
    val unsubscribed = mutableListOf<String>()
    var failure: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun subscribe(publicationUri: String): Result<String> {
        subscribed += publicationUri
        gate?.await()
        return failure?.let { Result.failure(it) } ?: Result.success(CREATED)
    }

    override suspend fun unsubscribe(subscriptionUri: String): Result<Unit> {
        unsubscribed += subscriptionUri
        gate?.await()
        return failure?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    companion object {
        const val CREATED = "at://did:plc:me/site.standard.graph.subscription/new"
    }
}
