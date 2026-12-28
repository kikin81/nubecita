package net.kikin.nubecita.core.posts.internal

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostUi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The single-post read answers with the active fixture set's post. Both sets
 * sign in as the same DID, so the pinned post has one uri and two authors: the
 * bench account in the default set, the marketing account in the marketing one.
 */
class BenchFakePostRepositoryTest {
    @AfterEach
    fun restoreFixtureSet() {
        BenchFixtureSet.current = BenchFixtureSet.Default
    }

    @Test
    fun `the default set resolves the pinned post to the bench account's`() =
        runTest {
            val post = repository(UnconfinedTestDispatcher(testScheduler)).getPost(PINNED_URI).getOrThrow()

            assertEquals("Nubecita Bench", post.author.displayName)
        }

    @Test
    fun `the marketing set resolves the pinned post to the one its profile shows`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            val post = repository(UnconfinedTestDispatcher(testScheduler)).getPost(PINNED_URI).getOrThrow()

            assertSameAsServed(post, PINNED_URI, MARKETING_AUTHOR_FEED)
            assertTrue(post.viewer.isOwnPost && post.viewer.isPinned)
        }

    @Test
    fun `the marketing set still resolves the posts it does not replace`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            val post = repository(UnconfinedTestDispatcher(testScheduler)).getPost(benchGalleryPost.id).getOrThrow()

            assertEquals(benchGalleryPost, post)
        }

    @Test
    fun `the marketing set resolves the gallery post to the one its timeline shows`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            val post = repository(UnconfinedTestDispatcher(testScheduler)).getPost(MARKETING_GALLERY_URI).getOrThrow()

            assertSameAsServed(post, MARKETING_GALLERY_URI, MARKETING_TIMELINE)
        }

    /** [post] is the post at [uri] as the wire fixture [feedFile] serves it. */
    private fun assertSameAsServed(
        post: PostUi,
        uri: String,
        feedFile: String,
    ) {
        val wire =
            Json
                .parseToJsonElement(File(feedFile).readText())
                .jsonObject
                .getValue("feed")
                .jsonArray
                .map { it.jsonObject.getValue("post").jsonObject }
                .single { it.string("uri") == uri }
        val author = wire.getValue("author").jsonObject
        val images =
            wire
                .getValue("embed")
                .jsonObject
                .getValue("images")
                .jsonArray
                .map { it.jsonObject }
        assertEquals(uri, post.id)
        assertEquals(wire.string("cid"), post.cid)
        assertEquals(author.string("did"), post.author.did)
        assertEquals(author.string("displayName"), post.author.displayName)
        assertEquals(author.string("handle"), post.author.handle)
        assertEquals(author.string("avatar"), post.author.avatarUrl)
        assertEquals(wire.getValue("record").jsonObject.string("text"), post.text)
        assertEquals(wire.string("replyCount").toInt(), post.stats.replyCount)
        assertEquals(wire.string("repostCount").toInt(), post.stats.repostCount)
        assertEquals(wire.string("likeCount").toInt(), post.stats.likeCount)
        assertEquals(
            images.map { it.string("fullsize") to it.string("alt") },
            (post.embed as EmbedUi.Images).items.map { it.fullsizeUrl to it.altText },
        )
    }

    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

    private fun repository(dispatcher: CoroutineDispatcher) = BenchFakePostRepository(dispatcher, sources = emptySet())

    private companion object {
        const val PINNED_URI = "at://did:plc:benchnubecita0000000000000/app.bsky.feed.post/pinned0000001"
        const val MARKETING_GALLERY_URI = "at://did:plc:mkjess/app.bsky.feed.post/ridgewalk2357"
        const val MARKETING_TIMELINE = "../auth/src/bench/assets/xrpc-marketing/app.bsky.feed.getTimeline.json"
        const val MARKETING_AUTHOR_FEED = "../auth/src/bench/assets/xrpc-marketing/app.bsky.feed.getAuthorFeed/posts_no_replies.json"
    }
}
