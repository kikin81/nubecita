package net.kikin.nubecita.core.auth.di

import android.content.Context
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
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

/**
 * Bench: the same fixture-backed request handler, for an instrumented test of
 * the bench build to install.
 *
 * An instrumented test's Hilt graph replaces the engine above with a
 * `MockEngine` whose handler the test supplies (`MockEngineModule` in
 * `:core:testing-android`) and which answers 501 until one is set. A test that
 * wants the bench build's own content (the Play Store capture journey) sets
 * this as that handler, so its screens load exactly what the installed bench
 * app would show.
 */
public fun benchXrpcRequestHandler(context: Context): suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData {
    val handler = BenchXrpcMockHandler(context.assets)
    return { request -> handler.handle(this, request) }
}
