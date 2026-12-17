package net.kikin.nubecita.core.suggestions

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
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.moderation.ContentLabel
import net.kikin.nubecita.core.moderation.LabelVisibility
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.core.profile.NubecitaAccount
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class DefaultSuggestionsRepositoryTest {
    private val viewerDid = "did:plc:viewer"
    private var languages = listOf("en", "es")
    private var moderationPrefs = ModerationPrefs.DEFAULT

    @Test
    fun `onboarding request carries topics header when tags selected`() =
        runTest {
            val (engine, repo) = newRepo { usersJson(account("did:plc:a")) }

            repo.onboardingAccounts(topics = listOf("art", "tech"), limit = 8)

            val request = engine.requestHistory.single()
            assertEquals("art,tech", request.headers["x-atproto-bsky-topics"])
            assertEquals("en,es", request.headers["Accept-Language"])
            assertEquals("/xrpc/app.bsky.unspecced.getSuggestedOnboardingUsers", request.url.encodedPath)
            assertEquals("8", request.url.parameters["limit"])
        }

    @Test
    fun `omits topics header when no tags`() =
        runTest {
            val (engine, repo) = newRepo { usersJson(account("did:plc:a")) }

            repo.onboardingAccounts(topics = emptyList(), limit = 8)

            assertNull(engine.requestHistory.single().headers["x-atproto-bsky-topics"])
        }

    @Test
    fun `onboarding request never sends category`() =
        runTest {
            val (engine, repo) = newRepo { usersJson(account("did:plc:a")) }

            repo.onboardingAccounts(topics = listOf("art"), limit = 8)

            assertFalse(
                engine.requestHistory
                    .single()
                    .url.parameters
                    .contains("category"),
            )
        }

    @Test
    fun `filters self, nubecita, already-followed and warn-labelled accounts`() =
        runTest {
            moderationPrefs = ModerationPrefs.DEFAULT.copy(visibilities = mapOf(ContentLabel.entries.first() to LabelVisibility.WARN))
            val labelled = ContentLabel.entries.first().value
            val (_, repo) =
                newRepo {
                    usersJson(
                        account("did:plc:keep"),
                        account(viewerDid),
                        account(NubecitaAccount.DID),
                        account("did:plc:followed", viewer = """{"following":"at://did:plc:viewer/app.bsky.graph.follow/1"}"""),
                        account("did:plc:labelled", labels = """[{"src":"did:plc:labeler","uri":"at://did:plc:labelled/app.bsky.actor.profile/self","val":"$labelled","cts":"2026-01-01T00:00:00Z"}]"""),
                        account("did:plc:hidden", labels = """[{"src":"did:plc:labeler","uri":"at://did:plc:hidden/app.bsky.actor.profile/self","val":"!hide","cts":"2026-01-01T00:00:00Z"}]"""),
                    )
                }

            val result = repo.onboardingAccounts(topics = emptyList(), limit = 8).getOrThrow()

            assertEquals(listOf("did:plc:keep"), result.map { it.did })
        }

    @Test
    fun `leaves out an account that asks for signed-in viewers, for a guest only`() =
        runTest {
            val suggested: suspend (SessionState) -> List<String> = { session ->
                val (_, repo) =
                    newRepo(session) {
                        usersJson(
                            account("did:plc:keep"),
                            account("did:plc:carol", labels = """[{"src":"did:plc:carol","uri":"at://did:plc:carol/app.bsky.actor.profile/self","val":"!no-unauthenticated","cts":"2026-01-01T00:00:00Z"}]"""),
                        )
                    }
                repo.onboardingAccounts(topics = emptyList(), limit = 8).getOrThrow().map { it.did }
            }

            assertEquals(listOf("did:plc:keep"), suggested(SessionState.SignedOut))
            assertEquals(listOf("did:plc:keep", "did:plc:carol"), suggested(SessionState.Loading))
            assertEquals(listOf("did:plc:keep", "did:plc:carol"), suggested(SessionState.SignedIn(handle = "viewer.test", did = viewerDid)))
        }

    @Test
    fun `suggestedFeeds maps generator views`() =
        runTest {
            val (engine, repo) =
                newRepo {
                    """{"feeds":[{"uri":"at://did:plc:c/app.bsky.feed.generator/cats","cid":"bafy","did":"did:web:feeds.test",
                    "creator":{"did":"did:plc:c","handle":"cats.test"},"displayName":"Cats","description":"  ","avatar":"https://cdn/cats.jpg",
                    "indexedAt":"2026-01-01T00:00:00Z"}]}"""
                }

            val feeds = repo.suggestedFeeds(limit = 6).getOrThrow()

            assertEquals(
                "/xrpc/app.bsky.unspecced.getSuggestedFeeds",
                engine.requestHistory
                    .single()
                    .url.encodedPath,
            )
            assertEquals(
                listOf(SuggestedFeed("at://did:plc:c/app.bsky.feed.generator/cats", "Cats", null, "https://cdn/cats.jpg", "cats.test")),
                feeds,
            )
        }

    @Test
    fun `a guest gets suggested feeds from the public AppView and no onboarding suggestions`() =
        runTest {
            val engine =
                MockEngine {
                    respond(ByteReadChannel("""{"feeds":[]}"""), HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
                }
            val repo = repo(engine, SessionState.SignedOut, guest = true)

            assertTrue(repo.suggestedFeeds(limit = 6).isSuccess)
            // getSuggestedOnboardingUsers needs the session (the public AppView answers 422).
            val onboarding = repo.onboardingAccounts(emptyList(), 8)

            assertTrue(onboarding.exceptionOrNull() is NoSessionException)
            assertEquals(listOf("public.test"), engine.requestHistory.map { it.url.host })
        }

    @Test
    fun `a failed request is a failure result`() =
        runTest {
            val engine = MockEngine { respond("nope", HttpStatusCode.InternalServerError) }
            val repo = repo(engine)

            assertEquals(true, repo.onboardingAccounts(emptyList(), 8).isFailure)
        }

    private fun account(
        did: String,
        viewer: String = "{}",
        labels: String = "[]",
    ) = """{"did":"$did","handle":"${did.substringAfterLast(':')}.test","displayName":"Name","viewer":$viewer,"labels":$labels}"""

    private fun usersJson(vararg actors: String) = """{"actors":[${actors.joinToString(",")}]}"""

    private fun newRepo(
        session: SessionState = SessionState.SignedIn(handle = "viewer.test", did = viewerDid),
        body: () -> String,
    ): Pair<MockEngine, DefaultSuggestionsRepository> {
        val engine =
            MockEngine {
                respond(ByteReadChannel(body()), HttpStatusCode.OK, headersOf("Content-Type", ContentType.Application.Json.toString()))
            }
        return engine to repo(engine, session)
    }

    private fun repo(
        engine: MockEngine,
        session: SessionState = SessionState.SignedIn(handle = "viewer.test", did = viewerDid),
        guest: Boolean = false,
    ): DefaultSuggestionsRepository {
        val client = XrpcClient("https://test.invalid", HttpClient(engine), authProvider = NoAuth)
        val publicClient = XrpcClient("https://public.test", HttpClient(engine), authProvider = NoAuth)
        return DefaultSuggestionsRepository(
            xrpcClientProvider =
                if (guest) {
                    // A guest: no session, only the public AppView.
                    object : XrpcClientProvider {
                        override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                        override suspend fun reader(): XrpcClient = publicClient
                    }
                } else {
                    object : XrpcClientProvider {
                        override suspend fun authenticated(): XrpcClient = client
                    }
                },
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state = MutableStateFlow(session)

                    override suspend fun refresh() = Unit
                },
            contentLanguages = ContentLanguages { languages },
            moderationPrefs = CurrentModerationPrefs { moderationPrefs },
            dispatcher = Dispatchers.Unconfined,
        )
    }
}
