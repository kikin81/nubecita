package net.kikin.nubecita.core.postinteractions.internal

import app.cash.turbine.test
import io.github.kikin81.atproto.runtime.AtUri
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.analytics.InteractPost
import net.kikin.nubecita.core.analytics.LinkCardAction
import net.kikin.nubecita.core.analytics.LinkCardTap
import net.kikin.nubecita.core.analytics.PostAction
import net.kikin.nubecita.core.analytics.PostMenuAction
import net.kikin.nubecita.core.analytics.PostMenuSelect
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.PostTextTap
import net.kikin.nubecita.core.analytics.PostTextTarget
import net.kikin.nubecita.core.analytics.Share
import net.kikin.nubecita.core.analytics.ShareMethod
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.InteractionEffect
import net.kikin.nubecita.core.postinteractions.InteractionError
import net.kikin.nubecita.core.postinteractions.InteractionNotice
import net.kikin.nubecita.core.postinteractions.PostDeletionListener
import net.kikin.nubecita.core.postinteractions.PostDeletionRepository
import net.kikin.nubecita.core.postinteractions.PostTapMarkers
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.LinkCardTarget
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultPostInteractionHandlerTest {
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val analytics = RecordingAnalyticsClient()
    private val fakeCache = FakePostInteractionsCacheForHandler()
    private val fakeMuteRepo = FakeMuteRepositoryForHandler()
    private val fakeDeletionRepo = FakePostDeletionRepository()
    private val deletionListener = RecordingPostDeletionListener()
    private val reviewManager = mockk<ReviewManager>(relaxed = true)
    private val session = MutableStateFlow<SessionState>(SessionState.Loading)
    private val sessionStateProvider =
        object : SessionStateProvider {
            override val state = session

            override suspend fun refresh() = Unit
        }

    private fun makeHandler(): DefaultPostInteractionHandler =
        DefaultPostInteractionHandler(
            cache = fakeCache,
            muteRepository = fakeMuteRepo,
            postDeletionRepository = fakeDeletionRepo,
            postDeletionListeners = setOf(deletionListener),
            analytics = analytics,
            reviewManager = reviewManager,
            sessionStateProvider = sessionStateProvider,
        )

    /** Likes are the reader path's proof of real use; an unlike must not count. */
    @Test
    fun `a like counts toward a review, an unlike doesn't`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.onLike(unlikedPost())
            advanceUntilIdle()
            handler.onLike(likedPost())
            advanceUntilIdle()

            coVerify(exactly = 1) { reviewManager.recordLike() }
        }

    private fun unlikedPost(
        id: String = "at://did:plc:author/app.bsky.feed.post/post-1",
        cid: String = "bafy123",
        authorDid: String = "did:plc:author",
        handle: String = "alice.bsky.social",
    ): PostUi =
        PostUi(
            id = id,
            cid = cid,
            author =
                AuthorUi(
                    did = authorDid,
                    handle = handle,
                    displayName = "Alice",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2026-04-25T12:00:00Z"),
            text = "Hello from test.",
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(isLikedByViewer = false),
            repostedBy = null,
        )

    private fun likedPost(
        id: String = "at://did:plc:author/app.bsky.feed.post/post-1",
        cid: String = "bafy123",
    ): PostUi =
        unlikedPost(id = id, cid = cid).copy(
            viewer = ViewerStateUi(isLikedByViewer = true),
        )

    private fun unrepostedPost(
        id: String = "at://did:plc:author/app.bsky.feed.post/post-1",
        cid: String = "bafy123",
    ): PostUi =
        unlikedPost(id = id, cid = cid).copy(
            viewer = ViewerStateUi(isRepostedByViewer = false),
        )

    private fun repostedPost(
        id: String = "at://did:plc:author/app.bsky.feed.post/post-1",
        cid: String = "bafy123",
    ): PostUi =
        unlikedPost(id = id, cid = cid).copy(
            viewer = ViewerStateUi(isRepostedByViewer = true),
        )

    // ──────────────────────────────────────────────────────────────────────────
    // Signed out: ask for sign-in, touch nothing
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `a guest's like, repost and bookmark ask for sign-in and leave the cache alone`() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onLike(post)
                assertEquals(
                    InteractionEffect.RequireSignIn(PendingAction.Like(post.id, post.cid), SignInTrigger.Like),
                    awaitItem(),
                )
                handler.onRepost(post)
                assertEquals(
                    InteractionEffect.RequireSignIn(PendingAction.Repost(post.id, post.cid), SignInTrigger.Repost),
                    awaitItem(),
                )
                handler.onBookmark(post)
                assertEquals(
                    InteractionEffect.RequireSignIn(PendingAction.Bookmark(post.id, post.cid), SignInTrigger.Bookmark),
                    awaitItem(),
                )
                expectNoEvents()
            }
            advanceUntilIdle()

            assertEquals(0, fakeCache.toggleLikeCalls)
            assertEquals(0, fakeCache.toggleRepostCalls)
            assertEquals(0, fakeCache.toggleBookmarkCalls)
            assertEquals(emptyList<Any>(), analytics.events)
            assertEquals(PostTapMarkers(), handler.tapMarkers.value)
        }

    @Test
    fun `a guest's subscribe asks for sign-in and writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = articlePost(isSubscribed = false)

            handler.interactionEffects.test {
                handler.onSubscribe(post)
                assertEquals(InteractionEffect.RequireSignIn(PendingAction.Subscribe(post.id), SignInTrigger.Subscribe), awaitItem())
                expectNoEvents()
            }

            assertEquals(emptyList<Any>(), fakeCache.setSubscribedArgs)
            assertEquals(emptyList<Any>(), analytics.events)
        }

    @Test
    fun `onSubscribe asks for the opposite of what the card shows, and is counted`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.PostDetail, this)

            listOf(false, true).forEach { isSubscribed ->
                handler.onSubscribe(articlePost(isSubscribed))
                advanceUntilIdle()
            }

            assertEquals(listOf(true, false), fakeCache.setSubscribedArgs.map { it.second })
            assertEquals(
                listOf(InteractPost(PostAction.Subscribe, PostSurface.PostDetail), InteractPost(PostAction.Unsubscribe, PostSurface.PostDetail)),
                analytics.events,
            )
            assertEquals(2, fakeCache.seeded.size, "an uncached post must be seeded, or there is nothing to change")
        }

    @Test
    fun `a second subscribe tap in flight is ignored`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.setSubscribedLatch = CompletableDeferred()
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            repeat(2) { handler.onSubscribe(articlePost(isSubscribed = false)) }
            fakeCache.setSubscribedLatch?.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, fakeCache.setSubscribedArgs.size)
            assertEquals(1, analytics.events.size)
        }

    @Test
    fun `a failed subscribe shows an error`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextSetSubscribedResult = Result.failure(IOException("offline"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onSubscribe(articlePost(isSubscribed = false))
                assertEquals(InteractionEffect.ShowError(InteractionError.Network), awaitItem())
            }
        }

    @Test
    fun `a post with nothing to subscribe to does nothing, even for a guest`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                listOf(SessionState.SignedOut, SessionState.Loading).forEach {
                    session.value = it
                    handler.onSubscribe(unlikedPost())
                    handler.onSubscribe(articlePost(isSubscribed = null))
                }
                advanceUntilIdle()
                expectNoEvents()
            }

            assertEquals(emptyList<Any>(), fakeCache.setSubscribedArgs)
        }

    /** [isSubscribed] null: the server didn't say. */
    private fun articlePost(isSubscribed: Boolean?): PostUi {
        val subscription = isSubscribed?.let { SubscriptionUi("at://did:plc:fake/site.standard.publication/1", isSubscribed = it) }
        val publication = PublicationUi("https://fieldnotes.example", "fieldnotes.example", "Field Notes", null, 630, subscription)
        return unlikedPost().copy(
            embed =
                EmbedUi.External(
                    uri = "https://fieldnotes.example/slow",
                    domain = "fieldnotes.example",
                    title = "A slow garden",
                    description = "",
                    thumbUrl = null,
                    standardSite = StandardSiteUi.Publication(publication),
                ),
        )
    }

    @Test
    fun `a guest's account-only menu actions ask for sign-in and write nothing`() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()
            val accountOnly =
                listOf(
                    PostOverflowAction.ReportPost,
                    PostOverflowAction.ReportAuthor,
                    PostOverflowAction.MuteAuthor,
                    PostOverflowAction.UnmuteAuthor,
                    PostOverflowAction.BlockAuthor,
                    PostOverflowAction.UnblockAuthor,
                    PostOverflowAction.MuteThread,
                    PostOverflowAction.UnmuteThread,
                    PostOverflowAction.DeletePost,
                    PostOverflowAction.EditPost,
                    PostOverflowAction.PinPost,
                    PostOverflowAction.UnpinPost,
                )
            assertTrue(accountOnly.all { it.needsAccount })

            handler.interactionEffects.test {
                accountOnly.forEach { action ->
                    handler.onOverflowAction(post, action)
                    assertEquals(
                        InteractionEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other),
                        awaitItem(),
                        "$action",
                    )
                }
                expectNoEvents()
            }
            advanceUntilIdle()

            assertEquals(emptyList<String>(), fakeMuteRepo.muteActorCalls)
            assertEquals(emptyList<String>(), fakeMuteRepo.unmuteActorCalls)
        }

    @Test
    fun `a guest can still copy and translate a post`() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.SignedOut
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.CopyPostText)
                assertEquals(InteractionEffect.CopyPostText(post.text), awaitItem())
                handler.onOverflowAction(post, PostOverflowAction.TranslatePost)
                assertTrue(awaitItem() is InteractionEffect.OpenTranslation)
                handler.onOverflowAction(post, PostOverflowAction.OpenInNewWindow)
                assertEquals(InteractionEffect.OpenInNewWindow(post.id), awaitItem())
            }
        }

    @Test
    fun `while the session is still loading a like goes through`() =
        runTest(mainDispatcher.dispatcher) {
            session.value = SessionState.Loading
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.onLike(unlikedPost())
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleLikeCalls)
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Like / Unlike
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `onLike on unliked post calls toggleLike, fires Like analytics, sets tapMarker`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.onLike(post)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleLikeCalls)
            assertEquals(post.id, fakeCache.lastToggleLikeArgs.first().first)
            assertEquals(listOf(InteractPost(PostAction.Like, PostSurface.Feed)), analytics.events)
            assertEquals(post.id, handler.tapMarkers.value.lastLikeTapPostUri)
        }

    @Test
    fun `onLike on liked post fires Unlike analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.onLike(likedPost())
            advanceUntilIdle()

            assertEquals(listOf(InteractPost(PostAction.Unlike, PostSurface.Feed)), analytics.events)
        }

    @Test
    fun `onBookmark on un-bookmarked post calls toggleBookmark and fires Bookmark analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost() // isBookmarked defaults to false

            handler.onBookmark(post)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleBookmarkCalls)
            assertEquals(post.id, fakeCache.lastToggleBookmarkArgs.first().first)
            assertEquals(listOf(InteractPost(PostAction.Bookmark, PostSurface.Feed)), analytics.events)
        }

    @Test
    fun `onBookmark on bookmarked post fires Unbookmark analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost().let { it.copy(viewer = it.viewer.copy(isBookmarked = true)) }

            handler.onBookmark(post)
            advanceUntilIdle()

            assertEquals(listOf(InteractPost(PostAction.Unbookmark, PostSurface.Feed)), analytics.events)
        }

    @Test
    fun `two rapid onBookmark calls for same post fire toggleBookmark and analytics exactly once`() =
        runTest(mainDispatcher.dispatcher) {
            val latch = CompletableDeferred<Unit>()
            fakeCache.toggleBookmarkLatch = latch

            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            // First tap launches and suspends in the cache; second arrives while in flight.
            handler.onBookmark(post)
            handler.onBookmark(post)

            latch.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleBookmarkCalls, "toggleBookmark MUST be called exactly once")
            assertEquals(1, analytics.events.size, "analytics MUST fire exactly once")
        }

    @Test
    fun `two rapid onLike calls for same post fire toggleLike and analytics exactly once`() =
        runTest(mainDispatcher.dispatcher) {
            // Make the first toggleLike suspend until we release it
            val latch = CompletableDeferred<Unit>()
            fakeCache.toggleLikeLatch = latch

            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            // First tap — launches, suspends in cache
            handler.onLike(post)
            // Second tap arrives before latch releases (job still active)
            handler.onLike(post)

            // Release the latch so the first call can complete
            latch.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleLikeCalls, "toggleLike MUST be called exactly once")
            assertEquals(1, analytics.events.size, "analytics MUST fire exactly once")
        }

    @Test
    fun `onLike failure emits ShowError effect`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleLikeResult = Result.failure(RuntimeException("oops"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onLike(unlikedPost())
                advanceUntilIdle()

                val effect = awaitItem()
                assert(effect is InteractionEffect.ShowError) {
                    "expected ShowError but got $effect"
                }
            }
        }

    @Test
    fun `onLike with CancellationException does not emit ShowError effect`() =
        runTest(mainDispatcher.dispatcher) {
            // CancellationException must be rethrown (cooperative cancellation),
            // not mapped to InteractionError. No ShowError should reach the
            // collector when the coroutine is cancelled mid-flight.
            fakeCache.nextToggleLikeResult = Result.failure(CancellationException("cancelled"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onLike(unlikedPost())
                advanceUntilIdle()

                expectNoEvents()
            }
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Repost / Unrepost
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `onRepost on unreposted post calls toggleRepost, fires Repost analytics, sets tapMarker`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unrepostedPost()

            handler.onRepost(post)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleRepostCalls)
            assertEquals(post.id, fakeCache.lastToggleRepostArgs.first().first)
            assertEquals(listOf(InteractPost(PostAction.Repost, PostSurface.Feed)), analytics.events)
            assertEquals(post.id, handler.tapMarkers.value.lastRepostTapPostUri)
        }

    @Test
    fun `onRepost on reposted post fires Unrepost analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.onRepost(repostedPost())
            advanceUntilIdle()

            assertEquals(listOf(InteractPost(PostAction.Unrepost, PostSurface.Feed)), analytics.events)
        }

    @Test
    fun `two rapid onRepost calls for same post fire toggleRepost and analytics exactly once`() =
        runTest(mainDispatcher.dispatcher) {
            val latch = CompletableDeferred<Unit>()
            fakeCache.toggleRepostLatch = latch

            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unrepostedPost()

            handler.onRepost(post)
            handler.onRepost(post)

            latch.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, fakeCache.toggleRepostCalls, "toggleRepost MUST be called exactly once")
            assertEquals(1, analytics.events.size, "analytics MUST fire exactly once")
        }

    @Test
    fun `onRepost failure emits ShowError effect`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleRepostResult = Result.failure(RuntimeException("net"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onRepost(unrepostedPost())
                advanceUntilIdle()

                val effect = awaitItem()
                assert(effect is InteractionEffect.ShowError) {
                    "expected ShowError but got $effect"
                }
            }
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Share
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `recordOverflowAction logs the menu choice on the bound surface without acting`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.PostDetail, this)

            handler.recordOverflowAction(PostOverflowAction.BlockAuthor)
            handler.recordOverflowAction(PostOverflowAction.CopyPostText)

            assertEquals(
                listOf(
                    PostMenuSelect(PostMenuAction.BlockAuthor, PostSurface.PostDetail),
                    PostMenuSelect(PostMenuAction.CopyText, PostSurface.PostDetail),
                ),
                analytics.events,
            )
        }

    @Test
    fun `every overflow action maps to a distinct menu action`() {
        val all =
            listOf(
                PostOverflowAction.ReportPost,
                PostOverflowAction.ReportAuthor,
                PostOverflowAction.MuteAuthor,
                PostOverflowAction.UnmuteAuthor,
                PostOverflowAction.BlockAuthor,
                PostOverflowAction.UnblockAuthor,
                PostOverflowAction.MuteThread,
                PostOverflowAction.UnmuteThread,
                PostOverflowAction.CopyPostText,
                PostOverflowAction.TranslatePost,
                PostOverflowAction.DeletePost,
                PostOverflowAction.PinPost,
                PostOverflowAction.UnpinPost,
                PostOverflowAction.EditPost,
                PostOverflowAction.OpenInNewWindow,
            )
        assertEquals(all.size, all.map { it.toMenuAction() }.toSet().size)
    }

    @Test
    fun `recordLinkCardTap logs what kind of link was opened`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Bookmarks, this)

            LinkCardTarget.entries.forEach(handler::recordLinkCardTap)

            assertEquals(
                listOf(LinkCardAction.OpenArticle, LinkCardAction.OpenPublication, LinkCardAction.OpenLink)
                    .map { LinkCardTap(it, PostSurface.Bookmarks) },
                analytics.events,
            )
        }

    @Test
    fun `recordFacetTap logs only the kind of text target`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.recordFacetTap(FacetTarget.Tag(tag = "kotlin", authorHandle = null))
            handler.recordFacetTap(FacetTarget.Tag(tag = "\$BTC", authorHandle = null))
            handler.recordFacetTap(FacetTarget.Mention(did = "did:plc:x"))
            handler.recordFacetTap(FacetTarget.Link(uri = "https://example.com"))

            assertEquals(
                listOf(PostTextTarget.Hashtag, PostTextTarget.Cashtag, PostTextTarget.Mention, PostTextTarget.Link)
                    .map { PostTextTap(it, PostSurface.Feed) },
                analytics.events,
            )
        }

    @Test
    fun `onShare emits SharePost effect and fires Share analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onShare(post)

                val effect = awaitItem()
                assert(effect is InteractionEffect.SharePost) {
                    "expected SharePost but got $effect"
                }
            }

            assertEquals(listOf(Share(ShareMethod.ShareSheet, PostSurface.Feed)), analytics.events)
        }

    @Test
    fun `onShareLongPress emits CopyPermalink effect and fires CopyLink analytics`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onShareLongPress(post)

                val effect = awaitItem()
                assert(effect is InteractionEffect.CopyPermalink) {
                    "expected CopyPermalink but got $effect"
                }
            }

            assertEquals(listOf(Share(ShareMethod.CopyLink, PostSurface.Feed)), analytics.events)
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Reply / Quote
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `onReply emits NavigateToComposer with replyToUri set`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onReply(post)

                val effect = awaitItem() as InteractionEffect.NavigateToComposer
                assertEquals(post.id, effect.replyToUri)
                assertNull(effect.quoteUri)
            }
        }

    @Test
    fun `onQuote emits NavigateToComposer with quoteUri set`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onQuote(post)

                val effect = awaitItem() as InteractionEffect.NavigateToComposer
                assertNull(effect.replyToUri)
                assertEquals(post.id, effect.quoteUri)
            }
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Overflow actions
    // ──────────────────────────────────────────────────────────────────────────

    @Test
    fun `onOverflowAction MuteAuthor calls muteRepository`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.onOverflowAction(post, PostOverflowAction.MuteAuthor)
            advanceUntilIdle()

            assertEquals(listOf(post.author.did), fakeMuteRepo.muteActorCalls)
        }

    @Test
    fun `onOverflowAction ReportPost emits NavigateToReport`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.ReportPost)

                val effect = awaitItem() as InteractionEffect.NavigateToReport
                assertEquals(post, effect.post)
            }
        }

    @Test
    fun `onOverflowAction ReportAuthor emits NavigateToReportAccount`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.ReportAuthor)

                val effect = awaitItem() as InteractionEffect.NavigateToReportAccount
                assertEquals(post.author.did, effect.did)
            }
        }

    @Test
    fun `onOverflowAction BlockAuthor emits NavigateToBlock`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.BlockAuthor)

                val effect = awaitItem() as InteractionEffect.NavigateToBlock
                assertEquals(post.author.did, effect.did)
                assertEquals(post.author.handle, effect.handle)
            }
        }

    @Test
    fun `onOverflowAction UnblockAuthor emits ShowComingSoon`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.UnblockAuthor)

                val effect = awaitItem() as InteractionEffect.ShowComingSoon
                assertEquals(PostOverflowAction.UnblockAuthor, effect.action)
            }
        }

    @Test
    fun `onOverflowAction MuteThread toggles the thread mute and emits ThreadMuted`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleThreadMuteResult = Result.success(true)
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.MuteThread)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.ThreadMuted, effect.notice)
            }
            assertEquals(listOf("at://did:plc:author/app.bsky.feed.post/post-1"), fakeCache.toggleThreadMuteArgs)
        }

    @Test
    fun `onOverflowAction UnmuteThread emits ThreadUnmuted`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleThreadMuteResult = Result.success(false)
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.UnmuteThread)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.ThreadUnmuted, effect.notice)
            }
        }

    @Test
    fun `a failed MuteThread emits MuteThreadFailed`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleThreadMuteResult = Result.failure(RuntimeException("boom"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.MuteThread)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.MuteThreadFailed, effect.notice)
            }
        }

    @Test
    fun `a failed UnmuteThread emits UnmuteThreadFailed`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextToggleThreadMuteResult = Result.failure(RuntimeException("boom"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.UnmuteThread)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.UnmuteThreadFailed, effect.notice)
            }
        }

    @Test
    fun `onOverflowAction PinPost toggles the pin and emits PostPinned`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextTogglePinResult = Result.success(true)
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.PinPost)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.PostPinned, effect.notice)
            }
            assertEquals(listOf("at://did:plc:author/app.bsky.feed.post/post-1" to "bafy123"), fakeCache.togglePinArgs)
        }

    @Test
    fun `onOverflowAction UnpinPost emits PostUnpinned`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextTogglePinResult = Result.success(false)
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.UnpinPost)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.PostUnpinned, effect.notice)
            }
        }

    @Test
    fun `a failed PinPost emits PinFailed`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextTogglePinResult = Result.failure(RuntimeException("boom"))
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.PinPost)

                val effect = awaitItem() as InteractionEffect.ShowNotice
                assertEquals(InteractionNotice.PinFailed, effect.notice)
            }
        }

    @Test
    fun `pin seeds an uncached post and passes the explicit target`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.UnpinPost)
                awaitItem()
            }

            assertEquals(listOf(post), fakeCache.seeded)
            assertEquals(listOf<Boolean?>(false), fakeCache.togglePinTargets)
        }

    @Test
    fun `an ignored pin tap emits nothing`() =
        runTest(mainDispatcher.dispatcher) {
            fakeCache.nextTogglePinResult = Result.success(null)
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.PinPost)

                expectNoEvents()
            }
        }

    @Test
    fun `onOverflowAction CopyPostText emits CopyPostText with the post's text`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.Feed, this)

            handler.interactionEffects.test {
                handler.onOverflowAction(unlikedPost(), PostOverflowAction.CopyPostText)

                val effect = awaitItem() as InteractionEffect.CopyPostText
                assertEquals("Hello from test.", effect.text)
            }
        }

    // ──────────────────────────────────────────────────────────────────────────
    // Surface attribution
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * The gate that matters most in this file: tapping Delete in the menu must
     * NOT delete. `deleteRecord` cannot be undone, so the menu action only asks
     * the surface to confirm; nothing reaches the repository until the user
     * answers.
     */
    @Test
    fun `DeletePost asks for confirmation and deletes nothing`() =
        runTest {
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onOverflowAction(post, PostOverflowAction.DeletePost)

                assertEquals(InteractionEffect.ConfirmDeletePost(post), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(fakeDeletionRepo.deleted.isEmpty(), "the menu action alone must not delete")
        }

    @Test
    fun `a confirmed delete removes the record and reports it`() =
        runTest {
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(post)

                assertEquals(InteractionEffect.PostDeleted(post), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf(post.id), fakeDeletionRepo.deleted)
        }

    /**
     * A failed delete must not report success — a surface acting on
     * [InteractionEffect.PostDeleted] removes the item outright, so emitting it
     * on failure would hide a post that is still live on the network.
     */
    @Test
    fun `a failed delete reports an error, not a deletion`() =
        runTest {
            fakeDeletionRepo.result = Result.failure(RuntimeException("boom"))
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(unlikedPost())

                val effect = awaitItem()
                assertTrue(
                    effect is InteractionEffect.ShowError,
                    "expected ShowError, got $effect — a surface would have removed a live post",
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    /**
     * The in-memory deletion flag dies with the process, so a persisted store
     * that is not told keeps the post, and it comes back on the next launch.
     */
    @Test
    fun `a confirmed delete tells the listeners`() =
        runTest {
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(post)

                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(listOf(post.id), deletionListener.deleted)
        }

    /**
     * The surface may leave as soon as it hears about the deletion, which
     * cancels the scope this runs in. Telling it first would race the purge
     * against that cancellation.
     */
    @Test
    fun `listeners run before the surface hears about the deletion`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            deletionListener.gate = gate
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(post)
                runCurrent()
                expectNoEvents()

                gate.complete(Unit)
                assertEquals(InteractionEffect.PostDeleted(post), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    /**
     * A surface hides a sent post's local copy only while its row is loaded.
     * Marking the post first would drop the row while the store still held the
     * copy, flashing the deleted post back on screen.
     */
    @Test
    fun `listeners run before the post is marked deleted`() =
        runTest {
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()
            var markedWhenTold: Boolean? = null
            deletionListener.onDeleted = { markedWhenTold = fakeCache.state.value[post.id]?.isDeleted == true }

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(post)

                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(false, markedWhenTold)
            assertEquals(true, fakeCache.state.value[post.id]?.isDeleted)
        }

    @Test
    fun `a failed delete tells no listener`() =
        runTest {
            fakeDeletionRepo.result = Result.failure(RuntimeException("boom"))
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(unlikedPost())

                awaitItem()
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(deletionListener.deleted.isEmpty(), "the post is still live, so nothing may forget it")
        }

    /**
     * The record is gone either way. Reporting the local failure as an error
     * would invite a retry that the PDS answers with record-not-found.
     */
    @Test
    fun `a failing listener does not undo the deletion`() =
        runTest {
            deletionListener.failure = RuntimeException("disk full")
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.interactionEffects.test {
                handler.onConfirmDeletePost(post)

                assertEquals(InteractionEffect.PostDeleted(post), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(true, fakeCache.state.value[post.id]?.isDeleted, "every surface must still drop it")
        }

    /**
     * Until 8vsx.3 removes the post from the list, a deleted post stays on
     * screen and a second confirmation is easy to reach. The second call would
     * get a record-not-found from the PDS and surface an error for a post that
     * was in fact deleted, so an in-flight repeat is ignored.
     */
    @Test
    fun `a second delete while one is in flight is ignored`() =
        runTest {
            fakeDeletionRepo.gate = CompletableDeferred()
            val handler = makeHandler().also { it.bind(PostSurface.Feed, backgroundScope) }
            val post = unlikedPost()

            handler.onConfirmDeletePost(post)
            handler.onConfirmDeletePost(post)
            fakeDeletionRepo.gate?.complete(Unit)
            runCurrent()

            assertEquals(listOf(post.id), fakeDeletionRepo.deleted, "the repeat must not reach the network")
            assertEquals(
                listOf(PostMenuSelect(PostMenuAction.DeleteConfirmed, PostSurface.Feed)),
                analytics.events,
                "the ignored repeat must not count as a second delete",
            )
        }

    @Test
    fun `analytics event carries the bound surface`() =
        runTest(mainDispatcher.dispatcher) {
            val handler = makeHandler()
            handler.bind(PostSurface.PostDetail, this)

            handler.onLike(unlikedPost())
            advanceUntilIdle()

            assertEquals(
                listOf(InteractPost(PostAction.Like, PostSurface.PostDetail)),
                analytics.events,
            )
        }
}

/**
 * In-memory [PostDeletionRepository]. Records the URIs it was asked to delete
 * so a test can assert the confirmed path reached the network boundary, and
 * can be told to fail so the failure arm is exercised too.
 */
private class FakePostDeletionRepository : PostDeletionRepository {
    val deleted = mutableListOf<String>()
    var result: Result<Unit> = Result.success(Unit)

    /** Set to hold the call open so a concurrent second call can be attempted. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun deletePost(postUri: AtUri): Result<Unit> {
        deleted += postUri.raw
        gate?.await()
        return result
    }
}

private class RecordingPostDeletionListener : PostDeletionListener {
    val deleted = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null
    var failure: Throwable? = null
    var onDeleted: () -> Unit = {}

    override suspend fun onPostDeleted(postUri: String) {
        gate?.await()
        onDeleted()
        failure?.let { throw it }
        deleted += postUri
    }
}
