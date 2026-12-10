package net.kikin.nubecita.core.auth.di

import android.content.Context
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

/**
 * Production: the main `HttpClient` runs on OkHttp.
 *
 * The engine is chosen per flavor (this file has a `bench` twin with the same
 * signatures) so that the bench build can answer requests from bundled
 * fixtures while running the same client stack above the engine.
 */
@Suppress("UNUSED_PARAMETER") // the bench twin reads assets through it
internal fun environmentHttpClientEngine(context: Context): HttpClientEngine = OkHttp.create()

/** Production: the token endpoint's engine sends each request exactly once. */
@Suppress("UNUSED_PARAMETER")
internal fun environmentTokenEndpointEngine(context: Context): HttpClientEngine = OkHttp.create { preconfigured = NetworkEngineModule.tokenEndpointOkHttpClient() }
