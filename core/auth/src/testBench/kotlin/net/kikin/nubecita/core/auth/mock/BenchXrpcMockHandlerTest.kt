package net.kikin.nubecita.core.auth.mock

import android.content.res.AssetManager
import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.io.FileNotFoundException

/**
 * Routes real requests through a `MockEngine` backed by the committed fixtures,
 * so a request shape the production repositories send is proven to reach the
 * file meant for it.
 */
class BenchXrpcMockHandlerTest {
    private val assetRoot = File("src/bench/assets")
    private val opened = mutableListOf<String>()
    private val assets =
        mockk<AssetManager> {
            every { open(any()) } answers {
                val file = File(assetRoot, firstArg<String>())
                if (!file.isFile) throw FileNotFoundException(firstArg<String>())
                opened += firstArg<String>()
                file.inputStream()
            }
        }
    private val handler = BenchXrpcMockHandler(assets)
    private val client = HttpClient(MockEngine { request -> handler.handle(this, request) })

    @BeforeEach
    fun quietLog() {
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.d(any(), any<String>()) } returns 0
        every { Log.isLoggable(any(), any()) } returns false
    }

    @AfterEach
    fun restoreLog() = unmockkStatic(Log::class)

    @AfterEach
    fun restoreFixtureSet() {
        BenchFixtureSet.current = BenchFixtureSet.Default
    }

    private suspend fun get(pathAndQuery: String): HttpResponse = client.get("https://bench.nubecita.invalid/xrpc/$pathAndQuery")

    private suspend fun served(pathAndQuery: String): String {
        opened.clear()
        val response = get(pathAndQuery)
        assertEquals(HttpStatusCode.OK, response.status, pathAndQuery)
        assertEquals("application/json", response.headers["Content-Type"])
        return opened.last()
    }

    @Test
    fun `the marketing scenario is served from its own fixtures, and switching back restores the default ones`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            assertEquals("xrpc-marketing/app.bsky.feed.getTimeline.json", served("app.bsky.feed.getTimeline"))
            assertEquals(
                "xrpc-marketing/app.bsky.unspecced.getPostThreadV2/ridgewalk2357.json",
                served("app.bsky.unspecced.getPostThreadV2?anchor=at://did:plc:mkjess/app.bsky.feed.post/ridgewalk2357"),
            )

            BenchFixtureSet.current = BenchFixtureSet.Default
            assertEquals("xrpc/app.bsky.feed.getTimeline.json", served("app.bsky.feed.getTimeline"))
        }

    @Test
    fun `a thread is served by its anchor's record key`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.unspecced.getPostThreadV2/ridgewalk2357.json",
                served("app.bsky.unspecced.getPostThreadV2?anchor=at%3A%2F%2Fdid%3Aplc%3Abenchjess%2Fapp.bsky.feed.post%2Fridgewalk2357&above=true"),
            )
        }

    @Test
    fun `a handle-based anchor reaches the same thread`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.unspecced.getPostThreadV2/ridgewalk2357.json",
                served("app.bsky.unspecced.getPostThreadV2?anchor=at%3A%2F%2Fjess.trails%2Fapp.bsky.feed.post%2Fridgewalk2357"),
            )
        }

    @Test
    fun `the older thread read is served by its post's record key`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.feed.getPostThread/vid-4-lyra.json",
                served("app.bsky.feed.getPostThread?uri=at%3A%2F%2Fdid%3Aplc%3Abenchvideo%2Fapp.bsky.feed.post%2Fvid-4-lyra&depth=6"),
            )
            assertEquals(
                "xrpc/app.bsky.feed.getPostThread.json",
                served("app.bsky.feed.getPostThread?uri=at%3A%2F%2Fdid%3Aplc%3Abenchvideo%2Fapp.bsky.feed.post%2Fvid-1-hugo"),
            )
        }

    @Test
    fun `a post with no thread of its own gets the endpoint's default`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.unspecced.getPostThreadV2.json",
                served("app.bsky.unspecced.getPostThreadV2?anchor=at%3A%2F%2Fdid%3Aplc%3Anobody%2Fapp.bsky.feed.post%2Fnofixture"),
            )
        }

    @Test
    fun `a timeline catch-up is not answered with the first page`() =
        runTest {
            assertEquals("xrpc/app.bsky.feed.getTimeline.json", served("app.bsky.feed.getTimeline?limit=30"))
            assertEquals("xrpc/app.bsky.feed.getTimeline/since.json", served("app.bsky.feed.getTimeline?limit=30&since=bench-start-cursor-0001"))
        }

    @Test
    fun `a generator feed is served by its record key, an unknown one by the default`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.feed.getFeed/whats-hot.json",
                served("app.bsky.feed.getFeed?feed=at%3A%2F%2Fdid%3Aplc%3Az72i7hdynmk6r22z27h6tvur%2Fapp.bsky.feed.generator%2Fwhats-hot"),
            )
            assertEquals(
                "xrpc/app.bsky.feed.getFeed.json",
                served("app.bsky.feed.getFeed?feed=at%3A%2F%2Fdid%3Aplc%3Aany%2Fapp.bsky.feed.generator%2Fsomething-else"),
            )
        }

    @Test
    fun `an author feed is chosen by its filter, not by its actor`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.feed.getAuthorFeed/posts_with_media.json",
                served("app.bsky.feed.getAuthorFeed?actor=did%3Aplc%3Abenchnubecita0000000000000&filter=posts_with_media"),
            )
        }

    @Test
    fun `a profile is served by did and by handle, and a stranger gets the default`() =
        runTest {
            assertEquals(
                "xrpc/app.bsky.actor.getProfile/did_plc_benchnubecita0000000000000.json",
                served("app.bsky.actor.getProfile?actor=did%3Aplc%3Abenchnubecita0000000000000"),
            )
            assertEquals(
                "xrpc/app.bsky.actor.getProfile/bench.nubecita.app.json",
                served("app.bsky.actor.getProfile?actor=bench.nubecita.app"),
            )
            assertEquals("xrpc/app.bsky.actor.getProfile.json", served("app.bsky.actor.getProfile?actor=did%3Aplc%3Asomeoneelse"))
        }

    @Test
    fun `a record is served by its record key`() =
        runTest {
            assertEquals(
                "xrpc/com.atproto.repo.getRecord/self.json",
                served("com.atproto.repo.getRecord?repo=did%3Aplc%3Abenchnubecita0000000000000&collection=app.bsky.actor.profile&rkey=self"),
            )
        }

    @Test
    fun `a procedure is acknowledged`() =
        runTest {
            val response = client.post("https://bench.nubecita.invalid/xrpc/com.atproto.repo.createRecord")
            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(response.bodyAsText().contains("\"uri\""))
        }

    @Test
    fun `an endpoint with no fixture is an XRPC error, not a hang or a crash`() =
        runTest {
            val response = get("app.bsky.notification.listNotifications?limit=30")
            assertEquals(HttpStatusCode.NotImplemented, response.status)
            assertTrue(response.bodyAsText().contains("MethodNotImplemented"))
        }

    @Test
    fun `nothing outside the fixture directory can be named`() =
        runTest {
            opened.clear()
            assertEquals(HttpStatusCode.NotImplemented, get("..%2F..%2Fsecret").status)
            assertEquals(HttpStatusCode.NotImplemented, get("app.bsky.feed..getTimeline").status)
            // A key is one path segment with every unsafe character replaced.
            assertEquals("xrpc/app.bsky.actor.getProfile.json", served("app.bsky.actor.getProfile?actor=..%5C..%5Csecret"))
            assertTrue(opened.none { ".." in it.removePrefix("xrpc/app.bsky.actor.getProfile/") && "/../" in it }, opened.toString())
        }
}
