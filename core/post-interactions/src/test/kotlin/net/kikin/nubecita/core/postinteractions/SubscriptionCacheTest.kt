package net.kikin.nubecita.core.postinteractions

import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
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
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.data.models.publication
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/** Subscribing in [DefaultPostInteractionsCache]: one write, shown on every post of the publication. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SubscriptionCacheTest {
    private val repo = FakeSubscriptionRepository()

    @Test
    fun `subscribing changes every post of the publication before the write returns`() =
        runTest {
            repo.gate = CompletableDeferred()
            val cache = newCache(post(A), post(B), post(C, publicationUri = OTHER))

            val write = async { cache.setSubscribed(A, subscribed = true) }
            runCurrent()

            listOf(A, B).forEach { assertEquals(SubscriptionUi(FIELD_NOTES, isSubscribed = true) to 631L, cache.shown(it)) }
            assertEquals(SubscriptionUi(OTHER, isSubscribed = false) to 630L, cache.shown(C, OTHER))

            repo.gate?.complete(Unit)
            assertEquals(Result.success(Unit), write.await())
            assertEquals(listOf(FIELD_NOTES), repo.subscribed)
            listOf(A, B).forEach { assertEquals(SubscriptionUi(FIELD_NOTES, true, FakeSubscriptionRepository.CREATED), cache.shown(it).first) }
        }

    @Test
    fun `unsubscribing deletes the account's record`() =
        runTest {
            val cache = newCache(post(A, record = RECORD))

            assertTrue(cache.setSubscribed(A, subscribed = false).isSuccess)

            assertEquals(listOf(RECORD), repo.unsubscribed)
            assertEquals(SubscriptionUi(FIELD_NOTES, isSubscribed = false) to 629L, cache.shown(A))
        }

    @Test
    fun `subscribing and then unsubscribing deletes the record just created`() =
        runTest {
            val cache = newCache(post(A))

            cache.setSubscribed(A, subscribed = true)
            cache.setSubscribed(A, subscribed = false)

            assertEquals(listOf(FakeSubscriptionRepository.CREATED), repo.unsubscribed)
            assertEquals(SubscriptionUi(FIELD_NOTES, isSubscribed = false) to 630L, cache.shown(A))
        }

    @Test
    fun `a failure restores each post, and one that loaded meanwhile`() =
        runTest {
            repo.gate = CompletableDeferred()
            repo.failure = IllegalStateException("refused")
            val cache = newCache(post(A), post(B, count = 600))

            val write = async { cache.setSubscribed(A, subscribed = true) }
            runCurrent()
            cache.seed(listOf(post(C)))
            assertEquals(true, cache.shown(C).first?.isSubscribed)
            repo.gate?.complete(Unit)

            assertTrue(write.await().isFailure)
            val restored = SubscriptionUi(FIELD_NOTES, isSubscribed = false)
            assertEquals(listOf(restored to 630L, restored to 600L, restored to 630L), listOf(A, B, C).map { cache.shown(it) })
        }

    @Test
    fun `a failed unsubscribe can be tried again`() =
        runTest {
            repo.failure = IllegalStateException("refused")
            val cache = newCache(post(A, record = RECORD))

            cache.setSubscribed(A, subscribed = false)
            repo.failure = null
            cache.setSubscribed(A, subscribed = false)

            assertEquals(listOf(RECORD, RECORD), repo.unsubscribed)
        }

    @Test
    fun `an older answer does not undo the change, on this post or a new one`() =
        runTest {
            val cache = newCache(post(A))
            cache.setSubscribed(A, subscribed = true)

            cache.seed(listOf(post(A), post(B)))

            listOf(A, B).forEach { assertEquals(SubscriptionUi(FIELD_NOTES, true, FakeSubscriptionRepository.CREATED) to 631L, cache.shown(it)) }
        }

    @Test
    fun `an older answer does not bring a subscription back`() =
        runTest {
            val cache = newCache(post(A, record = RECORD))
            cache.setSubscribed(A, subscribed = false)

            cache.seed(listOf(post(A, record = RECORD), post(B, record = RECORD)))

            listOf(A, B).forEach { assertEquals(false, cache.shown(it).first?.isSubscribed) }
        }

    @Test
    fun `once the server agrees its answers apply again`() =
        runTest {
            val cache = newCache(post(A))
            cache.setSubscribed(A, subscribed = true)

            cache.seed(listOf(post(A, record = RECORD, count = 640)))
            assertEquals(SubscriptionUi(FIELD_NOTES, true, RECORD) to 640L, cache.shown(A))

            cache.seed(listOf(post(A)))
            assertEquals(false, cache.shown(A).first?.isSubscribed)
        }

    @Test
    fun `a second tap during the write sends nothing, from any post of the publication`() =
        runTest {
            repo.gate = CompletableDeferred()
            val cache = newCache(post(A), post(B))

            val write = async { cache.setSubscribed(A, subscribed = true) }
            runCurrent()
            assertEquals(Result.success(Unit), cache.setSubscribed(B, subscribed = false))
            repo.gate?.complete(Unit)
            write.await()

            assertEquals(emptyList<String>(), repo.unsubscribed)
            assertEquals(true, cache.shown(A).first?.isSubscribed)
        }

    @Test
    fun `an account that already subscribes writes nothing`() =
        runTest {
            val cache = newCache(post(A, record = RECORD))

            assertTrue(cache.setSubscribed(A, subscribed = true).isSuccess)

            assertEquals(emptyList<String>(), repo.subscribed)
        }

    @Test
    fun `a post without a subscription state fails and writes nothing`() =
        runTest {
            val cache = newCache(post(A, publicationUri = null))

            assertTrue(cache.setSubscribed(A, subscribed = true).isFailure)

            assertEquals(emptyList<String>(), repo.subscribed)
        }

    @Test
    fun `an unknown count stays unknown`() =
        runTest {
            val cache = newCache(post(A, count = null))

            cache.setSubscribed(A, subscribed = true)

            assertNull(cache.shown(A).second)
        }

    @Test
    fun `a write that ends after sign-out brings nothing back`() =
        runTest {
            repo.gate = CompletableDeferred()
            val cache = newCache(post(A))

            val write = async { cache.setSubscribed(A, subscribed = true) }
            runCurrent()
            cache.clear()
            repo.gate?.complete(Unit)
            write.await()

            assertTrue(cache.state.value.isEmpty())
        }

    @Test
    fun `a copy loaded before sign-in shows the subscription and does not erase it`() =
        runTest {
            // The guest's feed stays on screen after sign-in. Its posts have no viewer state.
            val cache = newCache(post(A))
            cache.setSubscribed(A, subscribed = true)
            val subscribed = SubscriptionUi(FIELD_NOTES, true, FakeSubscriptionRepository.CREATED) to 631L
            assertEquals(subscribed, cache.shown(A, publicationUri = null))

            cache.seed(listOf(post(A, publicationUri = null)))

            assertEquals(subscribed, cache.shown(A, publicationUri = null))
        }

    @Test
    fun `a like keeps the subscription`() =
        runTest {
            val cache = newCache(post(A))
            cache.setSubscribed(A, subscribed = true)

            cache.toggleLike(A, "bafy")
            cache.seed(listOf(post(A)))

            assertEquals(true, cache.shown(A).first?.isSubscribed)
        }

    /** What a card shows for the post [id]: a freshly loaded copy with the cached state merged in. */
    private fun DefaultPostInteractionsCache.shown(
        id: String,
        publicationUri: String? = FIELD_NOTES,
    ): Pair<SubscriptionUi?, Long?> {
        val merged = post(id, publicationUri).mergeInteractionState(requireNotNull(state.value[id])).embed.publication
        return merged?.subscription to merged?.subscriberCount
    }

    private fun TestScope.newCache(vararg posts: PostUi): DefaultPostInteractionsCache =
        DefaultPostInteractionsCache(
            likeRepostRepository = FakeLikeRepostRepository(),
            bookmarkRepository = FakeBookmarkRepository(),
            threadMuteRepository = FakeThreadMuteRepository(),
            pinnedPostRepository = FakePinnedPostRepository(),
            subscriptionRepository = repo,
            applicationScope = this,
        ).apply { seed(posts.toList()) }

    private fun post(
        id: String,
        publicationUri: String? = FIELD_NOTES,
        record: String? = null,
        count: Long? = 630,
    ): PostUi {
        val subscription = publicationUri?.let { SubscriptionUi(it, isSubscribed = record != null, recordUri = record) }
        val publication = PublicationUi("https://fieldnotes.example", "fieldnotes.example", "Field Notes", null, count, subscription)
        return PostUi(
            id = id,
            cid = "bafy",
            author = AuthorUi(did = "did:plc:x", handle = "x.bsky.social", displayName = "X", avatarUrl = null),
            createdAt = Instant.parse("2025-01-01T00:00:00Z"),
            text = "",
            facets = persistentListOf(),
            embed =
                EmbedUi.External(
                    uri = "https://fieldnotes.example/slow",
                    domain = "fieldnotes.example",
                    title = "A slow garden",
                    description = "",
                    thumbUrl = null,
                    standardSite = StandardSiteUi.Article(null, null, publication),
                ),
            stats = PostStatsUi(),
            viewer = ViewerStateUi(),
            repostedBy = null,
        )
    }

    private companion object {
        const val A = "at://did:plc:a/app.bsky.feed.post/a"
        const val B = "at://did:plc:b/app.bsky.feed.post/b"
        const val C = "at://did:plc:c/app.bsky.feed.post/c"
        const val FIELD_NOTES = "at://did:plc:fake/site.standard.publication/1"
        const val OTHER = "at://did:plc:fake/site.standard.publication/2"
        const val RECORD = "at://did:plc:me/site.standard.graph.subscription/1"
    }
}
