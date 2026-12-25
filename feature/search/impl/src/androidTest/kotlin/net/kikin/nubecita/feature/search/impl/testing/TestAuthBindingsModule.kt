package net.kikin.nubecita.feature.search.impl.testing

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.auth.di.AuthBindingsModule
import javax.inject.Singleton

/**
 * A signed-in viewer for the Search UI tests.
 *
 * Searching posts needs an account: with no session on the test device, the
 * Posts tab shows its sign-in prompt and never asks the fake repository for
 * results.
 *
 * Only the bindings this graph reaches are provided, as in
 * `:feature:feed:impl`'s module of the same name. A future test that reaches
 * another one of [AuthBindingsModule]'s needs a fake for it here.
 */
@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [AuthBindingsModule::class],
)
internal object TestAuthBindingsModule {
    @Provides
    @Singleton
    fun provideSessionStateProvider(): SessionStateProvider =
        object : SessionStateProvider {
            override val state =
                MutableStateFlow<SessionState>(
                    SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer"),
                )

            override suspend fun refresh() = Unit
        }

    @Provides
    @Singleton
    fun provideXrpcClientProvider(httpClient: HttpClient): XrpcClientProvider =
        object : XrpcClientProvider {
            override suspend fun authenticated(): XrpcClient = XrpcClient(baseUrl = "https://example.test", httpClient = httpClient)
        }
}
