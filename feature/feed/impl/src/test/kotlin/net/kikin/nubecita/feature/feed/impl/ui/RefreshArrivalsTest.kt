package net.kikin.nubecita.feature.feed.impl.ui

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.feedcache.CachedFeedRow
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

internal class RefreshArrivalsTest {
    private val arrivals = RefreshArrivals()

    @Test
    fun `a refresh that brings new posts keeps a list resting at the top there`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)

        assertTrue(arrivals.onRows(rows("new", "a", "b"), restsAtTop = true))
        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `a refresh that only reorders the feed keeps a list resting at the top there`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)

        assertTrue(arrivals.onRows(rows("b", "a"), restsAtTop = true))
    }

    @Test
    fun `a reader further down keeps their place and is told who posted`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)

        assertFalse(arrivals.onRows(rows("x1", "y1", "x2", "a", "b"), restsAtTop = false))
        assertEquals(listOf("did:x", "did:y"), announced())
    }

    @Test
    fun `reaching the newest post clears the announcement`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)
        arrivals.onRows(rows("x1", "a", "b"), restsAtTop = false)

        arrivals.onNewestReached()

        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `the first rows are not an arrival`() {
        assertFalse(arrivals.onRows(emptyList(), restsAtTop = true))
        assertFalse(arrivals.onRows(rows("a", "b"), restsAtTop = false))
        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `older posts loading at the bottom are not an arrival`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)

        assertFalse(arrivals.onRows(rows("a", "b", "c", "d"), restsAtTop = true))
        assertFalse(arrivals.onRows(rows("a", "b", "c", "d", "e"), restsAtTop = false))
        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `a catch-up never moves the reader and is not announced here`() {
        arrivals.onRows(rows("a", "b"), restsAtTop = true)

        assertFalse(arrivals.onRows(rows("new", "a", "b", from = -100), restsAtTop = true))
        assertFalse(arrivals.onRows(rows("newer", "new", "a", "b", from = -200), restsAtTop = false))
        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `a pull to refresh after a catch-up counts as a refresh`() {
        arrivals.onRows(rows("new", "a", from = -100), restsAtTop = true)

        assertTrue(arrivals.onRows(rows("newest", "new", "a"), restsAtTop = true))
    }

    @Test
    fun `known rows loading above a window that started further down are not an arrival`() {
        arrivals.onRows(rows("a", "b", "c", "d"), restsAtTop = true)
        // Opening a post reloads the feed around the reader's row.
        assertFalse(arrivals.onRows(rows("c", "d", from = 2), restsAtTop = true))

        assertFalse(arrivals.onRows(rows("a", "b", "c", "d"), restsAtTop = false))
        assertEquals(emptyList<String>(), announced())
    }

    @Test
    fun `a refresh found by scrolling up from a window that started further down does not move the reader`() {
        arrivals.onRows(rows("a", "b", "c", "d"), restsAtTop = true)
        arrivals.onRows(rows("c", "d", from = 3), restsAtTop = true)

        assertFalse(arrivals.onRows(rows("new", "a", "b", "c", "d"), restsAtTop = true))
        assertEquals(listOf("did:n"), announced())
    }

    @Test
    fun `no more authors are announced than the pill has faces for`() {
        arrivals.onRows(rows("a"), restsAtTop = true)

        arrivals.onRows(rows("v", "w", "x", "y", "z", "a"), restsAtTop = false)
        assertEquals(listOf("did:v", "did:w", "did:x"), announced())
    }

    @Test
    fun `a removed top post is not an arrival`() {
        arrivals.onRows(rows("a", "b", "c"), restsAtTop = true)

        assertFalse(arrivals.onRows(rows("b", "c", from = 1), restsAtTop = false))
        assertEquals(emptyList<String>(), announced())
    }

    private fun announced(): List<String> = arrivals.authors.map { it.did }

    /** Rows stored from position [from] on. A post's author is the first letter of its id. */
    private fun rows(
        vararg ids: String,
        from: Int = 0,
    ): List<CachedFeedRow> = ids.mapIndexed { index, id -> CachedFeedRow.Item(FeedItemUi.Single(post(id)), position = from + index) }

    private fun post(id: String): PostUi =
        PostUi(
            id = "at://$id",
            cid = "cid-$id",
            author = AuthorUi(did = "did:${id.first()}", handle = "${id.first()}.test", displayName = id, avatarUrl = null),
            createdAt = Instant.fromEpochSeconds(1_700_000_000),
            text = id,
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(),
            repostedBy = null,
        )
}
