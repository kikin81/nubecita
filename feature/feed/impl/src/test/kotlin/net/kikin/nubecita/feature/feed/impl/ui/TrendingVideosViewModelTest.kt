package net.kikin.nubecita.feature.feed.impl.ui

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.core.videofeed.VideoFeedPage
import net.kikin.nubecita.core.videofeed.VideoFeedSource
import net.kikin.nubecita.core.videofeed.VideoFeedSourceFactory
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import kotlin.time.Instant

class TrendingVideosViewModelTest {
    @JvmField
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val source = mockk<VideoFeedSource>()
    private val sourceFactory = mockk<VideoFeedSourceFactory> { every { create(any()) } returns source }
    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.test", did = "did:plc:me"))
    private val sessions =
        object : SessionStateProvider {
            override val state = session

            override suspend fun refresh() = Unit
        }

    @Test
    fun aGuest_getsNoCarousel_andNoRequest() =
        runTest(mainDispatcher.dispatcher) {
            // The trending feed (`thevids`) answers a guest with 401 `AuthRequired`.
            session.value = SessionState.SignedOut

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            assertTrue(vm.thumbs.value.isEmpty())
            coVerify(exactly = 0) { source.loadPage(any()) }
        }

    @Test
    fun aGuestWhoSignsIn_getsTheCarousel() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            coEvery { source.loadPage(null) } returns Result.success(VideoFeedPage(listOf(videoPost("a", "poster-a")), cursor = null))
            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            session.value = SessionState.SignedIn(handle = "me.test", did = "did:plc:me")
            advanceUntilIdle()

            assertEquals(listOf("a"), vm.thumbs.value.map { it.postUri })
        }

    @Test
    fun signingIn_beforeTheCarouselWasAskedFor_loadsNothing() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            TrendingVideosViewModel(sourceFactory, sessions)
            advanceUntilIdle()

            session.value = SessionState.SignedIn(handle = "me.test", did = "did:plc:me")
            advanceUntilIdle()

            coVerify(exactly = 0) { source.loadPage(any()) }
        }

    @Test
    fun aSignedInStart_loadsOnce() =
        runTest(mainDispatcher.dispatcher) {
            coEvery { source.loadPage(null) } returns Result.success(VideoFeedPage(listOf(videoPost("a", "poster-a")), cursor = null))
            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            coVerify(exactly = 1) { source.loadPage(null) }
        }

    @Test
    fun load_mapsVideoPostsToThumbsKeyedByPostUri() =
        runTest(mainDispatcher.dispatcher) {
            coEvery { source.loadPage(null) } returns
                Result.success(VideoFeedPage(listOf(videoPost("a", "poster-a"), videoPost("b", "poster-b")), cursor = "c1"))

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            val thumbs = vm.thumbs.value
            assertEquals(listOf("a", "b"), thumbs.map { it.postUri })
            assertEquals(listOf("poster-a", "poster-b"), thumbs.map { it.posterUrl })
        }

    @Test
    fun load_skipsNonVideoPostsWithoutShiftingIdentity() =
        runTest(mainDispatcher.dispatcher) {
            // The original bug: a non-video post in the page shifted every index after
            // it, because the carousel indexed the raw page and the feed compacted it.
            // Carrying the post's own URI makes the filtering irrelevant.
            coEvery { source.loadPage(null) } returns
                Result.success(
                    VideoFeedPage(listOf(videoPost("a", "poster-a"), nonVideoPost("x"), videoPost("b", "poster-b")), cursor = null),
                )

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            assertEquals(listOf("a", "b"), vm.thumbs.value.map { it.postUri })
        }

    @Test
    fun load_dedupesRepeatedPosts_soCarouselAndPagerKeysStayUnique() =
        runTest(mainDispatcher.dispatcher) {
            coEvery { source.loadPage(null) } returns
                Result.success(
                    VideoFeedPage(listOf(videoPost("a", "poster-a"), videoPost("b", "poster-b"), videoPost("a", "poster-a")), cursor = null),
                )

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            val uris = vm.thumbs.value.map { it.postUri }
            assertEquals(listOf("a", "b"), uris)
            assertEquals(uris.size, uris.toSet().size)
        }

    @Test
    fun load_cancelsInFlightLoad_soLatestWins() =
        runTest(mainDispatcher.dispatcher) {
            // First load suspends on the gate; the second load must cancel it
            // and win, so the stalled first result never clobbers the thumbs.
            val gate = CompletableDeferred<Result<VideoFeedPage>>()
            coEvery { source.loadPage(null) } coAnswers { gate.await() } andThen
                Result.success(VideoFeedPage(listOf(videoPost("b", "poster-b")), cursor = null))

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            runCurrent() // let the first load start and park on the gate
            vm.load() // cancels the parked first load, launches the second
            advanceUntilIdle()

            // Complete the (now cancelled) first load — it must NOT overwrite.
            gate.complete(Result.success(VideoFeedPage(listOf(videoPost("a", "poster-a")), cursor = null)))
            advanceUntilIdle()

            assertEquals(listOf("poster-b"), vm.thumbs.value.map { it.posterUrl })
        }

    @Test
    fun loadFailure_leavesEmpty() =
        runTest(mainDispatcher.dispatcher) {
            coEvery { source.loadPage(null) } returns Result.failure(RuntimeException("boom"))

            val vm = TrendingVideosViewModel(sourceFactory, sessions)
            vm.load()
            advanceUntilIdle()

            assertTrue(vm.thumbs.value.isEmpty())
        }

    private fun nonVideoPost(id: String): PostUi = videoPost(id, "unused").copy(embed = EmbedUi.Empty)

    private fun videoPost(
        id: String,
        poster: String,
    ): PostUi =
        PostUi(
            id = id,
            cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
            author = AuthorUi(did = "did:plc:fake", handle = "a.bsky.social", displayName = "A", avatarUrl = null),
            createdAt = Instant.parse("2026-07-18T12:00:00Z"),
            text = "",
            facets = persistentListOf(),
            embed = EmbedUi.Video(posterUrl = poster, playlistUrl = "https://cdn.example/$id.m3u8", aspectRatio = 0.56f, durationSeconds = 8, altText = null),
            stats = PostStatsUi(),
            viewer = ViewerStateUi(),
            repostedBy = null,
        )
}
