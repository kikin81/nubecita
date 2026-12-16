package net.kikin.nubecita.core.feeds

import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.XrpcClientProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * Which client each [DefaultFeedsDataSource] call uses, with the provider wired
 * as it is for a signed-out reader: `authenticated()` has no session to give
 * and `reader()` hands out the public AppView.
 */
internal class FeedsDataSourceClientTest {
    private val requests = mutableListOf<Url>()

    private val generatorsBody =
        """
        {"feeds":[{"uri":"at://did:plc:gen/app.bsky.feed.generator/cats","cid":"bafyreid27zk7lbis4zw5fz4podbvbs4fc5ivwji3dmrwa6zggnj4bnd57u",
        "did":"did:web:gen.example","creator":{"did":"did:plc:gen","handle":"gen.example"},
        "displayName":"Cats","indexedAt":"2026-12-16T12:00:00.000Z"}]}
        """.trimIndent()

    private val guestProvider =
        object : XrpcClientProvider {
            override suspend fun authenticated(): XrpcClient = throw NoSessionException()

            override suspend fun reader(): XrpcClient {
                val engine =
                    MockEngine { request ->
                        requests += request.url
                        respond(content = generatorsBody, headers = headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                return XrpcClient("https://public.test", HttpClient(engine))
            }
        }

    @Test
    fun `generator metadata is read from the public client when signed out`() =
        runTest {
            val metas = DefaultFeedsDataSource(guestProvider).getFeedGenerators(listOf("at://did:plc:gen/app.bsky.feed.generator/cats"))

            assertEquals(listOf("Cats"), metas.map(GeneratorMeta::displayName))
            assertEquals(listOf("public.test"), requests.map(Url::host))
            assertTrue(requests.single().encodedPath.endsWith("app.bsky.feed.getFeedGenerators"))
        }

    @Test
    fun `saved feeds still need the session`() =
        runTest {
            // getPreferences is personal; the public AppView refuses it, and a
            // guest must not reach it through reader().
            assertThrows<NoSessionException> { DefaultFeedsDataSource(guestProvider).getSavedFeedItems() }
            assertTrue(requests.isEmpty())
        }
}
