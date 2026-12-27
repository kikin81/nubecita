package net.kikin.nubecita.core.postinteractions.internal

import io.github.kikin81.atproto.com.atproto.repo.CreateRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.DeleteRecordRequest
import io.github.kikin81.atproto.com.atproto.repo.RepoService
import io.github.kikin81.atproto.runtime.AtField
import io.github.kikin81.atproto.runtime.AtIdentifier
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Nsid
import io.github.kikin81.atproto.runtime.encodeRecord
import io.github.kikin81.atproto.site.standard.graph.Subscription
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.postinteractions.SubscriptionRepository
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Clock

/**
 * Default [SubscriptionRepository]. As in [DefaultFollowRepository], the two addresses
 * hold account DIDs, so neither is ever logged.
 */
internal class DefaultSubscriptionRepository
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        private val sessionStateProvider: SessionStateProvider,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : SubscriptionRepository {
        override suspend fun subscribe(publicationUri: String): Result<String> =
            write("subscribe") {
                val viewer = sessionStateProvider.state.value as? SessionState.SignedIn ?: throw NoSessionException()
                val subscription =
                    Subscription(
                        createdAt = AtField.Defined(Datetime(Clock.System.now().toString())),
                        publication = AtUri(publicationUri),
                    )
                RepoService(xrpcClientProvider.authenticated())
                    .createRecord(
                        CreateRecordRequest(
                            collection = Nsid(SUBSCRIPTION_NSID),
                            repo = AtIdentifier(viewer.did),
                            record = encodeRecord(record = subscription, type = SUBSCRIPTION_NSID),
                        ),
                    ).uri.raw
            }

        override suspend fun unsubscribe(subscriptionUri: String): Result<Unit> =
            write("unsubscribe") {
                val (repo, rkey) = AtUri(subscriptionUri).repoAndRkey()
                RepoService(xrpcClientProvider.authenticated())
                    .deleteRecord(DeleteRecordRequest(collection = Nsid(SUBSCRIPTION_NSID), repo = repo, rkey = rkey))
                Unit
            }

        private suspend fun <T> write(
            name: String,
            block: suspend () -> T,
        ): Result<T> =
            withContext(dispatcher) {
                runCatchingCancellable { block() }
                    .onFailure { Timber.tag(TAG).w(it, "%s failed: %s", name, it.javaClass.name) }
            }

        private companion object {
            const val SUBSCRIPTION_NSID = "site.standard.graph.subscription"
            const val TAG = "SubscriptionRepository"
        }
    }
