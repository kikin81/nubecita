package net.kikin.nubecita.core.postinteractions.internal

import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultSubscriptionRepositoryTest {
    private val viewerDid = "did:plc:viewer123"
    private val publication = "at://did:plc:fake/site.standard.publication/1"
    private val subscription = AtUri("at://$viewerDid/site.standard.graph.subscription/3lksub")

    @Test
    fun `subscribe creates a subscription to the publication in the viewer's repo`() =
        runTest {
            val capture = SubscriptionRecordingEngine.respondingWith(createRecordResponseJson(subscription, Cid("bafyreiasub")))

            assertEquals(Result.success(subscription.raw), newRepository(capture.engine).subscribe(publication))

            assertEquals(
                "/xrpc/com.atproto.repo.createRecord",
                capture.requests
                    .single()
                    .url.encodedPath,
            )
            val body = jsonObjectBody(capture.bodies.single())
            assertEquals("site.standard.graph.subscription", body["collection"]!!.jsonPrimitive.content)
            assertEquals(viewerDid, body["repo"]!!.jsonPrimitive.content)
            val record = body["record"]!!.jsonObject
            assertEquals(setOf("\$type", "publication", "createdAt"), record.keys)
            assertEquals("site.standard.graph.subscription", record["\$type"]!!.jsonPrimitive.content)
            assertEquals(publication, record["publication"]!!.jsonPrimitive.content)
            assertTrue(record["createdAt"]!!.jsonPrimitive.content.contains('T'))
        }

    @Test
    fun `unsubscribe deletes that subscription`() =
        runTest {
            val capture = SubscriptionRecordingEngine.respondingWith(deleteRecordResponseJson())

            assertTrue(newRepository(capture.engine).unsubscribe(subscription.raw).isSuccess)

            assertEquals(
                "/xrpc/com.atproto.repo.deleteRecord",
                capture.requests
                    .single()
                    .url.encodedPath,
            )
            val body = jsonObjectBody(capture.bodies.single())
            assertEquals("site.standard.graph.subscription", body["collection"]!!.jsonPrimitive.content)
            assertEquals(viewerDid, body["repo"]!!.jsonPrimitive.content)
            assertEquals("3lksub", body["rkey"]!!.jsonPrimitive.content)
        }

    @Test
    fun `a refused write is a failure`() =
        runTest {
            val repository = newRepository(MockEngine { respondError(HttpStatusCode.InternalServerError) })

            assertTrue(repository.subscribe(publication).isFailure)
            assertTrue(repository.unsubscribe(subscription.raw).isFailure)
        }

    @Test
    fun `subscribe without a session sends nothing`() =
        runTest {
            val capture = SubscriptionRecordingEngine.respondingWith(createRecordResponseJson(subscription, Cid("bafyreiasub")))

            val result = newRepository(capture.engine, SessionState.SignedOut).subscribe(publication)

            assertTrue(result.exceptionOrNull() is NoSessionException)
            assertTrue(capture.requests.isEmpty())
        }

    private fun TestScope.newRepository(
        engine: MockEngine,
        session: SessionState = SessionState.SignedIn(handle = "viewer.test", did = viewerDid),
    ) = DefaultSubscriptionRepository(
        xrpcClientProvider = SubscriptionStaticXrpcClientProvider(XrpcClient(baseUrl = "https://pds.example.test", httpClient = HttpClient(engine))),
        sessionStateProvider = SubscriptionFakeSessionStateProvider(session),
        dispatcher = UnconfinedTestDispatcher(testScheduler),
    )

    private fun jsonObjectBody(body: String) = Json.parseToJsonElement(body).jsonObject

    private fun createRecordResponseJson(
        uri: AtUri,
        cid: Cid,
    ): String =
        """
        {"uri":"${uri.raw}","cid":"${cid.raw}","commit":null,"validationStatus":"valid"}
        """.trimIndent()

    private fun deleteRecordResponseJson(): String =
        """
        {"commit":null}
        """.trimIndent()
}

/**
 * Captures every request the [MockEngine] receives so tests can assert URL +
 * body shape. Mirrors the recorder in DefaultFollowRepositoryTest.
 */
private class SubscriptionRecordingEngine private constructor(
    val engine: MockEngine,
    val requests: List<HttpRequestData>,
    val bodies: List<String>,
) {
    companion object {
        fun respondingWith(body: String): SubscriptionRecordingEngine {
            val capturedRequests = mutableListOf<HttpRequestData>()
            val capturedBodies = mutableListOf<String>()
            val engine =
                MockEngine { request ->
                    capturedRequests += request
                    capturedBodies += (request.body as? TextContent)?.text.orEmpty()
                    respond(
                        content = ByteReadChannel(body),
                        status = HttpStatusCode.OK,
                        headers = headersOf("Content-Type", "application/json"),
                    )
                }
            return SubscriptionRecordingEngine(
                engine = engine,
                requests = capturedRequests,
                bodies = capturedBodies,
            )
        }
    }
}

private class SubscriptionStaticXrpcClientProvider(
    private val client: XrpcClient,
) : XrpcClientProvider {
    override suspend fun authenticated(): XrpcClient = client
}

private class SubscriptionFakeSessionStateProvider(
    initial: SessionState,
) : SessionStateProvider {
    override val state: StateFlow<SessionState> = MutableStateFlow(initial)

    override suspend fun refresh() {
        // no-op; tests pin the session state at construction
    }
}
