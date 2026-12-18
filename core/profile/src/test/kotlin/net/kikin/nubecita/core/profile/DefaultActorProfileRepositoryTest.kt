package net.kikin.nubecita.core.profile

import io.github.kikin81.atproto.app.bsky.actor.ProfileViewDetailed
import io.github.kikin81.atproto.app.bsky.actor.ViewerState
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Handle
import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.Uri
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * Splits the projection logic (verified directly via [toActorProfile])
 * from the repository's coroutine + error-handling shell. Booting a
 * real [io.github.kikin81.atproto.runtime.XrpcClient] in a unit test
 * is heavy and brittle (forging HTTP responses), so the success path
 * is exercised at the mapper layer and the repo test is scoped to the
 * `runCatching → Result.failure` shell.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultActorProfileRepositoryTest {
    @Test
    fun `toActorProfile unwraps wire raws into the slim projection`() {
        val response =
            ProfileViewDetailed(
                did = Did("did:plc:alice"),
                handle = Handle("alice.bsky.social"),
                displayName = "Alice Anderson",
                avatar = Uri("https://cdn.example/alice.jpg"),
            )

        val projected = response.toActorProfile()

        assertEquals("did:plc:alice", projected.did)
        assertEquals("alice.bsky.social", projected.handle)
        assertEquals("Alice Anderson", projected.displayName)
        assertEquals("https://cdn.example/alice.jpg", projected.avatarUrl)
    }

    @Test
    fun `toActorProfile maps followsCount and the viewer's follow`() {
        val response =
            ProfileViewDetailed(
                did = Did("did:plc:alice"),
                handle = Handle("alice.bsky.social"),
                followsCount = 3,
                viewer = ViewerState(following = AtUri("at://did:plc:me/app.bsky.graph.follow/1")),
            )

        val projected = response.toActorProfile()

        assertEquals(3L, projected.followsCount)
        assertEquals("at://did:plc:me/app.bsky.graph.follow/1", projected.viewerFollowingUri)
    }

    @Test
    fun `toActorProfile keeps an absent followsCount as null, never 0`() {
        val projected = ProfileViewDetailed(did = Did("did:plc:alice"), handle = Handle("alice.bsky.social")).toActorProfile()

        assertNull(projected.followsCount)
        assertNull(projected.viewerFollowingUri)
    }

    @Test
    fun `toActorProfile collapses blank displayName to null`() {
        // takeUnless { isBlank } unwraps whitespace-only values so the
        // UI layer can treat null uniformly as "no name" without a
        // second isBlank() check.
        val response =
            ProfileViewDetailed(
                did = Did("did:plc:bob"),
                handle = Handle("bob.bsky.social"),
                displayName = "   ",
                avatar = null,
            )

        val projected = response.toActorProfile()

        assertNull(projected.displayName)
        assertNull(projected.avatarUrl)
    }

    @Test
    fun `toActorProfile preserves a null displayName as null`() {
        val response =
            ProfileViewDetailed(
                did = Did("did:plc:carol"),
                handle = Handle("carol.bsky.social"),
                displayName = null,
                avatar = null,
            )

        val projected = response.toActorProfile()

        assertNull(projected.displayName)
        assertNull(projected.avatarUrl)
    }

    @Test
    fun `fetchProfile wraps thrown auth exceptions in Result_failure`() =
        runTest {
            // When XrpcClientProvider.reader() throws (a refresh failure, a
            // session that ends mid-call, etc.), the repo's runCatching captures it
            // and surfaces it through Result.failure. The .onFailure side
            // effect logs only throwable.javaClass.name (PII redaction);
            // that's not directly observable here, but the Result outcome
            // is.
            val provider =
                mockk<XrpcClientProvider> {
                    coEvery { reader() } throws IOException("net down")
                }
            val repo =
                DefaultActorProfileRepository(
                    xrpcClientProvider = provider,
                    sessionStateProvider = sessionOf(SessionState.SignedIn(handle = "me.test", did = "did:plc:me")),
                    dispatcher = UnconfinedTestDispatcher(),
                )

            val result = repo.fetchProfile("did:plc:bob")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun `fetchProfile refuses only a signed-out reader an account that asks for signed-in viewers`() =
        runTest {
            val fetch: suspend (SessionState) -> Result<ActorProfile> = { session ->
                val engine =
                    MockEngine {
                        respond(
                            ByteReadChannel(SIGNED_IN_ONLY_PROFILE_JSON),
                            HttpStatusCode.OK,
                            headersOf("Content-Type", ContentType.Application.Json.toString()),
                        )
                    }
                val client = XrpcClient(baseUrl = "https://test.invalid", httpClient = HttpClient(engine), authProvider = NoAuth)
                DefaultActorProfileRepository(
                    xrpcClientProvider =
                        object : XrpcClientProvider {
                            override suspend fun authenticated(): XrpcClient = client
                        },
                    sessionStateProvider = sessionOf(session),
                    dispatcher = UnconfinedTestDispatcher(testScheduler),
                ).fetchProfile("carol.test")
            }

            assertTrue(fetch(SessionState.SignedOut).exceptionOrNull() is SignedInOnlyProfileException)
            assertEquals("did:plc:carol", fetch(SessionState.Loading).getOrThrow().did)
            assertEquals("did:plc:carol", fetch(SessionState.SignedIn(handle = "me.test", did = "did:plc:me")).getOrThrow().did)
        }

    @Test
    fun `a guest reads a profile from the public AppView`() =
        runTest {
            val hosts = mutableListOf<String>()
            val engine =
                MockEngine { request ->
                    hosts += request.url.host
                    respond(
                        ByteReadChannel("""{"did":"did:plc:carol","handle":"carol.test","followersCount":3}"""),
                        HttpStatusCode.OK,
                        headersOf("Content-Type", ContentType.Application.Json.toString()),
                    )
                }
            val repo =
                DefaultActorProfileRepository(
                    xrpcClientProvider =
                        object : XrpcClientProvider {
                            override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                            override suspend fun reader(): XrpcClient = XrpcClient(baseUrl = "https://public.test", httpClient = HttpClient(engine), authProvider = NoAuth)
                        },
                    sessionStateProvider = sessionOf(SessionState.SignedOut),
                    dispatcher = UnconfinedTestDispatcher(testScheduler),
                )

            val profile = repo.fetchProfile("carol.test").getOrThrow()

            assertEquals("did:plc:carol", profile.did)
            assertEquals(listOf("public.test"), hosts)
        }

    private fun sessionOf(session: SessionState): SessionStateProvider =
        object : SessionStateProvider {
            override val state: StateFlow<SessionState> = MutableStateFlow(session)

            override suspend fun refresh() = Unit
        }

    private companion object {
        const val SIGNED_IN_ONLY_PROFILE_JSON =
            """{"did":"did:plc:carol","handle":"carol.test","labels":[{"src":"did:plc:carol","uri":"at://did:plc:carol/app.bsky.actor.profile/self","val":"!no-unauthenticated","cts":"2026-01-01T00:00:00Z"}]}"""
    }
}
