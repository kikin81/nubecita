package net.kikin.nubecita.core.auth.di

import android.content.Context
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import net.kikin.nubecita.core.auth.mock.BenchXrpcMockHandler

/**
 * Bench: the engine under the production `HttpClient` is a Ktor [MockEngine]
 * that answers from bundled fixtures. Everything above the engine — the
 * client's plugins, DPoP signing, the XRPC client, response decoding — is the
 * production code, and no request leaves the process.
 */
internal fun environmentHttpClientEngine(context: Context): HttpClientEngine {
    val handler = BenchXrpcMockHandler(context.assets)
    return MockEngine { request -> handler.handle(this, request) }
}

/**
 * Bench: the token endpoint is never called (the bench session's access token
 * is opaque, so it is never refreshed), but the binding must exist and must
 * not be able to reach a network.
 */
internal fun environmentTokenEndpointEngine(context: Context): HttpClientEngine = environmentHttpClientEngine(context)
