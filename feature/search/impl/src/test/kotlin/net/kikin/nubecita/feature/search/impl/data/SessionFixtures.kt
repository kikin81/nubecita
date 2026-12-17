package net.kikin.nubecita.feature.search.impl.data

import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.postinteractions.FollowOverlay
import net.kikin.nubecita.core.postinteractions.FollowOverride

internal fun signedIn(did: String): SessionState.SignedIn = SessionState.SignedIn(handle = "me.bsky.social", did = did)

/** The host a guest's requests go to in tests: the public AppView's stand-in. */
internal const val PUBLIC_HOST = "public.test"

/** A guest's clients: no session ([XrpcClientProvider.authenticated] throws), only the public AppView. */
internal fun guestClientProvider(engine: MockEngine): XrpcClientProvider {
    val publicClient = XrpcClient(baseUrl = "https://$PUBLIC_HOST", httpClient = HttpClient(engine), authProvider = NoAuth)
    return object : XrpcClientProvider {
        override suspend fun authenticated(): XrpcClient = throw NoSessionException()

        override suspend fun reader(): XrpcClient = publicClient
    }
}

/** Test-only: writes [override] for [did] as the account every test session signs in as. */
internal fun FollowOverlay.seed(
    did: String,
    override: FollowOverride,
    account: String = "did:plc:me",
) = write(did, override, account)
