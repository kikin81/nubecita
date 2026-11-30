package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftPost
import io.github.kikin81.atproto.runtime.XrpcClient
import io.github.kikin81.atproto.runtime.XrpcError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

internal class XrpcDraftRemoteTest {
    private val requests = mutableListOf<HttpRequestData>()

    @Test
    fun `list asks getDrafts for the limit and cursor and maps the page`() =
        runTest {
            val remote =
                remote(
                    """
                    {"cursor":"next","drafts":[{"id":"3mdraft000001a","createdAt":"2026-11-29T12:00:00Z","updatedAt":"2026-11-29T12:05:00Z",
                    "draft":{"posts":[{"text":"hello"}],"deviceId":"abc"}}]}
                    """.trimIndent(),
                )

            val page = remote.list(cursor = "c1", limit = 100)

            val request = requests.single()
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/xrpc/app.bsky.draft.getDrafts", request.url.encodedPath)
            assertEquals("100", request.url.parameters["limit"])
            assertEquals("c1", request.url.parameters["cursor"])
            assertEquals("next", page.cursor)
            assertEquals(
                "3mdraft000001a",
                page.drafts
                    .single()
                    .id.raw,
            )
            assertEquals(
                "hello",
                page.drafts
                    .single()
                    .draft.posts
                    .single()
                    .text,
            )
        }

    @Test
    fun `list sends no cursor for the first page`() =
        runTest {
            remote("""{"drafts":[]}""").list(cursor = null, limit = 100)

            assertEquals(null, requests.single().url.parameters["cursor"])
        }

    @Test
    fun `create posts the draft and returns its id`() =
        runTest {
            val id = remote("""{"id":"3mdraft000002b"}""").create(Draft(deviceId = "abc", posts = listOf(DraftPost(text = "hi"))))

            val request = requests.single()
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/xrpc/app.bsky.draft.createDraft", request.url.encodedPath)
            val draft = request.jsonBody()["draft"]?.jsonObject ?: error("no draft in the body")
            assertEquals("abc", draft["deviceId"]?.jsonPrimitive?.content)
            assertEquals(
                "hi",
                draft["posts"]
                    ?.jsonArray
                    ?.single()
                    ?.jsonObject
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.content,
            )
            assertEquals("3mdraft000002b", id)
        }

    @Test
    fun `update posts a draft with its id`() =
        runTest {
            remote("").update(id = "3mdraft000002b", draft = Draft(posts = listOf(DraftPost(text = "edited"))))

            val request = requests.single()
            assertEquals("/xrpc/app.bsky.draft.updateDraft", request.url.encodedPath)
            val draftWithId = request.jsonBody()["draft"]?.jsonObject ?: error("no draft in the body")
            assertEquals("3mdraft000002b", draftWithId["id"]?.jsonPrimitive?.content)
            assertEquals(
                "edited",
                draftWithId["draft"]
                    ?.jsonObject
                    ?.get("posts")
                    ?.jsonArray
                    ?.single()
                    ?.jsonObject
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.content,
            )
        }

    @Test
    fun `delete posts the id`() =
        runTest {
            remote("").delete("3mdraft000002b")

            val request = requests.single()
            assertEquals("/xrpc/app.bsky.draft.deleteDraft", request.url.encodedPath)
            assertEquals("3mdraft000002b", request.jsonBody()["id"]?.jsonPrimitive?.content)
        }

    @Test
    fun `the draft limit surfaces as an XrpcError named DraftLimitReached`() =
        runTest {
            val remote = remote("""{"error":"DraftLimitReached","message":"too many drafts"}""", HttpStatusCode.BadRequest)

            val error = assertThrows<XrpcError> { remote.create(Draft(posts = listOf(DraftPost(text = "x")))) }

            assertEquals("DraftLimitReached", error.errorName)
        }

    private fun remote(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): XrpcDraftRemote {
        val engine =
            MockEngine { request ->
                requests += request
                respond(content = ByteReadChannel(body), status = status, headers = headersOf("Content-Type", "application/json"))
            }
        return XrpcDraftRemote(
            object : XrpcClientProvider {
                override suspend fun authenticated() = XrpcClient(baseUrl = "https://example.test", httpClient = HttpClient(engine))
            },
        )
    }

    private suspend fun HttpRequestData.jsonBody() = Json.parseToJsonElement(body.toByteArray().decodeToString()).jsonObject
}
