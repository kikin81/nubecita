package net.kikin.nubecita.feature.search.impl.data

import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.actors.ActorSearchPage
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchFirstPagesTest {
    private val posts = FakeSearchPostsRepository()
    private val actors = FakeSearchActorsRepository()
    private val feeds = FakeSearchFeedsRepository()
    private val packs = FakeSearchStarterPacksRepository()
    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "a.test", did = "did:plc:a"))

    private fun TestScope.newPages(): SearchFirstPages =
        SearchFirstPages(
            postsRepository = posts,
            actorRepository = actors,
            feedsRepository = feeds,
            packsRepository = packs,
            scope = backgroundScope,
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state = session

                    override suspend fun refresh() = Unit
                },
        )

    private suspend fun SearchFirstPages.loadAllThree() {
        posts("q", PostSearchFilters(), submission = 1)
        people("q", submission = 1)
        feeds("q", submission = 1)
        packs("q", submission = 1)
    }

    @Test
    fun `the same search is fetched once across callers`() =
        runTest {
            val pages = newPages()
            runCurrent()

            pages.loadAllThree()
            pages.loadAllThree()

            assertEquals(1, posts.callLog.size)
            assertEquals(1, actors.callLog.size)
            assertEquals(1, feeds.callLog.size)
            assertEquals(1, packs.callLog.size)
        }

    @Test
    fun `different filters are a different search`() =
        runTest {
            val pages = newPages()
            runCurrent()

            pages.posts("q", PostSearchFilters(), submission = 1)
            pages.posts("q", PostSearchFilters(followingOnly = true), submission = 1)

            assertEquals(2, posts.callLog.size)
        }

    @Test
    fun `the same query with a new submission fetches again`() =
        runTest {
            val pages = newPages()
            runCurrent()

            pages.posts("q", PostSearchFilters(), submission = 1)
            pages.people("q", submission = 1)
            pages.feeds("q", submission = 1)
            pages.packs("q", submission = 1)
            pages.posts("q", PostSearchFilters(), submission = 2)
            pages.people("q", submission = 2)
            pages.feeds("q", submission = 2)
            pages.packs("q", submission = 2)

            assertEquals(2, posts.callLog.size)
            assertEquals(2, actors.callLog.size)
            assertEquals(2, feeds.callLog.size)
            assertEquals(2, packs.callLog.size)
        }

    @Test
    fun `the same query and submission is shared`() =
        runTest {
            val pages = newPages()
            runCurrent()

            pages.posts("q", PostSearchFilters(), submission = 3)
            pages.posts("q", PostSearchFilters(), submission = 3)
            pages.people("q", submission = 3)
            pages.people("q", submission = 3)
            pages.feeds("q", submission = 3)
            pages.feeds("q", submission = 3)
            pages.packs("q", submission = 3)
            pages.packs("q", submission = 3)

            assertEquals(1, posts.callLog.size)
            assertEquals(1, actors.callLog.size)
            assertEquals(1, feeds.callLog.size)
            assertEquals(1, packs.callLog.size)
        }

    @Test
    fun `refresh refetches and bumps version`() =
        runTest {
            val pages = newPages()
            runCurrent()
            pages.posts("q", PostSearchFilters(), submission = 1)
            val before = pages.version.value

            pages.posts("q", PostSearchFilters(), submission = 1, refresh = true)

            assertEquals(2, posts.callLog.size)
            assertEquals(before + 1, pages.version.value)
        }

    @Test
    fun `signing out clears every cache and bumps version`() =
        runTest {
            val pages = newPages()
            runCurrent()
            pages.loadAllThree()
            val before = pages.version.value

            session.value = SessionState.SignedOut
            runCurrent()

            assertEquals(before + 1, pages.version.value)
            pages.loadAllThree()
            assertEquals(2, posts.callLog.size)
            assertEquals(2, actors.callLog.size)
            assertEquals(2, feeds.callLog.size)
            assertEquals(2, packs.callLog.size)
        }

    @Test
    fun `a first page fetched as a guest is not served to the account that signs in`() =
        runTest {
            session.value = SessionState.SignedOut
            val pages = newPages()
            runCurrent()
            // What a guest can search: people, feeds and packs (posts need a session).
            pages.people("q", submission = 1)
            pages.feeds("q", submission = 1)
            pages.packs("q", submission = 1)
            val before = pages.version.value

            session.value = SessionState.SignedIn(handle = "a.test", did = "did:plc:a")
            runCurrent()

            assertEquals(before + 1, pages.version.value)
            pages.people("q", submission = 1)
            pages.feeds("q", submission = 1)
            pages.packs("q", submission = 1)
            assertEquals(2, actors.callLog.size)
            assertEquals(2, feeds.callLog.size)
            assertEquals(2, packs.callLog.size)
        }

    @Test
    fun `a guest's in-flight first page is not served once the account has signed in`() =
        runTest {
            session.value = SessionState.SignedOut
            val pages = newPages()
            runCurrent()
            val gate = actors.gate("q", cursor = null)
            val guestRequest = async { pages.people("q", submission = 1) }
            runCurrent()

            session.value = SessionState.SignedIn(handle = "a.test", did = "did:plc:a")
            runCurrent()
            val accountRequest = async { pages.people("q", submission = 1) }
            runCurrent()
            gate.complete(Result.success(ActorSearchPage(items = persistentListOf(), nextCursor = null)))
            guestRequest.await()
            accountRequest.await()

            // The account's request is its own fetch: it never joined the guest's.
            assertEquals(2, actors.callLog.size)
        }

    @Test
    fun `a did change clears every cache`() =
        runTest {
            val pages = newPages()
            runCurrent()
            pages.loadAllThree()
            val before = pages.version.value

            session.value = SessionState.SignedIn(handle = "b.test", did = "did:plc:b")
            runCurrent()

            assertEquals(before + 1, pages.version.value)
            pages.loadAllThree()
            assertEquals(2, posts.callLog.size)
            assertEquals(2, actors.callLog.size)
            assertEquals(2, feeds.callLog.size)
            assertEquals(2, packs.callLog.size)
        }

    @Test
    fun `a session update for the same did keeps the caches`() =
        runTest {
            val pages = newPages()
            runCurrent()
            pages.loadAllThree()
            val before = pages.version.value

            session.value = SessionState.SignedIn(handle = "renamed.test", did = "did:plc:a")
            runCurrent()

            assertEquals(before, pages.version.value)
            pages.loadAllThree()
            assertEquals(1, posts.callLog.size)
        }

    @Test
    fun `a session change before the collector runs is not missed`() =
        runTest {
            val pages = newPages()
            val before = pages.version.value

            session.value = SessionState.SignedIn(handle = "b.test", did = "did:plc:b")
            runCurrent()

            assertEquals(before + 1, pages.version.value)
        }

    @Test
    fun `a page cached for one did is not returned for another before the clear runs`() =
        runTest {
            val pages = newPages()
            pages.posts("q", PostSearchFilters(), submission = 1)

            session.value = SessionState.SignedIn(handle = "b.test", did = "did:plc:b")
            pages.posts("q", PostSearchFilters(), submission = 1)

            assertEquals(2, posts.callLog.size)
        }
}
