package net.kikin.nubecita.feature.profile.impl.data

import io.github.kikin81.atproto.app.bsky.actor.ProfileViewDetailed
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Handle
import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.image.EncodedImage
import net.kikin.nubecita.core.image.ImageEncoder
import net.kikin.nubecita.core.moderation.ContentLabel
import net.kikin.nubecita.core.moderation.LabelVisibility
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.profile.DefaultProfileRecordWriter
import net.kikin.nubecita.core.profile.ProfileCache
import net.kikin.nubecita.core.profile.SignedInOnlyProfileException
import net.kikin.nubecita.feature.profile.impl.ProfileTab
import net.kikin.nubecita.feature.profile.impl.VerifierRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * `fetchHeader` writes every successful `getProfile` through to the
 * [ProfileCache] and drops the cached copy only when the server says the
 * profile is definitively gone; `cachedHeader` maps a cached profile with the
 * viewer's current moderation prefs.
 */
internal class DefaultProfileRepositoryHeaderCacheTest {
    private val cache = FakeProfileCache()

    @Test
    fun `fetchHeader success writes the response through to the cache`() =
        runTest {
            val repo = newRepo { okJson(PROFILE_JSON) }

            assertTrue(repo.fetchHeader("alice.test").isSuccess)

            assertEquals("he/him", cache.stored["did:plc:alice"]?.pronouns)
        }

    @Test
    fun `fetchHeader of a deactivated account removes the cached copy`() =
        runTest {
            cache.stored["did:plc:alice"] = cachedAlice
            val repo = newRepo { error400("AccountDeactivated", "Account is deactivated") }

            assertTrue(repo.fetchHeader("alice.test").isFailure)

            assertEquals(listOf("alice.test"), cache.removed)
        }

    @Test
    fun `fetchHeader network failure keeps the cached copy`() =
        runTest {
            cache.stored["did:plc:alice"] = cachedAlice
            val repo = newRepo { error400("InternalServerError", "boom", HttpStatusCode.BadGateway) }

            assertTrue(repo.fetchHeader("alice.test").isFailure)

            assertTrue(cache.removed.isEmpty())
            assertNotNull(cache.stored["did:plc:alice"])
        }

    @Test
    fun `cachedHeader maps the cached profile without a network call`() =
        runTest {
            cache.stored["did:plc:alice"] = cachedAlice
            var requests = 0
            val repo =
                newRepo {
                    requests++
                    okJson(PROFILE_JSON)
                }

            val header = repo.cachedHeader("alice.test")

            assertEquals("Alice", header?.header?.displayName)
            assertEquals("she/her", header?.header?.pronouns)
            assertEquals(0, requests)
        }

    @Test
    fun `cachedHeader with nothing cached is null`() =
        runTest {
            assertNull(newRepo { okJson(PROFILE_JSON) }.cachedHeader("nobody.test"))
        }

    @Test
    fun `a cache write failure does not fail the fetch`() =
        runTest {
            cache.failWrites = true
            val repo = newRepo { okJson(PROFILE_JSON) }

            assertTrue(repo.fetchHeader("alice.test").isSuccess, "the cache is a speed layer; its failure must not fail the load")
        }

    @Test
    fun `a cache read failure reads as a miss`() =
        runTest {
            cache.failReads = true

            assertNull(newRepo { okJson(PROFILE_JSON) }.cachedHeader("alice.test"))
        }

    @Test
    fun `fetchHeader refuses a guest a signed-in-only profile and does not cache it`() =
        runTest {
            val repo = newRepo(SessionState.SignedOut) { okJson(SIGNED_IN_ONLY_PROFILE_JSON) }

            val result = repo.fetchHeader("alice.test")

            assertTrue(result.exceptionOrNull() is SignedInOnlyProfileException)
            assertTrue(cache.stored.isEmpty(), "a guest never stores a profile it may not show")
        }

    @Test
    fun `fetchHeader shows a signed-in-only profile while the session loads and when signed in`() =
        runTest {
            assertTrue(newRepo(SessionState.Loading) { okJson(SIGNED_IN_ONLY_PROFILE_JSON) }.fetchHeader("alice.test").isSuccess)
            assertTrue(newRepo { okJson(SIGNED_IN_ONLY_PROFILE_JSON) }.fetchHeader("alice.test").isSuccess)
        }

