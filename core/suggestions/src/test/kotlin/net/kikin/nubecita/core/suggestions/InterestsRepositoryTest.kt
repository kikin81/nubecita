package net.kikin.nubecita.core.suggestions

import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class InterestsRepositoryTest {
    private val savedFeeds =
        """{"${'$'}type":"app.bsky.actor.defs#savedFeedsPrefV2","items":[{"id":"1","type":"timeline","value":"following","pinned":true}]}"""
    private val contentLabel =
        """{"${'$'}type":"app.bsky.actor.defs#contentLabelPref","label":"gore","visibility":"warn"}"""
    private val oldInterests = """{"${'$'}type":"app.bsky.actor.defs#interestsPref","tags":["news"]}"""

    @Test
    fun `saveInterests replaces existing interestsPref and keeps others verbatim`() =
        runTest {
            val (engine, repo) = newRepo(listOf(savedFeeds, contentLabel, oldInterests))

            repo.saveInterests(listOf("art", "tech")).getOrThrow()

            val written = writtenPreferences(engine)
            assertEquals(3, written.size)
            assertEquals(Json.parseToJsonElement(savedFeeds), written[0])
            assertEquals(Json.parseToJsonElement(contentLabel), written[1])
            val interests = written.single { it.jsonObject["\$type"]?.jsonPrimitive?.content == "app.bsky.actor.defs#interestsPref" }
            assertEquals(
                listOf("art", "tech"),
                interests.jsonObject
                    .getValue("tags")
                    .jsonArray
                    .map { it.jsonPrimitive.content },
            )
        }

    @Test
    fun `saveInterests appends when absent`() =
        runTest {
            val (engine, repo) = newRepo(listOf(savedFeeds))

            repo.saveInterests(listOf("art")).getOrThrow()

            val written = writtenPreferences(engine)
            assertEquals(2, written.size)
            assertEquals("app.bsky.actor.defs#interestsPref", written[1].jsonObject["\$type"]?.jsonPrimitive?.content)
        }

    @Test
    fun `saveInterests with no tags does not write`() =
        runTest {
            val (engine, repo) = newRepo(listOf(savedFeeds))

            assertTrue(repo.saveInterests(emptyList()).isSuccess)
            assertTrue(engine.requestHistory.isEmpty())
        }

    @Test
    fun `InterestTags has the 24 tags in order`() {
        assertEquals(
            listOf(
                "animals",
                "art",
                "books",
                "comedy",
                "comics",
                "culture",
                "dev",
                "education",
                "finance",
                "food",
                "gaming",
                "journalism",
                "movies",
                "music",
                "nature",
                "news",
                "pets",
                "photography",
                "politics",
                "science",
                "sports",
                "tech",
                "tv",
                "writers",
            ),
            InterestTags.ALL,
        )
    }

    private suspend fun writtenPreferences(engine: MockEngine): List<JsonObject> {
        val put = engine.requestHistory.single { it.method == HttpMethod.Post }
        val body = Json.parseToJsonElement((put.body as TextContent).text).jsonObject
        return (body.getValue("preferences") as JsonArray).map { it.jsonObject }
    }

    private fun newRepo(preferences: List<String>): Pair<MockEngine, DefaultInterestsRepository> {
        val engine =
            MockEngine { request ->
                val body = if (request.method == HttpMethod.Get) """{"preferences":[${preferences.joinToString(",")}]}""" else "{}"
                respond(ByteReadChannel(body), HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
            }
        val client = XrpcClient("https://test.invalid", HttpClient(engine), authProvider = NoAuth)
        val repo =
            DefaultInterestsRepository(
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = client
                },
                kotlinx.coroutines.Dispatchers.Unconfined,
            )
        return engine to repo
    }
}
