package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.posts.PostNotFoundException
import net.kikin.nubecita.core.posts.PostProjectionException
import net.kikin.nubecita.data.models.EmbedUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultPostRepositoryTest {
    @Test
    fun `success returns PostUi with three-image embed`() =
        runTest {
            val fixture = readFixture("getposts_with_three_images.json")
            val provider =
                FakeXrpcClientProvider {
                    XrpcClient(
                        baseUrl = "https://example.test",
                        httpClient = HttpClient(jsonMockEngine(fixture)),
                    )
                }
            val repo = DefaultPostRepository(provider, fakeSessionStateProvider(), UnconfinedTestDispatcher(testScheduler))

            val result = repo.getPost("at://did:plc:oky5czdrnfjpqslsw2a5iclo/app.bsky.feed.post/3mjko6vtdps2b")

            assertTrue(result.isSuccess, "expected success, got ${result.exceptionOrNull()}")
            val post = result.getOrThrow()
            val embed = post.embed
            assertTrue(embed is EmbedUi.Images, "expected Images embed, got ${embed::class.simpleName}")
            assertEquals(3, (embed as EmbedUi.Images).items.size)
        }

    @Test
    fun `empty posts list surfaces as PostNotFoundException`() =
        runTest {
            val fixture = readFixture("getposts_empty.json")
            val provider =
                FakeXrpcClientProvider {
                    XrpcClient(
                        baseUrl = "https://example.test",
                        httpClient = HttpClient(jsonMockEngine(fixture)),
                    )
                }
            val repo = DefaultPostRepository(provider, fakeSessionStateProvider(), UnconfinedTestDispatcher(testScheduler))

            val result = repo.getPost("at://did:plc:test/app.bsky.feed.post/missing")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is PostNotFoundException)
        }

    @Test
    fun `network failure surfaces as Result_failure`() =
        runTest {
            val provider =
                FakeXrpcClientProvider {
                    XrpcClient(
                        baseUrl = "https://example.test",
                        httpClient = HttpClient(MockEngine { throw IOException("simulated network failure") }),
                    )
                }
            val repo = DefaultPostRepository(provider, fakeSessionStateProvider(), UnconfinedTestDispatcher(testScheduler))

            val result = repo.getPost("at://did:plc:test/app.bsky.feed.post/anything")

            assertTrue(result.isFailure)
            assertNotNull(result.exceptionOrNull())
        }

    @Test
    fun `no authenticated session surfaces NoSessionException`() =
        runTest {
            val provider =
                FakeXrpcClientProvider { throw NoSessionException() }
            val repo = DefaultPostRepository(provider, fakeSessionStateProvider(), UnconfinedTestDispatcher(testScheduler))

            val result = repo.getPost("at://did:plc:test/app.bsky.feed.post/anything")

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is NoSessionException)
        }

    @Test
    fun `only a signed-out reader is refused a post whose author asks for signed-in viewers`() =
        runTest {
            val uri = "at://did:plc:carol/app.bsky.feed.post/s1"
            val body =
                """
                {"posts": [{"uri": "$uri", "cid": "bafyreitestcidvalue", "indexedAt": "2026-01-01T00:00:00Z",
                  "author": {"did": "did:plc:carol", "handle": "carol.test", "labels": [{"src": "did:plc:carol", "uri": "at://did:plc:carol/app.bsky.actor.profile/self", "val": "!no-unauthenticated", "cts": "2026-01-01T00:00:00Z"}]},
                  "record": {"${'$'}type": "app.bsky.feed.post", "text": "hello", "createdAt": "2026-01-01T00:00:00Z"}}]}
                """.trimIndent()
            val repo = { session: SessionState ->
                DefaultPostRepository(
                    FakeXrpcClientProvider { XrpcClient(baseUrl = "https://example.test", httpClient = HttpClient(jsonMockEngine(body))) },
                    fakeSessionStateProvider(session),
                    UnconfinedTestDispatcher(testScheduler),
                )
            }

            assertTrue(repo(SessionState.SignedOut).getPost(uri).exceptionOrNull() is PostProjectionException)
            assertEquals(uri, repo(SessionState.Loading).getPost(uri).getOrThrow().id)
            assertEquals(uri, repo(SessionState.SignedIn(handle = "reader.test", did = "did:plc:reader")).getPost(uri).getOrThrow().id)
        }

    @Test
    fun `a guest reads a post from the public AppView`() =
        runTest {
            val uri = "at://did:plc:carol/app.bsky.feed.post/s1"
            val body =
                """
                {"posts": [{"uri": "$uri", "cid": "bafyreitestcidvalue", "indexedAt": "2026-01-01T00:00:00Z",
                  "author": {"did": "did:plc:carol", "handle": "carol.test"},
                  "record": {"${'$'}type": "app.bsky.feed.post", "text": "hello", "createdAt": "2026-01-01T00:00:00Z"}}]}
                """.trimIndent()
            val hosts = mutableListOf<String>()
            val engine =
                MockEngine { request ->
                    hosts += request.url.host
                    respond(ByteReadChannel(body), HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
                }
            val guest =
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                    override suspend fun reader(): XrpcClient = XrpcClient(baseUrl = "https://public.test", httpClient = HttpClient(engine))
                }
            val repo = DefaultPostRepository(guest, fakeSessionStateProvider(SessionState.SignedOut), UnconfinedTestDispatcher(testScheduler))

            assertEquals(uri, repo.getPost(uri).getOrThrow().id)
            assertEquals(listOf("public.test"), hosts)
        }

    private fun readFixture(name: String): String {
        val classLoader = checkNotNull(this::class.java.classLoader) { "test class loader missing" }
        return requireNotNull(classLoader.getResourceAsStream("fixtures/$name")) {
            "fixture $name not found on test classpath"
        }.bufferedReader().use { it.readText() }
    }

    private fun jsonMockEngine(body: String): MockEngine =
        MockEngine { _ ->
            respond(
                content = ByteReadChannel(body),
                status = HttpStatusCode.OK,
                headers = headersOf("Content-Type", "application/json"),
            )
        }
}

private class FakeXrpcClientProvider(
    private val factory: () -> XrpcClient,
) : XrpcClientProvider {
    override suspend fun authenticated(): XrpcClient = factory()
}

/**
 * Minimal [SessionStateProvider] for projection tests: only `state.value` is
 * read (via `viewerDidOrNull`), and `isSelfHosted` is interface-derived.
 *
 * @param did the signed-in DID, or null for a signed-out session.
 */
private fun fakeSessionStateProvider(did: String? = null): SessionStateProvider =
    object : SessionStateProvider {
        override val state: StateFlow<SessionState> =
            MutableStateFlow(
                did?.let { SessionState.SignedIn(handle = "tester.bsky.social", did = it) }
                    ?: SessionState.SignedOut,
            )

        // No-op: these tests never re-drive the session, they only read
        // state.value through viewerDidOrNull.
        override suspend fun refresh() = Unit
    }

/** As [fakeSessionStateProvider], for a state the DID overload cannot express ([SessionState.Loading]). */
private fun fakeSessionStateProvider(session: SessionState): SessionStateProvider =
    object : SessionStateProvider {
        override val state: StateFlow<SessionState> = MutableStateFlow(session)

        override suspend fun refresh() = Unit
    }