    @Test
    fun `cachedHeader does not give a guest a signed-in-only profile stored before sign-out`() =
        runTest {
            cache.stored["did:plc:alice"] = Json.decodeFromString(ProfileViewDetailed.serializer(), SIGNED_IN_ONLY_PROFILE_JSON)

            assertNull(newRepo(SessionState.SignedOut) { okJson(PROFILE_JSON) }.cachedHeader("alice.test"))
            assertNotNull(newRepo(SessionState.Loading) { okJson(PROFILE_JSON) }.cachedHeader("alice.test"))
            assertNotNull(newRepo { okJson(PROFILE_JSON) }.cachedHeader("alice.test"))
        }

    @Test
    fun `resolveVerifiers leaves out a signed-in-only verifier for a guest only`() =
        runTest {
            val refs =
                persistentListOf(
                    VerifierRef(did = "did:plc:bsky", verifiedAt = Instant.parse("2026-01-01T00:00:00Z")),
                    VerifierRef(did = "did:plc:alice", verifiedAt = Instant.parse("2026-01-02T00:00:00Z")),
                )
            val profiles = """{"profiles":[{"did":"did:plc:bsky","handle":"bsky.app"},$SIGNED_IN_ONLY_PROFILE_JSON]}"""
            val verifiers: suspend (SessionState) -> List<String> = { session ->
                newRepo(session) { okJson(profiles) }.resolveVerifiers(refs).getOrThrow().map { it.did }
            }

            assertEquals(listOf("did:plc:bsky"), verifiers(SessionState.SignedOut))
            assertEquals(listOf("did:plc:bsky", "did:plc:alice"), verifiers(SessionState.Loading))
            assertEquals(listOf("did:plc:bsky", "did:plc:alice"), verifiers(SessionState.SignedIn(handle = "me.test", did = "did:plc:me")))
        }

    @Test
    fun `a guest reads the profile header from the public AppView`() =
        runTest {
            val hosts = mutableListOf<String>()
            val repo =
                newRepo(SessionState.SignedOut) { request ->
                    hosts += request.url.host
                    okJson(PROFILE_JSON)
                }

            assertEquals(
                "Alice",
                repo
                    .fetchHeader("alice.test")
                    .getOrThrow()
                    .header.displayName,
            )
            assertEquals(listOf("public.test"), hosts)
        }

    @Test
    fun `a guest reads the Posts, Replies and Media tabs from the public AppView`() =
        runTest {
            val paths = mutableListOf<String>()
            val repo =
                newRepo(SessionState.SignedOut) { request ->
                    paths += request.url.host + request.url.encodedPath
                    okJson("""{"feed":[]}""")
                }

            for (tab in listOf(ProfileTab.Posts, ProfileTab.Replies, ProfileTab.Media)) {
                assertTrue(repo.fetchTab("alice.test", tab, cursor = null, limit = 30).isSuccess, "$tab")
            }
            assertEquals(List(3) { "public.test/xrpc/app.bsky.feed.getAuthorFeed" }, paths)
        }

    @Test
    fun `the Likes tab still needs the session, so a guest gets no request for it`() =
        runTest {
            var requests = 0
            val repo =
                newRepo(SessionState.SignedOut) {
                    requests++
                    okJson("""{"feed":[]}""")
                }

            assertTrue(repo.fetchTab("alice.test", ProfileTab.Likes, cursor = null, limit = 30).exceptionOrNull() is NoSessionException)
            assertEquals(0, requests)
        }

    // ---------- harness ----------

    private val cachedAlice =
        ProfileViewDetailed(
            did = Did("did:plc:alice"),
            handle = Handle("alice.test"),
            displayName = "Alice",
            pronouns = "she/her",
        )

    private class FakeProfileCache : ProfileCache {
        val stored = mutableMapOf<String, ProfileViewDetailed>()
        val removed = mutableListOf<String>()
        var failWrites = false
        var failReads = false

