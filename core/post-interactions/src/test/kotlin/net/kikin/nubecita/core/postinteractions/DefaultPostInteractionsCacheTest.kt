package net.kikin.nubecita.core.postinteractions

import io.github.kikin81.atproto.runtime.AtUri
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.postinteractions.internal.DefaultPostInteractionsCache
import net.kikin.nubecita.core.postinteractions.internal.FakeBookmarkRepository
import net.kikin.nubecita.core.postinteractions.internal.FakeLikeRepostRepository
import net.kikin.nubecita.core.postinteractions.internal.FakePinnedPostRepository
import net.kikin.nubecita.core.postinteractions.internal.FakeSubscriptionRepository
import net.kikin.nubecita.core.postinteractions.internal.FakeThreadMuteRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultPostInteractionsCacheTest {
    private companion object {
        const val PARENT = "at://did:plc:author/app.bsky.feed.post/parent"
        private const val PENDING_LIKE_SENTINEL_FOR_TEST = "at://pending:optimistic"
    }

    @Test
    fun `toggleLike from empty cache emits optimistic then success and calls like`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextLikeResult = Result.success(AtUri("at://did:plc:viewer/app.bsky.feed.like/abc"))
                }
            val cache = newCache(fake)

            val result = cache.toggleLike(postUri = "at://did:plc:author/app.bsky.feed.post/post-1", postCid = "bafy123")
            advanceUntilIdle()

            assertTrue(result.isSuccess, "toggleLike from empty cache MUST succeed")
            val state = cache.state.value["at://did:plc:author/app.bsky.feed.post/post-1"]
            assertEquals(
                "at://did:plc:viewer/app.bsky.feed.like/abc",
                state?.viewerLikeUri,
                "viewerLikeUri MUST hold the wire-returned AtUri after success",
            )
            assertEquals(1L, state?.likeCount, "likeCount MUST be incremented from 0 to 1")
            assertEquals(
                PendingState.None,
                state?.pendingLikeWrite,
                "pendingLikeWrite MUST clear on success",
            )
            assertEquals(1, fake.likeCalls.get(), "like() MUST be called exactly once")
            assertEquals(0, fake.unlikeCalls.get(), "unlike() MUST NOT be called")
        }

    @Test
    fun `toggleLike from seeded not-liked state increments count and calls like`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextLikeResult = Result.success(AtUri("at://did:plc:viewer/app.bsky.feed.like/abc"))
                }
            val cache = newCache(fake)
            cache.seedDirectly("at://post-2", PostInteractionState(viewerLikeUri = null, likeCount = 10))

            val result = cache.toggleLike("at://post-2", "bafy222")
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            val state = cache.state.value["at://post-2"]
            assertEquals("at://did:plc:viewer/app.bsky.feed.like/abc", state?.viewerLikeUri)
            assertEquals(11L, state?.likeCount, "count 10 → 11")
        }

    @Test
    fun `toggleLike from seeded liked state decrements count and calls unlike`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextUnlikeResult = Result.success(Unit)
                }
            val cache = newCache(fake)
            cache.seedDirectly(
                "at://post-3",
                PostInteractionState(viewerLikeUri = "at://did:plc:viewer/app.bsky.feed.like/old", likeCount = 11),
            )

            val result = cache.toggleLike("at://post-3", "bafy333")
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            val state = cache.state.value["at://post-3"]
            assertNull(state?.viewerLikeUri, "unlike clears viewerLikeUri")
            assertEquals(10L, state?.likeCount, "count 11 → 10")
            assertEquals(1, fake.unlikeCalls.get())
            assertEquals(AtUri("at://did:plc:viewer/app.bsky.feed.like/old"), fake.lastUnlikedUri)
            assertEquals(0, fake.likeCalls.get(), "like() MUST NOT be called on unlike path")
        }

    @Test
    fun `toggleLike rolls back state and returns failure on network error`() =
        runTest {
            val networkFailure = IllegalStateException("net down")
            val fake =
                FakeLikeRepostRepository().apply {
                    nextLikeResult = Result.failure(networkFailure)
                }
            val cache = newCache(fake)
            val initial = PostInteractionState(viewerLikeUri = null, likeCount = 7)
            cache.seedDirectly("at://post-fail", initial)

            val result = cache.toggleLike("at://post-fail", "bafyFAIL")
            advanceUntilIdle()

            assertTrue(result.isFailure, "toggleLike MUST surface the underlying failure")
            assertEquals(networkFailure, result.exceptionOrNull())

            val state = cache.state.value["at://post-fail"]
            assertEquals(
                initial.viewerLikeUri,
                state?.viewerLikeUri,
                "rollback MUST restore pre-tap viewerLikeUri (null)",
            )
            assertEquals(
                initial.likeCount,
                state?.likeCount,
                "rollback MUST restore pre-tap likeCount (7)",
            )
            assertEquals(
                PendingState.None,
                state?.pendingLikeWrite,
                "rollback MUST clear pendingLikeWrite",
            )
        }

    @Test
    fun `toggleBookmark from empty cache sets isBookmarked and calls bookmark`() =
        runTest {
            val bookmarks = FakeBookmarkRepository()
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)

            val result = cache.toggleBookmark(postUri = "at://post-bm", postCid = "bafyBM")
            advanceUntilIdle()

            assertTrue(result.isSuccess, "toggleBookmark from empty cache MUST succeed")
            val state = cache.state.value["at://post-bm"]
            assertEquals(true, state?.isBookmarked, "isBookmarked MUST flip to true")
            assertEquals(1L, state?.bookmarkCount, "bookmarkCount MUST increment from 0 to 1")
            assertEquals(PendingState.None, state?.pendingBookmarkWrite, "pendingBookmarkWrite MUST clear on success")
            assertEquals(1, bookmarks.bookmarkCalls.get(), "bookmark() MUST be called exactly once")
            assertEquals(0, bookmarks.unbookmarkCalls.get(), "unbookmark() MUST NOT be called")
        }

    @Test
    fun `toggleBookmark rolls back isBookmarked and count on failure`() =
        runTest {
            val failure = IllegalStateException("net down")
            val bookmarks = FakeBookmarkRepository().apply { nextBookmarkResult = Result.failure(failure) }
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)
            val initial = PostInteractionState(isBookmarked = false, bookmarkCount = 3)
            cache.seedDirectly("at://post-bm-fail", initial)

            val result = cache.toggleBookmark("at://post-bm-fail", "bafyBMF")
            advanceUntilIdle()

            assertTrue(result.isFailure, "toggleBookmark MUST surface the underlying failure")
            val state = cache.state.value["at://post-bm-fail"]
            assertEquals(false, state?.isBookmarked, "rollback MUST restore pre-tap isBookmarked (false)")
            assertEquals(3L, state?.bookmarkCount, "rollback MUST restore pre-tap bookmarkCount (3)")
            assertEquals(PendingState.None, state?.pendingBookmarkWrite, "rollback MUST clear pendingBookmarkWrite")
        }

    @Test
    fun `toggleBookmark from bookmarked state clears isBookmarked and calls unbookmark`() =
        runTest {
            val bookmarks = FakeBookmarkRepository()
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)
            cache.seedDirectly("at://post-bm-on", PostInteractionState(isBookmarked = true, bookmarkCount = 5))

            val result = cache.toggleBookmark("at://post-bm-on", "bafyON")
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            val state = cache.state.value["at://post-bm-on"]
            assertEquals(false, state?.isBookmarked, "isBookmarked MUST flip to false")
            assertEquals(4L, state?.bookmarkCount, "bookmarkCount MUST decrement from 5 to 4")
            assertEquals(1, bookmarks.unbookmarkCalls.get(), "unbookmark() MUST be called exactly once")
            assertEquals(0, bookmarks.bookmarkCalls.get(), "bookmark() MUST NOT be called")
        }

    @Test
    fun `toggleBookmark is single-flight per postUri — double-tap is absorbed`() =
        runTest {
            val bookmarks = FakeBookmarkRepository().apply { nextDelayMs = 1_000 }
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)

            val first = async { cache.toggleBookmark("at://post-bm-sf", "bafySF") }
            val second = async { cache.toggleBookmark("at://post-bm-sf", "bafySF") }
            advanceUntilIdle()

            assertTrue(first.await().isSuccess)
            assertTrue(second.await().isSuccess, "second toggle MUST return synthetic success (no error)")
            assertEquals(1, bookmarks.bookmarkCalls.get(), "single-flight: bookmark() MUST be called exactly once")
            assertEquals(0, bookmarks.unbookmarkCalls.get(), "single-flight: second tap absorbed, not inverted")
        }

    @Test
    fun `toggleLike is single-flight per postUri — double-tap is absorbed`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextDelayMs = 1_000 // hold the in-flight call so a second arrives mid-flight
                    nextLikeResult = Result.success(AtUri("at://did:plc:viewer/app.bsky.feed.like/x"))
                }
            val cache = newCache(fake)

            // Fire two like calls back-to-back without awaiting the first.
            val first = async { cache.toggleLike("at://post-sf", "bafySF") }
            val second = async { cache.toggleLike("at://post-sf", "bafySF") }
            advanceUntilIdle()

            val firstResult = first.await()
            val secondResult = second.await()

            assertTrue(firstResult.isSuccess)
            assertTrue(secondResult.isSuccess, "second toggle MUST return synthetic success (no error)")
            assertEquals(
                1,
                fake.likeCalls.get(),
                "single-flight: like() MUST be called exactly once for the same postUri",
            )
            assertEquals(
                0,
                fake.unlikeCalls.get(),
                "single-flight: unlike() MUST NOT be called — second tap must be absorbed, not inverted",
            )
        }

    @Test
    fun `a sent reply raises the parent's reply count by one`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val parent = samplePost(id = PARENT).withReplies(3)
            cache.seed(listOf(parent))

            cache.noteReplySent(PARENT)

            assertEquals(4, parent.mergeInteractionState(cache.state.value.getValue(PARENT)).stats.replyCount)
        }

    @Test
    fun `a stale reseed keeps the bumped reply count until the wire catches up`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            cache.seed(listOf(samplePost(id = PARENT).withReplies(3)))
            cache.noteReplySent(PARENT)

            // The appview hasn't counted the new reply yet.
            val stale = samplePost(id = PARENT).withReplies(3)
            cache.seed(listOf(stale))
            assertEquals(4, stale.mergeInteractionState(cache.state.value.getValue(PARENT)).stats.replyCount)

            // Once it has (plus someone else's reply), the wire wins.
            val fresh = samplePost(id = PARENT).withReplies(5)
            cache.seed(listOf(fresh))
            assertEquals(5, fresh.mergeInteractionState(cache.state.value.getValue(PARENT)).stats.replyCount)
            assertEquals(
                null,
                cache.state.value
                    .getValue(PARENT)
                    .replyCountFloor,
            )
        }

    @Test
    fun `discarding a failed reply undoes the bump`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val parent = samplePost(id = PARENT).withReplies(3)
            cache.seed(listOf(parent))
            cache.noteReplySent(PARENT)

            cache.noteReplyDiscarded(PARENT)

            assertEquals(3, parent.mergeInteractionState(cache.state.value.getValue(PARENT)).stats.replyCount)
        }

    @Test
    fun `a reply to a post no surface has loaded creates no entry`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())

            cache.noteReplySent(PARENT)

            assertEquals(null, cache.state.value[PARENT])
        }

    @Test
    fun `seed on empty cache writes wire data for every post`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val post =
                samplePost(
                    id = "at://post-seed-1",
                    viewerLikeUri = null,
                    viewerRepostUri = null,
                    likeCount = 5,
                    repostCount = 2,
                )

            cache.seed(listOf(post))

            val state = cache.state.value["at://post-seed-1"]
            assertEquals(null, state?.viewerLikeUri)
            assertEquals(null, state?.viewerRepostUri)
            assertEquals(5L, state?.likeCount)
            assertEquals(2L, state?.repostCount)
            assertEquals(PendingState.None, state?.pendingLikeWrite)
        }

    @Test
    fun `seed preserves in-flight optimistic state against stale wire data`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val pendingState =
                PostInteractionState(
                    viewerLikeUri = "at://pending:optimistic",
                    likeCount = 6,
                    pendingLikeWrite = PendingState.Pending,
                )
            cache.seedDirectly("at://post-pending", pendingState)

            // Wire data shows the like as not-yet-indexed (stale because the
            // appview hasn't caught up to the user's recent createRecord).
            val stalePost =
                samplePost(
                    id = "at://post-pending",
                    viewerLikeUri = null,
                    likeCount = 5,
                )
            cache.seed(listOf(stalePost))

            val state = cache.state.value["at://post-pending"]
            assertEquals(
                pendingState,
                state,
                "seed MUST preserve in-flight optimistic state entirely while pending",
            )
        }

    @Test
    fun `seed reseeds from wire when no write is pending and wire is fresh`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val existing = PostInteractionState(viewerLikeUri = null, likeCount = 5)
            cache.seedDirectly("at://post-reseed", existing)

            // Wire returns updated counts and a fresh-from-server like AtUri
            // (someone else may have liked between fetches).
            val freshPost =
                samplePost(
                    id = "at://post-reseed",
                    viewerLikeUri = "at://did:plc:viewer/app.bsky.feed.like/fresh",
                    likeCount = 8,
                )
            cache.seed(listOf(freshPost))

            val state = cache.state.value["at://post-reseed"]
            assertEquals("at://did:plc:viewer/app.bsky.feed.like/fresh", state?.viewerLikeUri)
            assertEquals(8L, state?.likeCount)
        }

    @Test
    fun `seed during in-flight toggleLike preserves optimistic state then promotes on success`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextDelayMs = 500 // hold the like in flight
                    nextLikeResult = Result.success(AtUri("at://did:plc:viewer/app.bsky.feed.like/promoted"))
                }
            val cache = newCache(fake)
            cache.seedDirectly("at://post-refresh", PostInteractionState(viewerLikeUri = null, likeCount = 3))

            // Fire toggleLike; it suspends inside the fake.
            val toggle = async { cache.toggleLike("at://post-refresh", "bafyRF") }
            // Run until the optimistic emission has landed but the fake is still suspended.
            runCurrent()

            // Now simulate a refresh: wire returns stale data (no like, count 3).
            val stale =
                samplePost(
                    id = "at://post-refresh",
                    viewerLikeUri = null,
                    likeCount = 3,
                )
            cache.seed(listOf(stale))

            val midFlight = cache.state.value["at://post-refresh"]
            assertEquals(
                PENDING_LIKE_SENTINEL_FOR_TEST,
                midFlight?.viewerLikeUri,
                "seed during in-flight MUST preserve the optimistic sentinel",
            )
            assertEquals(
                4L,
                midFlight?.likeCount,
                "seed during in-flight MUST preserve the optimistic count delta",
            )
            assertEquals(PendingState.Pending, midFlight?.pendingLikeWrite)

            // Now let the fake complete.
            advanceUntilIdle()
            val finalResult = toggle.await()
            assertTrue(finalResult.isSuccess)
            val final = cache.state.value["at://post-refresh"]
            assertEquals("at://did:plc:viewer/app.bsky.feed.like/promoted", final?.viewerLikeUri)
            assertEquals(4L, final?.likeCount)
            assertEquals(PendingState.None, final?.pendingLikeWrite)
        }

    @Test
    fun `clear empties the cache state`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            cache.seedDirectly("at://post-a", PostInteractionState(viewerLikeUri = null, likeCount = 1))
            cache.seedDirectly("at://post-b", PostInteractionState(viewerLikeUri = "at://like/x", likeCount = 9))
            assertEquals(2, cache.state.value.size)

            cache.clear()

            assertTrue(cache.state.value.isEmpty(), "clear MUST empty the cache state")
        }

    @Test
    fun `toggleRepost from seeded not-reposted state increments count and calls repost`() =
        runTest {
            val fake =
                FakeLikeRepostRepository().apply {
                    nextRepostResult = Result.success(AtUri("at://did:plc:viewer/app.bsky.feed.repost/r1"))
                }
            val cache = newCache(fake)
            cache.seedDirectly("at://post-rp", PostInteractionState(viewerRepostUri = null, repostCount = 2))

            val result = cache.toggleRepost("at://post-rp", "bafyRP")
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            val state = cache.state.value["at://post-rp"]
            assertEquals("at://did:plc:viewer/app.bsky.feed.repost/r1", state?.viewerRepostUri)
            assertEquals(3L, state?.repostCount)
            assertEquals(1, fake.repostCalls.get())
        }

    @Test
    fun `toggleRepost from seeded reposted state decrements count and calls unrepost`() =
        runTest {
            val fake = FakeLikeRepostRepository()
            val cache = newCache(fake)
            cache.seedDirectly(
                "at://post-unrp",
                PostInteractionState(viewerRepostUri = "at://did:plc:viewer/app.bsky.feed.repost/old", repostCount = 3),
            )

            val result = cache.toggleRepost("at://post-unrp", "bafyUNRP")
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            val state = cache.state.value["at://post-unrp"]
            assertNull(state?.viewerRepostUri)
            assertEquals(2L, state?.repostCount)
            assertEquals(1, fake.unrepostCalls.get())
        }

    @Test
    fun `markDeleted flags the post`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            cache.seed(listOf(samplePost(id = "at://post-del-1")))

            cache.markDeleted("at://post-del-1")

            assertEquals(true, cache.state.value["at://post-del-1"]?.isDeleted)
        }

    /**
     * The one that matters. The appview keeps serving a deleted post for a
     * while, so the next page load re-seeds it from the wire. If seed did not
     * treat deletion as outranking wire data, the post the user just deleted
     * would reappear on refresh.
     */
    @Test
    fun `seed does not resurrect a deleted post`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val post = samplePost(id = "at://post-del-2", likeCount = 1)
            cache.seed(listOf(post))
            cache.markDeleted("at://post-del-2")

            // The appview has not caught up and still returns the post.
            cache.seed(listOf(samplePost(id = "at://post-del-2", likeCount = 9)))

            val state = cache.state.value["at://post-del-2"]
            assertEquals(true, state?.isDeleted, "a re-seed must not clear the deletion")
            assertEquals(1L, state?.likeCount, "nor overwrite the rest of the entry")
        }

    /** Deleting a post never seen before must still register. */
    @Test
    fun `markDeleted works for a post absent from the cache`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())

            cache.markDeleted("at://post-del-3")

            assertEquals(true, cache.state.value["at://post-del-3"]?.isDeleted)
        }

    @Test
    fun `markEdited survives a stale re-seed and shows through the merge`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())
            val post = samplePost(id = "at://post-edit-1", likeCount = 2)
            cache.seed(listOf(post))
            val edit =
                PostEditOverlay(
                    cid = "bafyedited",
                    text = "fixed typo",
                    facets = kotlinx.collections.immutable.persistentListOf(),
                    langs = kotlinx.collections.immutable.persistentListOf("es"),
                    editedAt = kotlin.time.Instant.parse("2026-12-17T10:02:00Z"),
                )

            cache.markEdited("at://post-edit-1", edit)
            // A page loaded before the edit re-seeds the old version.
            cache.seed(listOf(samplePost(id = "at://post-edit-1", likeCount = 3)))

            val state = requireNotNull(cache.state.value["at://post-edit-1"])
            val merged = post.mergeInteractionState(state)
            assertEquals("fixed typo", merged.text)
            assertEquals("bafyedited", merged.cid)
            assertEquals(listOf("es"), merged.langs)
            assertEquals(edit.editedAt, merged.editedAt)
            assertEquals(3, merged.stats.likeCount, "counts still follow the wire")
        }

    /** An entry made up for an unseen post would merge zero counts over it. */
    @Test
    fun `markEdited ignores a post no surface has seeded`() =
        runTest {
            val cache = newCache(FakeLikeRepostRepository())

            cache.markEdited(
                "at://post-edit-2",
                PostEditOverlay(
                    cid = "bafy",
                    text = "x",
                    facets = kotlinx.collections.immutable.persistentListOf(),
                    langs = kotlinx.collections.immutable.persistentListOf(),
                    editedAt = kotlin.time.Instant.parse("2026-12-17T10:02:00Z"),
                ),
            )

            assertEquals(null, cache.state.value["at://post-edit-2"])
        }

    @Test
    fun `toggleRepost rolls back state and returns failure on network error`() =
        runTest {
            val networkFailure = IllegalStateException("net down")
            val fake =
                FakeLikeRepostRepository().apply {
                    nextRepostResult = Result.failure(networkFailure)
                }
            val cache = newCache(fake)
            val initial = PostInteractionState(viewerRepostUri = null, repostCount = 4)
            cache.seedDirectly("at://post-rp-fail", initial)

            val result = cache.toggleRepost("at://post-rp-fail", "bafyRPFAIL")
            advanceUntilIdle()

            assertTrue(result.isFailure)
            assertEquals(networkFailure, result.exceptionOrNull())
            val state = cache.state.value["at://post-rp-fail"]
            assertEquals(initial.viewerRepostUri, state?.viewerRepostUri)
            assertEquals(initial.repostCount, state?.repostCount)
            assertEquals(PendingState.None, state?.pendingRepostWrite)
        }

    // -- Test helpers ---------------------------------------------------------

    // ── set, never toggle (a like a guest tapped before signing in) ─────────

    @Test
    fun `setLiked true on a post already liked sends nothing and leaves it liked`() =
        runTest {
            val fake = FakeLikeRepostRepository()
            val cache = newCache(fake)
            val liked = PostInteractionState(viewerLikeUri = "at://did:plc:viewer/app.bsky.feed.like/old", likeCount = 5)
            cache.seedDirectly("at://post-set", liked)

            val result = cache.setLiked("at://post-set", "bafySET", liked = true)
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            assertEquals(liked, cache.state.value["at://post-set"])
            assertEquals(0, fake.likeCalls.get())
            assertEquals(0, fake.unlikeCalls.get(), "an existing like MUST NOT be undone")
        }

    @Test
    fun `setLiked true on a post not liked likes it once`() =
        runTest {
            val fake = FakeLikeRepostRepository()
            val cache = newCache(fake)
            cache.seedDirectly("at://post-set", PostInteractionState(viewerLikeUri = null, likeCount = 5))

            val result = cache.setLiked("at://post-set", "bafySET", liked = true)
            advanceUntilIdle()

            assertTrue(result.isSuccess)
            assertEquals(6L, cache.state.value["at://post-set"]?.likeCount)
            assertEquals(1, fake.likeCalls.get())
        }

    @Test
    fun `setReposted true on a post already reposted sends nothing`() =
        runTest {
            val fake = FakeLikeRepostRepository()
            val cache = newCache(fake)
            cache.seedDirectly(
                "at://post-set",
                PostInteractionState(viewerRepostUri = "at://did:plc:viewer/app.bsky.feed.repost/old", repostCount = 2),
            )

            assertTrue(cache.setReposted("at://post-set", "bafySET", reposted = true).isSuccess)
            advanceUntilIdle()

            assertEquals(0, fake.repostCalls.get())
            assertEquals(0, fake.unrepostCalls.get())
            assertEquals(2L, cache.state.value["at://post-set"]?.repostCount)
        }

    @Test
    fun `setReposted true on a post not reposted reposts it once`() =
        runTest {
            val fake = FakeLikeRepostRepository()
            val cache = newCache(fake)

            assertTrue(cache.setReposted("at://post-set", "bafySET", reposted = true).isSuccess)
            advanceUntilIdle()

            assertEquals(1, fake.repostCalls.get())
        }

    @Test
    fun `setBookmarked true on a post already bookmarked sends nothing`() =
        runTest {
            val bookmarks = FakeBookmarkRepository()
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)
            cache.seedDirectly("at://post-set", PostInteractionState(isBookmarked = true, bookmarkCount = 1))

            assertTrue(cache.setBookmarked("at://post-set", "bafySET", bookmarked = true).isSuccess)
            advanceUntilIdle()

            assertEquals(0, bookmarks.bookmarkCalls.get())
            assertEquals(0, bookmarks.unbookmarkCalls.get())
            assertEquals(true, cache.state.value["at://post-set"]?.isBookmarked)
        }

    @Test
    fun `setBookmarked true on a post not bookmarked bookmarks it once`() =
        runTest {
            val bookmarks = FakeBookmarkRepository()
            val cache = newCache(FakeLikeRepostRepository(), bookmarks)

            assertTrue(cache.setBookmarked("at://post-set", "bafySET", bookmarked = true).isSuccess)
            advanceUntilIdle()

            assertEquals(1, bookmarks.bookmarkCalls.get())
        }

    private fun TestScope.newCache(
        fake: FakeLikeRepostRepository,
        bookmarks: FakeBookmarkRepository = FakeBookmarkRepository(),
    ): DefaultPostInteractionsCache =
        DefaultPostInteractionsCache(
            likeRepostRepository = fake,
            bookmarkRepository = bookmarks,
            threadMuteRepository = FakeThreadMuteRepository(),
            pinnedPostRepository = FakePinnedPostRepository(),
            subscriptionRepository = FakeSubscriptionRepository(),
            applicationScope = this,
        )

    /**
     * Direct injection helper for tests that need pre-existing state without
     * going through `seed(posts: List<PostUi>)`. Uses the [DefaultPostInteractionsCache.putForTest]
     * `@TestOnly` seam for type-safety across refactors — no reflection.
     */
    private fun DefaultPostInteractionsCache.seedDirectly(
        postUri: String,
        state: PostInteractionState,
    ) {
        putForTest(postUri, state)
    }

    private fun samplePost(
        id: String = "at://did:plc:author/app.bsky.feed.post/p1",
        viewerLikeUri: String? = null,
        viewerRepostUri: String? = null,
        likeCount: Int = 0,
        repostCount: Int = 0,
    ): PostUi =
        PostUi(
            id = id,
            cid = "bafyreifake",
            author =
                AuthorUi(
                    did = "did:plc:author",
                    handle = "author.bsky.social",
                    displayName = "Author",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2025-01-01T00:00:00Z"),
            text = "",
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(likeCount = likeCount, repostCount = repostCount),
            viewer =
                ViewerStateUi(
                    likeUri = viewerLikeUri,
                    repostUri = viewerRepostUri,
                ),
            repostedBy = null,
        )

    private fun PostUi.withReplies(count: Int): PostUi = copy(stats = stats.copy(replyCount = count))
}
