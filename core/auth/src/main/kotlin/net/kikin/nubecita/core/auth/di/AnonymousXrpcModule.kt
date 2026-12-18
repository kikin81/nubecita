package net.kikin.nubecita.core.auth.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import net.kikin.nubecita.core.auth.AnonymousXrpcClient
import net.kikin.nubecita.core.auth.XrpcFailureReporter
import javax.inject.Singleton

/**
 * The public AppView gateway: AT Protocol lexicons that serve unauthenticated
 * callers, without the per-user PDS discovery an authenticated client needs.
 *
 * This exists because some surfaces run with no session at all: the login
 * screen's account typeahead, and every read a signed-out reader makes through
 * `XrpcClientProvider.reader()`. `XrpcClientProvider.authenticated()` cannot
 * serve them: it throws `NoSessionException` by design.
 *
 * Failures are reported through the same [XrpcFailureReporter] as the
 * authenticated client's, so a rate limit or outage on the public AppView
 * shows up as `api_error` like any other.
 *
 * Sharing the singleton `HttpClient` with the authenticated path is safe and
 * deliberate. In this SDK auth is an `AuthProvider` on the `XrpcClient`, never a
 * plugin on the transport, so a client built without one cannot pick up the
 * DPoP-bound token — `XrpcClient`'s `authProvider` already defaults to `NoAuth`.
 * `HttpClientModule` documents the same expectation from the other side.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object AnonymousXrpcModule {
    @Provides
    @Singleton
    @AnonymousXrpcClient
    fun provideAnonymousXrpcClient(
        httpClient: HttpClient,
        failureReporter: XrpcFailureReporter,
    ): XrpcClient = XrpcClient(baseUrl = APPVIEW_URL, httpClient = httpClient, errorListener = failureReporter)
}

private const val APPVIEW_URL = "https://public.api.bsky.app"