        override suspend fun read(actor: String): ProfileViewDetailed? = if (failReads) throw IllegalStateException("disk I/O") else stored.values.firstOrNull { it.did.raw == actor || it.handle.raw == actor }

        override suspend fun write(profile: ProfileViewDetailed) {
            if (failWrites) throw IllegalStateException("disk full")
            stored[profile.did.raw] = profile
        }

        override suspend fun remove(actor: String) {
            removed += actor
            stored.values.removeAll { it.did.raw == actor || it.handle.raw == actor }
        }
    }

    private fun MockRequestHandleScope.okJson(json: String): HttpResponseData =
        respond(
            ByteReadChannel(json),
            HttpStatusCode.OK,
            headersOf("Content-Type", ContentType.Application.Json.toString()),
        )

    private fun MockRequestHandleScope.error400(
        name: String,
        message: String,
        status: HttpStatusCode = HttpStatusCode.BadRequest,
    ): HttpResponseData =
        respond(
            ByteReadChannel("""{"error":"$name","message":"$message"}"""),
            status,
            headersOf("Content-Type", ContentType.Application.Json.toString()),
        )

    private fun newRepo(
        session: SessionState = SessionState.SignedIn(handle = "me.test", did = "did:plc:me"),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): DefaultProfileRepository {
        val xrpcClientProvider =
            if (session == SessionState.SignedOut) {
                // A guest: no session, only the public AppView.
                val publicClient = XrpcClient(baseUrl = PUBLIC_HOST, httpClient = HttpClient(MockEngine(handler)), authProvider = NoAuth)
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = throw NoSessionException()

                    override suspend fun reader(): XrpcClient = publicClient
                }
            } else {
                val xrpcClient =
                    XrpcClient(
                        baseUrl = "https://test.invalid",
                        httpClient = HttpClient(MockEngine(handler)),
                        authProvider = NoAuth,
                    )
                object : XrpcClientProvider {
                    override suspend fun authenticated(): XrpcClient = xrpcClient
                }
            }
        val sessionStateProvider =
            object : SessionStateProvider {
                override val state: StateFlow<SessionState> = MutableStateFlow(session)

                override suspend fun refresh() = Unit
            }
        val dispatcher = UnconfinedTestDispatcher()
        return DefaultProfileRepository(
            xrpcClientProvider = xrpcClientProvider,
            sessionStateProvider = sessionStateProvider,
            moderationPreferences =
                object : ModerationPreferencesRepository {
                    override val prefs = MutableStateFlow(ModerationPrefs.DEFAULT)

                    override suspend fun restore(accountDid: String): Boolean = true

                    override suspend fun refresh() = Unit

                    override fun resetToDefault() = Unit

                    override suspend fun setAdultContentEnabled(enabled: Boolean) = Unit

                    override suspend fun setVisibility(
                        label: ContentLabel,
                        visibility: LabelVisibility,
                    ) = Unit
                },
            encoder =
                object : ImageEncoder {
                    override suspend fun encodeForUpload(
                        bytes: ByteArray,
                        sourceMimeType: String,
                        maxBytes: Long,
                    ): EncodedImage = EncodedImage(bytes = bytes, mimeType = sourceMimeType)
                },
            followRepository =
                object : FollowRepository {
                    override suspend fun follow(subjectDid: String): Result<String> = error("unused")

                    override suspend fun unfollow(followUri: String): Result<Unit> = error("unused")
                },
            profileRecordWriter = DefaultProfileRecordWriter(xrpcClientProvider, sessionStateProvider, dispatcher),
            profileCache = cache,
            dispatcher = dispatcher,
        )
    }

    private companion object {
        const val PUBLIC_HOST = "https://public.test"

        const val PROFILE_JSON =
            """{"did":"did:plc:alice","handle":"alice.test","displayName":"Alice","pronouns":"he/him"}"""

        const val SIGNED_IN_ONLY_PROFILE_JSON =
            """{"did":"did:plc:alice","handle":"alice.test","displayName":"Alice","labels":[{"src":"did:plc:alice","uri":"at://did:plc:alice/app.bsky.actor.profile/self","val":"!no-unauthenticated","cts":"2026-01-01T00:00:00Z"}]}"""
    }
}
