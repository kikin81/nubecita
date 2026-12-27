package net.kikin.nubecita.navigation

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.TargetStack
import net.kikin.nubecita.core.postinteractions.FollowOutcome
import net.kikin.nubecita.core.postinteractions.FollowToggle
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.ActorProfile
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.feature.onboarding.impl.welcome.NewAccountOnboardingGate
import net.kikin.nubecita.feature.settings.api.Settings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class ResumedActionRunnerTest {
    private val uri = "at://did:plc:author/app.bsky.feed.post/1"
    private val cid = "bafy1"
    private val did = "did:plc:author"

    private val postRepository = mockk<PostRepository>()
    private val actorProfileRepository = mockk<ActorProfileRepository>()
    private val followToggle = mockk<FollowToggle>()
    private val welcome = mockk<NewAccountOnboardingGate>(relaxUnitFun = true)

    private val cache = RecordingCache()

    private fun TestScope.runner(scope: CoroutineScope = backgroundScope) =
        DefaultResumedActionRunner(
            postRepository = postRepository,
            actorProfileRepository = actorProfileRepository,
            cache = cache,
            followToggle = followToggle,
            newAccountOnboardingGate = welcome,
            scope = scope,
        )

    private fun postAsAccount(viewer: ViewerStateUi = ViewerStateUi()) {
        coEvery { postRepository.getPost(uri) } returns
            Result.success(
                PostUi(
                    id = uri,
                    cid = cid,
                    author = AuthorUi(did = did, handle = "author.test", displayName = "Author", avatarUrl = null),
                    createdAt = Instant.parse("2026-04-25T12:00:00Z"),
                    text = "Hello",
                    facets = persistentListOf(),
                    embed = EmbedUi.Empty,
                    stats = PostStatsUi(),
                    viewer = viewer,
                    repostedBy = null,
                ),
            )
    }

    @Test
    fun `a like the account has not made is made once`() =
        runTest {
            postAsAccount()

            assertTrue(runner().run(PendingAction.Like(uri, cid)).isSuccess)

            assertEquals(1, cache.likeToggles)
        }

    @Test
    fun `a like the account already made is left alone`() =
        runTest {
            postAsAccount(ViewerStateUi(likeUri = "at://did:plc:me/app.bsky.feed.like/1"))

            assertTrue(runner().run(PendingAction.Like(uri, cid)).isSuccess)

            assertEquals(0, cache.likeToggles, "toggling would undo the account's own like")
        }

    @Test
    fun `a repost the account has not made is made once`() =
        runTest {
            postAsAccount()

            assertTrue(runner().run(PendingAction.Repost(uri, cid)).isSuccess)

            assertEquals(1, cache.repostToggles)
        }

    @Test
    fun `a repost the account already made is left alone`() =
        runTest {
            postAsAccount(ViewerStateUi(repostUri = "at://did:plc:me/app.bsky.feed.repost/1"))

            assertTrue(runner().run(PendingAction.Repost(uri, cid)).isSuccess)

            assertEquals(0, cache.repostToggles)
        }

    @Test
    fun `a bookmark the account has not made is made once`() =
        runTest {
            postAsAccount()

            assertTrue(runner().run(PendingAction.Bookmark(uri, cid)).isSuccess)

            assertEquals(1, cache.bookmarkToggles)
        }

    @Test
    fun `a bookmark the account already made is left alone`() =
        runTest {
            postAsAccount(ViewerStateUi(isBookmarked = true))

            assertTrue(runner().run(PendingAction.Bookmark(uri, cid)).isSuccess)

            assertEquals(0, cache.bookmarkToggles)
        }

    @Test
    fun `a subscription is set as the account sees the post, never toggled`() =
        runTest {
            postAsAccount()

            assertTrue(runner().run(PendingAction.Subscribe(uri)).isSuccess)

            assertEquals(1, cache.seeds)
            assertEquals(listOf(uri to true), cache.subscriptions)
        }

    @Test
    fun `an account not yet followed is followed through the shared toggle`() =
        runTest {
            coEvery { actorProfileRepository.fetchProfile(did) } returns Result.success(profile(followUri = null))
            every { followToggle.toggle(any(), did, false, null, any()) } answers {
                lastArg<(FollowOutcome) -> Unit>().invoke(FollowOutcome.Followed)
                true
            }

            assertTrue(runner().run(PendingAction.Follow(did)).isSuccess)

            verify(exactly = 1) { followToggle.toggle(any(), did, false, null, any()) }
        }

    @Test
    fun `an account already followed is left alone`() =
        runTest {
            coEvery { actorProfileRepository.fetchProfile(did) } returns
                Result.success(profile(followUri = "at://did:plc:me/app.bsky.graph.follow/1"))

            assertTrue(runner().run(PendingAction.Follow(did)).isSuccess)

            verify(exactly = 0) { followToggle.toggle(any(), any(), any(), any(), any()) }
        }

    @Test
    fun `a refused follow is a failure`() =
        runTest {
            coEvery { actorProfileRepository.fetchProfile(did) } returns Result.success(profile(followUri = null))
            every { followToggle.toggle(any(), did, false, null, any()) } answers {
                lastArg<(FollowOutcome) -> Unit>().invoke(FollowOutcome.FollowFailed)
                true
            }

            assertTrue(runner().run(PendingAction.Follow(did)).isFailure)
        }

    @Test
    fun `resuming skips the welcome and reports a failed write`() =
        runTest {
            postAsAccount()
            cache.toggleResult = Result.failure(IllegalStateException("net down"))
            val runner = runner()

            runner.resume(PendingAction.Like(uri, cid))
            advanceUntilIdle()

            verify(exactly = 1) { welcome.skipThisSession() }
            assertEquals(Unit, runner.failures.first())
        }

    @Test
    fun `a write that throws is reported, not thrown`() =
        runTest {
            coEvery { postRepository.getPost(uri) } throws IllegalStateException("boom")
            val runner = runner()

            runner.resume(PendingAction.Like(uri, cid))
            advanceUntilIdle()

            assertEquals(Unit, runner.failures.first())
        }

    @Test
    fun `a post that cannot be read is a failure and nothing is written`() =
        runTest {
            coEvery { postRepository.getPost(uri) } returns Result.failure(IllegalStateException("gone"))

            assertTrue(runner().run(PendingAction.Like(uri, cid)).isFailure)

            assertEquals(0, cache.likeToggles)
            assertEquals(0, cache.seeds)
        }

    @Test
    fun `an opened route has nothing to write`() =
        runTest {
            assertTrue(runner().run(PendingAction.Open(Settings, TargetStack.Shell)).isSuccess)

            coVerify(exactly = 0) { postRepository.getPost(any()) }
        }

    private fun profile(followUri: String?) = ActorProfile(did = did, handle = "author.test", displayName = null, avatarUrl = null, viewerFollowingUri = followUri)

    /** Keeps what is seeded and counts toggles; the set methods are the interface's own. */
    private class RecordingCache : PostInteractionsCache {
        override val state = MutableStateFlow<PersistentMap<String, PostInteractionState>>(persistentMapOf())
        var likeToggles = 0
        var repostToggles = 0
        var bookmarkToggles = 0
        var seeds = 0
        val subscriptions = mutableListOf<Pair<String, Boolean>>()
        var toggleResult: Result<Unit> = Result.success(Unit)

        override fun seed(posts: List<PostUi>) {
            seeds++
            state.value =
                state.value.putAll(
                    posts.associate {
                        it.id to
                            PostInteractionState(
                                viewerLikeUri = it.viewer.likeUri,
                                viewerRepostUri = it.viewer.repostUri,
                                isBookmarked = it.viewer.isBookmarked,
                            )
                    },
                )
        }

        override suspend fun toggleLike(
            postUri: String,
            postCid: String,
        ): Result<Unit> = toggleResult.also { likeToggles++ }

        override suspend fun toggleRepost(
            postUri: String,
            postCid: String,
        ): Result<Unit> = toggleResult.also { repostToggles++ }

        override suspend fun toggleBookmark(
            postUri: String,
            postCid: String,
        ): Result<Unit> = toggleResult.also { bookmarkToggles++ }

        override suspend fun setSubscribed(
            postUri: String,
            subscribed: Boolean,
        ): Result<Unit> = toggleResult.also { subscriptions += postUri to subscribed }

        override fun markDeleted(postUri: String) = Unit

        override fun clear() = Unit
    }
}
