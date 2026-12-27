package net.kikin.nubecita.core.postinteractions.internal

import net.kikin.nubecita.core.postinteractions.SubscriptionRepository
import javax.inject.Inject

/** Bench-flavor [SubscriptionRepository]: offline, so both writes succeed and go nowhere. */
internal class BenchFakeSubscriptionRepository
    @Inject
    constructor() : SubscriptionRepository {
        override suspend fun subscribe(publicationUri: String): Result<String> = Result.success("at://did:plc:bench/site.standard.graph.subscription/1")

        override suspend fun unsubscribe(subscriptionUri: String): Result<Unit> = Result.success(Unit)
    }
