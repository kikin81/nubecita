package net.kikin.nubecita.core.videofeed

import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AuthorVideoSourceTest {
    @Test
    fun request_usesPostsWithVideoFilterAndActor() {
        val request = authorVideoFeedRequest(actor = "did:plc:abc", cursor = null)
        assertEquals("posts_with_video", request.filter)
        assertEquals("did:plc:abc", request.actor.raw)
        assertEquals(30L, request.limit)
        assertNull(request.cursor)
    }

    @Test
    fun request_threadsCursor() {
        val request = authorVideoFeedRequest(actor = "did:plc:abc", cursor = "page2")
        assertEquals("page2", request.cursor)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a guest gets an author's videos from the public AppView`() =
        runTest {
            val hosts = mutableListOf<String>()
            val engine =
                MockEngine { request ->
                    hosts += request.url.host
                    respond("""{"feed": []}""", HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
                }
            val guest =
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                    override suspend fun reader(): XrpcClient = XrpcClient(baseUrl = "https://public.test", httpClient = HttpClient(engine))
                }
            val session =
                object : SessionStateProvider {
                    override val state = MutableStateFlow<SessionState>(SessionState.SignedOut)

                    override suspend fun refresh() = Unit
                }

            val page = AuthorVideoSource("did:plc:abc", guest, session, UnconfinedTestDispatcher(testScheduler)).loadPage(cursor = null)

            assertEquals(emptyList<Any>(), page.getOrThrow().items)
            assertEquals(listOf("public.test"), hosts)
        }
}
