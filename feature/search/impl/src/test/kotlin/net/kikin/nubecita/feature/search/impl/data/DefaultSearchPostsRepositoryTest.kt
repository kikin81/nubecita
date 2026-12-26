package net.kikin.nubecita.feature.search.impl.data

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.moderation.ContentLabel
import net.kikin.nubecita.core.moderation.LabelVisibility
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.feature.search.impl.SearchPostsError
import net.kikin.nubecita.feature.search.impl.toSearchPostsError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * Unit tests for [DefaultSearchPostsRepository].
 *
 * Strategy mirrors [net.kikin.nubecita.core.actors.internal.DefaultActorRepositoryTest]:
 * stand up a real [XrpcClient] backed by a Ktor [MockEngine] so the
 * SDK's full `FeedService.searchPosts(...)` codepath runs end-to-end
 * against deterministic responses. Tests assert on the
 * `engine.requestHistory.single().url` for wire-format guarantees and
 * on the parsed `Result<SearchPostsPage>` for mapping + cursor
 * guarantees.
 *
 * Coverage:
 *  - Happy path: posts list + cursor map through correctly.
 *  - Empty result: empty page + null cursor.
 *  - IOException: surfaces as Result.failure(throwable) without
 *    propagating.
 *  - CancellationException: re-thrown (NOT trapped in Result.failure)
 *    so structured concurrency works.
 *  - Wire format: `q` + `limit` + `cursor` parameters present on the
 *    outgoing GET.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSearchPostsRepositoryTest {
    @Test
    fun searchPosts_happyPath_mapsPostsAndCursor() =
        runTest {
            val (engine, repo) =
                newRepo { _ ->
                    okJson(SEARCH_POSTS_RESPONSE_TWO_HITS)
                }

            val result = repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = "c1", limit = 25)

            assertTrue(result.isSuccess)
            val page = result.getOrThrow()
            assertEquals("c2", page.nextCursor)
            assertEquals(1, engine.requestHistory.size)
            // Two posts in the fixture: one well-formed → projects to
            // FeedItemUi.Single, one with a malformed embedded record → null
            // from toFlatFeedItemUiSingle → filtered out by mapNotNull. The
            // single well-formed post should survive.
            assertEquals(1, page.items.size)
            assertEquals("at://did:plc:fake/app.bsky.feed.post/p1", page.items[0].post.id)
            assertEquals("hello world", page.items[0].post.text)
        }

    @Test
    fun searchPosts_limitOutOfRange_throwsIllegalArgument() {
        // No `runTest` wrapper: the `require(limit in 1..100)` check throws
        // synchronously *before* the suspending body runs, so a plain
        // `runBlocking` is sufficient. Nesting `runBlocking` inside
        // `runTest` is the anti-pattern that kotlinx-coroutines-test's
        // docs warn against — same shape as `searchPosts_cancellation_propagates`.
        val (_, repo) =
            newRepo { _ -> okJson("""{"posts": []}""") }

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 0) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 101) }
        }
    }

    @Test
    fun searchPosts_dropsHardFilteredPost() =
        runTest {
            // A porn-labeled post under the inert DEFAULT (adult-off) prefs +
            // signed-out viewer resolves to a forced hide. Search is a list
            // surface (dropFiltered = true), so it must not appear in the page.
            val (_, repo) = newRepo { _ -> okJson(SEARCH_POSTS_RESPONSE_ONE_LABELED) }

            val page = repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 25).getOrThrow()

            assertTrue(page.items.isEmpty(), "a hard-filtered search hit must be dropped")
        }

    /**
     * Post search needs a session today, so a guest does not reach it. The
     * rule is applied anyway so that every list of posts answers the same way.
     */
    @Test
    fun searchPosts_onlyASignedOutReaderLosesASignedInOnlyAuthorsPost() =
        runTest {
            val body =
                """
                {"posts": [{"uri": "at://did:plc:carol/app.bsky.feed.post/s1", "cid": "bafyreitestcidvalue",
                  "author": {"did": "did:plc:carol", "handle": "carol.test", "labels": [
                    {"src": "did:plc:carol", "uri": "at://did:plc:carol/app.bsky.actor.profile/self",
                     "val": "!no-unauthenticated", "cts": "2026-01-01T00:00:00Z"}]},
                  "record": {"${'$'}type": "app.bsky.feed.post", "text": "hello", "createdAt": "2026-01-01T00:00:00Z"},
                  "indexedAt": "2026-01-01T00:00:00Z"}]}
                """.trimIndent()
            val hits: suspend (SessionState) -> Int = { session ->
                val (_, repo) = newRepo(session) { _ -> okJson(body) }
                repo
                    .searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 25)
                    .getOrThrow()
                    .items.size
            }

            assertEquals(0, hits(SessionState.SignedOut))
            assertEquals(1, hits(SessionState.Loading))
            assertEquals(1, hits(SessionState.SignedIn(handle = "reader.test", did = "did:plc:reader")))
        }

    @Test
    fun searchPosts_emptyResultNullCursor_returnsEmptyPage() =
        runTest {
            val (_, repo) =
                newRepo { _ ->
                    okJson(
                        """
                        {
                          "posts": []
                        }
                        """.trimIndent(),
                    )
                }

            val page = repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 25).getOrThrow()

            assertTrue(page.items.isEmpty())
            assertNull(page.nextCursor)
        }

    @Test
    fun searchPosts_throws_surfacesFailure() =
        runTest {
            val (_, repo) =
                newRepo { _ ->
                    throw IOException("network down")
                }

            val result = repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 25)

            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun searchPosts_cancellation_propagates() {
        // Don't wrap the outer test in `runTest`: kotlinx-coroutines-test
        // forbids nested `runTest` invocations (TestScopeImpl.enter), so
        // `assertThrows` needs a plain `runBlocking` driver to reach into
        // the suspending repo call. The contract under test — the repo's
        // explicit `catch (cancellation: CancellationException) { throw }`
        // before the Timber log — is dispatcher-agnostic.
        val (_, repo) =
            newRepo { _ ->
                throw CancellationException("scope cancelled")
            }

        assertThrows(CancellationException::class.java) {
            runBlocking {
                repo.searchPosts(query = "kotlin", filters = PostSearchFilters(), cursor = null, limit = 25)
            }
        }
    }

    @Test
    fun searchPosts_passesQueryCursorAndLimitThrough() =
        runTest {
            val (engine, repo) =
                newRepo { _ ->
                    okJson("""{"posts": []}""")
                }

            repo.searchPosts(query = "kotlin lang", filters = PostSearchFilters(), cursor = "abc", limit = 13)

            val url =
                engine.requestHistory
                    .single()
                    .url
                    .toString()
            // Order of query params is not contractual, just presence:
            assertTrue(url.contains("query=kotlin")) // kotlin lang URL-encoded → kotlin+lang or kotlin%20lang
            assertTrue(url.contains("cursor=abc"))
            assertTrue(url.contains("limit=13"))
        }

    @Test
    fun searchPosts_passesSortThrough_whenLatest() =
        runTest {
            val (engine, repo) =
                newRepo { _ -> okJson("""{"posts": []}""") }

            repo.searchPosts(
                query = "kotlin",
                filters = PostSearchFilters(sort = SearchPostsSort.LATEST),
                cursor = null,
                limit = 25,
            )

            val url =
                engine.requestHistory
                    .single()
                    .url
                    .toString()
            assertTrue(url.contains("sort=recent"))
        }

    @Test
    fun searchPosts_passesSortThrough_whenTop() =
        runTest {
            val (engine, repo) =
                newRepo { _ -> okJson("""{"posts": []}""") }

            repo.searchPosts(
                query = "kotlin",
                filters = PostSearchFilters(sort = SearchPostsSort.TOP),
                cursor = null,
                limit = 25,
            )

            val url =
                engine.requestHistory
                    .single()
                    .url
                    .toString()
            assertTrue(url.contains("sort=top"))
        }

    @Test
    fun searchHashtag_callsSearchPostsV2_withHashtagFilterAndRecentSort() =
        runTest {
            val (engine, repo) = newRepo { _ -> okJson(SEARCH_POSTS_RESPONSE_TWO_HITS) }

            val page =
                repo
                    .searchHashtag(tag = "Kotlin", author = null, cursor = "c1", limit = 25, sort = SearchPostsSort.LATEST)
                    .getOrThrow()

            val url = engine.requestHistory.single().url
            assertTrue(url.encodedPath.endsWith("app.bsky.feed.searchPostsV2"), url.encodedPath)
            assertEquals(listOf("Kotlin"), url.parameters.getAll("hashtags"))
            assertEquals("recent", url.parameters["sort"])
            assertEquals("c1", url.parameters["cursor"])
            assertNull(url.parameters["authors"], "no author filter unless one is passed")
            assertNull(url.parameters["query"], "the tag goes in the structured filter, not a free-text query")
            // Same moderation/projection path as searchPosts.
            assertEquals(listOf("at://did:plc:fake/app.bsky.feed.post/p1"), page.items.map { it.post.id })
            assertEquals("c2", page.nextCursor)
        }

    @Test
    fun searchHashtag_withAuthor_passesAuthorsAndTopSort() =
        runTest {
            val (engine, repo) = newRepo { _ -> okJson("""{"posts": []}""") }

            repo.searchHashtag(tag = "Kotlin", author = "alice.bsky.social", cursor = null, limit = 25, sort = SearchPostsSort.TOP)

            val url = engine.requestHistory.single().url
            assertEquals(listOf("alice.bsky.social"), url.parameters.getAll("authors"))
            assertEquals("top", url.parameters["sort"])
        }

    @Test
    fun searchPosts_callsSearchPostsV2_withAllTimeAndFilters_andMapsHitsTotal() =
        runTest {
            val (engine, repo) = newRepo { _ -> okJson(SEARCH_POSTS_RESPONSE_TWO_HITS) }

            val page =
                repo
                    .searchPosts(
                        query = "kotlin",
                        filters = PostSearchFilters(followingOnly = true, media = MediaFilter.HAS_MEDIA),
                        cursor = null,
                        limit = 25,
                    ).getOrThrow()

            val url = engine.requestHistory.single().url
            assertTrue(url.encodedPath.endsWith("app.bsky.feed.searchPostsV2"), url.encodedPath)
            assertEquals("true", url.parameters["allTime"])
            assertEquals("true", url.parameters["following"])
            assertEquals("true", url.parameters["hasMedia"])
            assertNull(url.parameters["hasVideo"])
            assertEquals(42L, page.hitsTotal)
        }

    @Test
    fun searchPosts_badQueryStringResponse_mapsToBadQueryError() =
        runTest {
            val (_, repo) =
                newRepo { _ ->
                    respond(
                        content = ByteReadChannel("""{"error":"BadQueryString","message":"bad"}"""),
                        status = HttpStatusCode.BadRequest,
                        headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
                    )
                }

            val result = repo.searchPosts(query = "(", filters = PostSearchFilters(), cursor = null, limit = 25)

            assertEquals(SearchPostsError.BadQuery, result.exceptionOrNull()?.toSearchPostsError())
        }

    // --- helpers ---

    private fun newRepo(
        session: SessionState = SessionState.SignedOut,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Pair<MockEngine, DefaultSearchPostsRepository> {
        val engine = MockEngine(handler)
        val xrpcClient =
            XrpcClient(
                baseUrl = "https://test.invalid",
                httpClient = HttpClient(engine),
                authProvider = NoAuth,
            )
        val provider =
            object : XrpcClientProvider {
                override suspend fun authenticated(): XrpcClient = xrpcClient
            }
        val repo =
            DefaultSearchPostsRepository(
                xrpcClientProvider = provider,
                moderationPreferences = inertModerationPrefs(),
                sessionStateProvider = inertSessionProvider(session),
                dispatcher = Dispatchers.Unconfined,
            )
        return engine to repo
    }

    // Inert moderation prefs (DEFAULT — adult off) + signed-out session so the
    // mapping/cursor assertions exercise the projection path without a real
    // moderation gate or viewer DID. Mirrors :feature:feed:impl's repo test.
    private fun inertModerationPrefs(): ModerationPreferencesRepository =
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
        }

    private fun inertSessionProvider(session: SessionState): SessionStateProvider =
        object : SessionStateProvider {
            override val state = MutableStateFlow(session)

            override suspend fun refresh() = Unit
        }

    private fun MockRequestHandleScope.okJson(body: String): HttpResponseData =
        respond(
            content = ByteReadChannel(body),
            status = HttpStatusCode.OK,
            headers = headersOf("Content-Type", ContentType.Application.Json.toString()),
        )

    private companion object {
        /**
         * Two-post search response: one well-formed PostView (decodes to
         * FeedItemUi.Single) and one with a malformed embedded record
         * (toFlatFeedItemUiSingle returns null → mapNotNull filters it
         * out). Lets [searchPosts_happyPath_mapsPostsAndCursor] verify
         * both the mapping path and the mapNotNull filter.
         *
         * PostView JSON shape mirrors
         * `:core:feed-mapping/src/test/.../FlatFeedItemUiSingleTest.kt`'s
         * fixtures.
         */
        const val SEARCH_POSTS_RESPONSE_TWO_HITS = """
            {
              "cursor": "c2",
              "hitsTotal": 42,
              "posts": [
                {
                  "uri": "at://did:plc:fake/app.bsky.feed.post/p1",
                  "cid": "bafyreifakecid000000000000000000000000000000000",
                  "author": {
                    "did": "did:plc:fake",
                    "handle": "fake.bsky.social",
                    "displayName": "Fake User"
                  },
                  "indexedAt": "2026-04-26T12:00:00Z",
                  "record": {
                    "${'$'}type": "app.bsky.feed.post",
                    "text": "hello world",
                    "createdAt": "2026-04-26T12:00:00Z"
                  }
                },
                {
                  "uri": "at://did:plc:fake/app.bsky.feed.post/bad",
                  "cid": "bafyreifakecid000000000000000000000000000000000",
                  "author": {
                    "did": "did:plc:fake",
                    "handle": "fake.bsky.social"
                  },
                  "indexedAt": "2026-04-26T12:00:00Z",
                  "record": {
                    "${'$'}type": "app.bsky.feed.post"
                  }
                }
              ]
            }
        """

        /**
         * One well-formed post carrying a `porn` self-label. Under DEFAULT
         * (adult-off) prefs the moderation pass forces a hide, so the page must
         * come back empty (dropFiltered = true on this list surface).
         */
        const val SEARCH_POSTS_RESPONSE_ONE_LABELED = """
            {
              "posts": [
                {
                  "uri": "at://did:plc:fake/app.bsky.feed.post/p1",
                  "cid": "bafyreifakecid000000000000000000000000000000000",
                  "author": {
                    "did": "did:plc:fake",
                    "handle": "fake.bsky.social",
                    "displayName": "Fake User"
                  },
                  "indexedAt": "2026-04-26T12:00:00Z",
                  "record": {
                    "${'$'}type": "app.bsky.feed.post",
                    "text": "labeled",
                    "createdAt": "2026-04-26T12:00:00Z"
                  },
                  "labels": [
                    {
                      "src": "did:plc:labeler",
                      "uri": "at://did:plc:fake/app.bsky.feed.post/p1",
                      "val": "porn",
                      "cts": "2026-04-26T12:00:00Z"
                    }
                  ]
                }
              ]
            }
        """
    }
}
