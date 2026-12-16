package net.kikin.nubecita.core.auth

import io.github.kikin81.atproto.oauth.AtOAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultXrpcClientProviderTest {
    @Test
    fun `the created client reports failures through the failure reporter`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            coEvery { atOAuth.createClient(any()) } returns newClient()
            val reporter = XrpcFailureReporter(RecordingAnalyticsClient())

            newProvider(atOAuth, FakeSessionStateProvider(sessionState), reporter).authenticated()

            coVerify(exactly = 1) { atOAuth.createClient(reporter) }
        }

    @Test
    fun `cache hit returns same instance and createClient is invoked once`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val client = newClient()
            coEvery { atOAuth.createClient(any()) } returns client

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            val first = provider.authenticated()
            val second = provider.authenticated()

            assertSame(first, second)
            coVerify(exactly = 1) { atOAuth.createClient(any()) }
        }

    @Test
    fun `cache miss after DID change creates a fresh client`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val firstClient = newClient()
            val secondClient = newClient()
            coEvery { atOAuth.createClient(any()) } returnsMany listOf(firstClient, secondClient)

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            val initial = provider.authenticated()
            assertSame(firstClient, initial)

            sessionState.value = SessionState.SignedIn(handle = "bob", did = "did:plc:bob")

            val afterChange = provider.authenticated()
            assertSame(secondClient, afterChange)
            coVerify(exactly = 2) { atOAuth.createClient(any()) }
        }

    @Test
    fun `NoSessionException when no session is persisted`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val atOAuth = mockk<AtOAuth>()
            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            val thrown = runCatching { provider.authenticated() }.exceptionOrNull()
            assertTrue(thrown is NoSessionException, "expected NoSessionException, got $thrown")
            coVerify(exactly = 0) { atOAuth.createClient(any()) }
        }

    @Test
    fun `concurrent callers from cold cache trigger exactly one createClient`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val client = newClient()
            coEvery { atOAuth.createClient(any()) } coAnswers {
                // Yield to let other concurrent callers reach the mutex; the
                // implementation must serialize them so only one createClient
                // runs to completion.
                kotlinx.coroutines.yield()
                client
            }

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            val results = (1..16).map { async { provider.authenticated() } }.map { it.await() }
            advanceUntilIdle()

            assertEquals(16, results.size)
            results.forEach { assertSame(client, it) }
            coVerify(exactly = 1) { atOAuth.createClient(any()) }
        }

    @Test
    fun `invalidate forces a fresh client on next call`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val firstClient = newClient()
            val secondClient = newClient()
            coEvery { atOAuth.createClient(any()) } returnsMany listOf(firstClient, secondClient)

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            assertSame(firstClient, provider.authenticated())
            provider.invalidate()
            assertSame(secondClient, provider.authenticated())
            coVerify(exactly = 2) { atOAuth.createClient(any()) }
        }

    @Test
    fun `session-flow transition to SignedOut invalidates the cached client`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val firstClient = newClient()
            val secondClient = newClient()
            coEvery { atOAuth.createClient(any()) } returnsMany listOf(firstClient, secondClient)

            val collectorDispatcher = StandardTestDispatcher(testScheduler)
            val collectorScope = CoroutineScope(SupervisorJob() + collectorDispatcher)
            val provider =
                DefaultXrpcClientProvider(
                    atOAuth = atOAuth,
                    sessionStateProvider = FakeSessionStateProvider(sessionState),
                    failureReporter = XrpcFailureReporter(RecordingAnalyticsClient()),
                    publicClient = newClient(),
                    coroutineScope = collectorScope,
                )

            assertSame(firstClient, provider.authenticated())
            advanceUntilIdle()

            sessionState.value = SessionState.SignedOut
            advanceUntilIdle()

            // Re-sign in as the same DID; with the eager invalidator wired the
            // next authenticated() must trigger a fresh createClient.
            sessionState.value = SessionState.SignedIn(handle = "alice", did = "did:plc:alice")
            advanceUntilIdle()

            assertSame(secondClient, provider.authenticated())
            coVerify(exactly = 2) { atOAuth.createClient(any()) }

            collectorScope.cancel()
        }

    @Test
    fun `reader returns the authenticated client when signed in`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "alice", did = "did:plc:alice"))
            val atOAuth = mockk<AtOAuth>()
            val authenticatedClient = newClient()
            coEvery { atOAuth.createClient(any()) } returns authenticatedClient

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState))

            assertSame(authenticatedClient, provider.reader())
            assertSame(provider.authenticated(), provider.reader())
            coVerify(exactly = 1) { atOAuth.createClient(any()) }
        }

    @Test
    fun `reader returns the public client when signed out and never builds an authenticated one`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val atOAuth = mockk<AtOAuth>()
            val publicClient = newClient()

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState), publicClient = publicClient)

            assertSame(publicClient, provider.reader())
            coVerify(exactly = 0) { atOAuth.createClient(any()) }
        }

    @Test
    fun `reader suspends while the session is loading and resolves to the authenticated client on sign-in`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.Loading)
            val atOAuth = mockk<AtOAuth>()
            val authenticatedClient = newClient()
            val publicClient = newClient()
            coEvery { atOAuth.createClient(any()) } returns authenticatedClient

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState), publicClient = publicClient)

            val pending = async { provider.reader() }
            runCurrent()
            // A cold start of a signed-in reader: the read must wait, not go to
            // the public host with no viewer.
            assertFalse(pending.isCompleted, "reader() must not resolve while the session is Loading")

            sessionState.value = SessionState.SignedIn(handle = "alice", did = "did:plc:alice")

            assertSame(authenticatedClient, pending.await())
        }

    @Test
    fun `reader suspends while the session is loading and resolves to the public client on sign-out`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.Loading)
            val atOAuth = mockk<AtOAuth>()
            val publicClient = newClient()

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState), publicClient = publicClient)

            val pending = async { provider.reader() }
            runCurrent()
            assertFalse(pending.isCompleted, "reader() must not resolve while the session is Loading")

            sessionState.value = SessionState.SignedOut

            assertSame(publicClient, pending.await())
            coVerify(exactly = 0) { atOAuth.createClient(any()) }
        }

    @Test
    fun `reader follows the session across sign-out and sign-in`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val atOAuth = mockk<AtOAuth>()
            val authenticatedClient = newClient()
            val publicClient = newClient()
            coEvery { atOAuth.createClient(any()) } returns authenticatedClient

            val provider = newProvider(atOAuth, FakeSessionStateProvider(sessionState), publicClient = publicClient)

            assertSame(publicClient, provider.reader())
            sessionState.value = SessionState.SignedIn(handle = "alice", did = "did:plc:alice")
            assertSame(authenticatedClient, provider.reader())
            sessionState.value = SessionState.SignedOut
            assertSame(publicClient, provider.reader())
        }

    @Test
    fun `authenticated still throws while the session is loading`() =
        runTest {
            val sessionState = MutableStateFlow<SessionState>(SessionState.Loading)
            val provider = newProvider(mockk<AtOAuth>(), FakeSessionStateProvider(sessionState))

            val thrown = runCatching { provider.authenticated() }.exceptionOrNull()

            assertTrue(thrown is NoSessionException, "expected NoSessionException, got $thrown")
        }

    @Test
    fun `a provider that does not override reader falls back to authenticated`() =
        runTest {
            val client = newClient()
            val provider =
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = client
                }

            assertSame(client, provider.reader())
        }
}

