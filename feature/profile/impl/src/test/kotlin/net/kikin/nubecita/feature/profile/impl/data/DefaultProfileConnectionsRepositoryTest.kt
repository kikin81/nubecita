package net.kikin.nubecita.feature.profile.impl.data

import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Followers and following leave out an account that asks to be shown to
 * signed-in viewers only, when the reader is signed out. A session that is
 * still loading is a signed-in reader's cold start, so it hides nothing.
 */
internal class DefaultProfileConnectionsRepositoryTest {
    @Test
    fun `followers leave out a signed-in-only account for a guest only`() =
        runTest {
            val followers: suspend (SessionState) -> List<String> = { session ->
                repo(FOLLOWERS, session)
                    .getFollowers(actor = "did:plc:subject", cursor = null)
                    .getOrThrow()
                    .rows
                    .map { it.actor.did }
            }

            assertEquals(listOf("did:plc:aaa"), followers(SessionState.SignedOut))
            assertEquals(listOf("did:plc:aaa", "did:plc:carol"), followers(SessionState.Loading))
            assertEquals(listOf("did:plc:aaa", "did:plc:carol"), followers(SIGNED_IN))
        }

    @Test
    fun `follows leave out a signed-in-only account for a guest only`() =
        runTest {
            val follows: suspend (SessionState) -> List<String> = { session ->
                repo(FOLLOWS, session)
                    .getFollows(actor = "did:plc:subject", cursor = null)
                    .getOrThrow()
                    .rows
                    .map { it.actor.did }
            }

            assertEquals(listOf("did:plc:aaa"), follows(SessionState.SignedOut))
            assertEquals(listOf("did:plc:aaa", "did:plc:carol"), follows(SessionState.Loading))
            assertEquals(listOf("did:plc:aaa", "did:plc:carol"), follows(SIGNED_IN))
        }

    @Test
    fun `a guest reads followers and follows from the public AppView`() =
        runTest {
            val hosts = mutableListOf<String>()

            assertTrue(repo(FOLLOWERS, SessionState.SignedOut, hosts).getFollowers(actor = "did:plc:subject", cursor = null).isSuccess)
            assertTrue(repo(FOLLOWS, SessionState.SignedOut, hosts).getFollows(actor = "did:plc:subject", cursor = null).isSuccess)
            assertEquals(listOf("public.test", "public.test"), hosts)
        }

    private fun repo(
        body: String,
        session: SessionState,
        hosts: MutableList<String> = mutableListOf(),
    ): DefaultProfileConnectionsRepository {
        val engine =
            MockEngine { request ->
                hosts += request.url.host
                respond(ByteReadChannel(body), HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
            }
        return DefaultProfileConnectionsRepository(
            xrpcClientProvider =
                if (session == SessionState.SignedOut) {
                    // A guest: no session, only the public AppView.
                    val publicClient = XrpcClient(baseUrl = "https://public.test", httpClient = HttpClient(engine), authProvider = NoAuth)
                    object : XrpcClientProvider {
                        override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                        override suspend fun reader(): XrpcClient = publicClient
                    }
                } else {
                    val client = XrpcClient(baseUrl = "https://test.invalid", httpClient = HttpClient(engine), authProvider = NoAuth)
                    object : XrpcClientProvider {
                        override suspend fun authenticated(): XrpcClient = client
                    }
                },
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state: StateFlow<SessionState> = MutableStateFlow(session)

                    override suspend fun refresh() = Unit
                },
            dispatcher = Dispatchers.Unconfined,
        )
    }

    private companion object {
        val SIGNED_IN = SessionState.SignedIn(handle = "me.test", did = "did:plc:me")

        const val SUBJECT = """{"did": "did:plc:subject", "handle": "subject.bsky.social"}"""

        const val ACCOUNTS = """[
            {"did": "did:plc:aaa", "handle": "alice.bsky.social"},
            {"did": "did:plc:carol", "handle": "carol.bsky.social", "labels": [{"src": "did:plc:carol", "uri": "at://did:plc:carol/app.bsky.actor.profile/self", "val": "!no-unauthenticated", "cts": "2026-01-01T00:00:00Z"}]}
        ]"""

        const val FOLLOWERS = """{"subject": $SUBJECT, "followers": $ACCOUNTS}"""

        const val FOLLOWS = """{"subject": $SUBJECT, "follows": $ACCOUNTS}"""
    }
}
