package net.kikin.nubecita.core.auth.di

import io.github.kikin81.atproto.runtime.XrpcError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import net.kikin.nubecita.core.analytics.ApiError
import net.kikin.nubecita.core.auth.XrpcFailureReporter
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AnonymousXrpcModuleTest {
    @Test
    fun `the anonymous client calls the public AppView with no credentials`() =
        runTest {
            val engine =
                MockEngine { respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json")) }
            val client =
                AnonymousXrpcModule.provideAnonymousXrpcClient(
                    httpClient = HttpClient(engine),
                    failureReporter = XrpcFailureReporter(RecordingAnalyticsClient()),
                )

            client.query(NSID, FeedParams(feed = "at://feed"), FeedParams.serializer(), JsonObject.serializer())

            val request = engine.requestHistory.single()
            assertEquals("public.api.bsky.app", request.url.host)
            assertEquals("https", request.url.protocol.name)
            assertNull(request.headers[HttpHeaders.Authorization])
            assertNull(request.headers["DPoP"])
        }

    @Test
    fun `a rate limit on the public AppView is reported as api_error`() =
        runTest {
            val analytics = RecordingAnalyticsClient()
            val engine =
                MockEngine {
                    respond(
                        content = """{"error":"RateLimitExceeded","message":"Rate Limit Exceeded"}""",
                        status = HttpStatusCode.TooManyRequests,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            val client =
                AnonymousXrpcModule.provideAnonymousXrpcClient(
                    httpClient = HttpClient(engine),
                    failureReporter = XrpcFailureReporter(analytics),
                )

            val thrown =
                runCatching {
                    client.query(NSID, FeedParams(feed = "at://feed"), FeedParams.serializer(), JsonObject.serializer())
                }.exceptionOrNull()

            assertTrue(thrown is XrpcError, "expected XrpcError, got $thrown")
            assertEquals(ApiError(endpoint = NSID, errorCode = "RateLimitExceeded", status = 429), analytics.events.single())
        }

    @Serializable
    private data class FeedParams(
        val feed: String,
    )

    private companion object {
        const val NSID = "app.bsky.feed.getFeed"
    }
}