private fun newClient(): XrpcClient = XrpcClient(baseUrl = "https://example.test", httpClient = HttpClient(OkHttp))

/**
 * Builds a [DefaultXrpcClientProvider] whose init-time invalidator
 * collector runs on `runTest`'s [TestScope.backgroundScope]. The
 * background scope is auto-cancelled when the test completes, so the
 * collector never leaks across tests. Tests that need to drive the
 * collector via the test scheduler (i.e., exercise eager invalidation)
 * still construct their own `StandardTestDispatcher(testScheduler)`-
 * backed scope inline.
 */
private fun TestScope.newProvider(
    atOAuth: AtOAuth,
    sessionStateProvider: SessionStateProvider,
    failureReporter: XrpcFailureReporter = XrpcFailureReporter(RecordingAnalyticsClient()),
    publicClient: XrpcClient = newClient(),
): DefaultXrpcClientProvider =
    DefaultXrpcClientProvider(
        atOAuth = atOAuth,
        sessionStateProvider = sessionStateProvider,
        failureReporter = failureReporter,
        publicClient = publicClient,
        coroutineScope = backgroundScope,
    )

private class FakeSessionStateProvider(
    private val backing: MutableStateFlow<SessionState>,
) : SessionStateProvider {
    override val state: StateFlow<SessionState> = backing.asStateFlow()

    override suspend fun refresh() {
        // Tests drive `backing.value =` directly; no store to re-query here.
    }
}
