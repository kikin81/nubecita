package net.kikin.nubecita.core.auth.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.kikin81.atproto.oauth.InMemoryPendingAuthStore
import io.github.kikin81.atproto.oauth.OAuthSessionStore
import io.github.kikin81.atproto.oauth.PendingAuthStore
import net.kikin.nubecita.core.auth.AuthRepository
import net.kikin.nubecita.core.auth.BenchOAuthSessionStore
import net.kikin.nubecita.core.auth.DefaultOAuthRedirectBroker
import net.kikin.nubecita.core.auth.DefaultSessionLifetimeProvider
import net.kikin.nubecita.core.auth.DefaultXrpcClientProvider
import net.kikin.nubecita.core.auth.FakeAuthRepository
import net.kikin.nubecita.core.auth.FakeSessionStateProvider
import net.kikin.nubecita.core.auth.OAuthRedirectBroker
import net.kikin.nubecita.core.auth.SessionLifetimeProvider
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import javax.inject.Singleton

/**
 * Bench-flavor parallel of `:core:auth`'s production [AuthBindingsModule].
 *
 * AGP source-set selection includes this file in bench-flavored variants
 * only — the production-flavor variant picks up the `src/production/...`
 * copy instead. The two files have the same FQN
 * (`net.kikin.nubecita.core.auth.di.AuthBindingsModule`) so existing
 * `@TestInstallIn(replaces = [AuthBindingsModule::class])` references in
 * downstream feature androidTests resolve identically regardless of
 * which flavor variant they run against.
 *
 * The account, sign-in and redirect bindings are bench fakes; the session store
 * and the XRPC client are the production ones:
 * - [BenchOAuthSessionStore] — the production encrypted store, seeded with a bench session on first use
 * - [FakeAuthRepository] — deterministic happy-path results
 * - [DefaultOAuthRedirectBroker] — the production in-memory broker, so a bench sign-in
 *   completes: a redirect fired with `adb shell am start -d 'app.nubecita:/oauth-redirect?code=bench'`
 *   reaches [FakeAuthRepository.completeLogin]
 * - [FakeSessionStateProvider] — [SessionState.SignedIn] at boot, togglable via `setSignedIn`
 * - [DefaultXrpcClientProvider] — the production DPoP-signed `XrpcClient` over the
 *   production `HttpClient`, whose engine in this flavor is a `MockEngine`
 *   answering from bundled fixtures (`environmentHttpClientEngine`)
 *
 * See `bd show nubecita-crmi.6` for the broader Section A scope.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindingsModule {
    @Binds
    @Singleton
    internal abstract fun bindOAuthSessionStore(impl: BenchOAuthSessionStore): OAuthSessionStore

    @Binds
    @Singleton
    internal abstract fun bindAuthRepository(impl: FakeAuthRepository): AuthRepository

    @Binds
    @Singleton
    internal abstract fun bindOAuthRedirectBroker(impl: DefaultOAuthRedirectBroker): OAuthRedirectBroker

    @Binds
    @Singleton
    internal abstract fun bindSessionStateProvider(impl: FakeSessionStateProvider): SessionStateProvider

    @Binds
    @Singleton
    internal abstract fun bindXrpcClientProvider(impl: DefaultXrpcClientProvider): XrpcClientProvider

    // Bound here rather than with the token-mediation settings so a test graph
    // that replaces this module (and so has no session store) can supply its own.
    @Binds
    @Singleton
    internal abstract fun bindSessionLifetimeProvider(impl: DefaultSessionLifetimeProvider): SessionLifetimeProvider

    companion object {
        /**
         * The bench flavor never runs a real OAuth roundtrip (sign-in is
         * skipped entirely), so the SDK's in-memory store is sufficient. The
         * production flavor binds the encrypted, durable store.
         */
        @Provides
        @Singleton
        fun providePendingAuthStore(): PendingAuthStore = InMemoryPendingAuthStore()
    }
}
