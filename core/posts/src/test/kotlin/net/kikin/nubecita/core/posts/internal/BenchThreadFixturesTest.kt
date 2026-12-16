package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.app.bsky.feed.GetPostThreadResponse
import io.github.kikin81.atproto.app.bsky.unspecced.GetPostThreadOtherV2Response
import io.github.kikin81.atproto.app.bsky.unspecced.GetPostThreadV2Response
import io.github.kikin81.atproto.runtime.XrpcClient
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ThreadItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The bench build's thread fixtures, read the way the app reads them: decoded
 * with the SDK's serializers and run through the production thread mappers.
 *
 * These are the shapes the bench journeys, the marketing captures and the
 * thread benchmarks depend on. A fixture that stops producing one of them fails
 * here rather than as a missing row on a device.
 */
class BenchThreadFixturesTest {
    private val json = XrpcClient.DefaultJson
    private val dir = File("../auth/src/bench/assets/xrpc")

    private fun ordered(rkey: String): List<ThreadItem> =
        json
            .decodeFromString(GetPostThreadV2Response.serializer(), File(dir, "app.bsky.unspecced.getPostThreadV2/$rkey.json").readText())
            .toRawThreadEntries()
            .toThreadItems(ModerationPrefs.DEFAULT, viewerDid = VIEWER_DID)

    private fun otherReplies(rkey: String): List<ThreadItem> =
        json
            .decodeFromString(GetPostThreadOtherV2Response.serializer(), File(dir, "app.bsky.unspecced.getPostThreadOtherV2/$rkey.json").readText())
            .toRawThreadEntries()
            .toThreadItems(ModerationPrefs.DEFAULT, viewerDid = VIEWER_DID)

    private fun ThreadItem.describe(): String =
        when (this) {
            is ThreadItem.Ancestor -> "ancestor:${post.threadPosition?.index}"
            is ThreadItem.Focus -> "focus:${post.threadPosition?.index}"
            is ThreadItem.Reply -> if (post.threadPosition != null) "thread:${post.threadPosition?.index}@$depth" else "reply@$depth"
            is ThreadItem.MoreReplies -> "more:${postUri.substringAfterLast('/')}"
            is ThreadItem.MoreParents -> "parents"
            ThreadItem.OtherReplies -> "other"
            is ThreadItem.Blocked -> "blocked"
            is ThreadItem.NotFound -> "notfound"
            is ThreadItem.SignedInOnly -> "signedinonly"
        }

    private val List<ThreadItem>.replies get() = filterIsInstance<ThreadItem.Reply>()

    // ---------- the gallery thread (the marketing capture's deep link) ----------

    @Test
    fun `the gallery thread opens on four images, with a media reply and a quoted post with media`() {
        val thread = ordered("ridgewalk2357")

        val focus = thread.filterIsInstance<ThreadItem.Focus>().single().post
        assertEquals("at://did:plc:benchjess/app.bsky.feed.post/ridgewalk2357", focus.id)
        assertEquals(4, (focus.embed as EmbedUi.Images).items.size)
        assertEquals(8, thread.replies.size)
        assertTrue(thread.replies[0].post.embed is EmbedUi.Images)
        assertTrue(thread.replies[1].post.embed is EmbedUi.Record)
        // The replies at the top carry no links: the capture shows them.
        assertTrue(thread.replies.take(2).all { it.post.facets.isEmpty() })
        assertTrue(thread.replies.drop(2).sumOf { it.post.facets.size } >= 4)
    }

    @Test
    fun `the older thread read returns the same gallery focus and replies`() {
        val v1 =
            json
                .decodeFromString(GetPostThreadResponse.serializer(), File(dir, "app.bsky.feed.getPostThread.json").readText())
                .thread
                .toThreadItems(ModerationPrefs.DEFAULT, viewerDid = VIEWER_DID)

        assertEquals(ordered("ridgewalk2357").map { it.describe() }, v1.map { it.describe() })
    }

    // ---------- the numbered author thread (the timeline's benchthread1 … 5) ----------

    @Test
    fun `the first thread post opens the thread in order, cut after two more posts`() {
        val thread = ordered("benchthread1")

        assertEquals(
            listOf("focus:1", "thread:2@1", "thread:3@2", "more:benchthread3", "reply@1", "reply@1", "other"),
            thread.map { it.describe() },
        )
        assertEquals(
            listOf(5, 5, 5),
            thread.mapNotNull {
                when (it) {
                    is ThreadItem.Focus -> it.post.threadPosition?.count
                    is ThreadItem.Reply -> it.post.threadPosition?.count
                    else -> null
                }
            },
        )
    }

    @Test
    fun `a middle thread post opens with the earlier posts above and the rest below`() {
        assertEquals(
            listOf("ancestor:1", "ancestor:2", "focus:3", "thread:4@1", "thread:5@2", "reply@1", "reply@1", "other"),
            ordered("benchthread3").map { it.describe() },
        )
    }

    @Test
    fun `following the read-more row reaches the rest of the thread`() {
        val next =
            ordered("benchthread1")
                .filterIsInstance<ThreadItem.MoreReplies>()
                .single()
                .postUri

        val continued = ordered(next.substringAfterLast('/'))

        assertEquals(listOf(4, 5), continued.replies.mapNotNull { it.post.threadPosition?.index })
    }

    @Test
    fun `the thread's left-out replies load as replies that are not already shown`() {
        val shown = ordered("benchthread1").replies.map { it.post.id }

        val others = otherReplies("benchthread1")

        assertEquals(2, others.size)
        assertTrue(others.all { it is ThreadItem.Reply && it.post.id !in shown })
    }

    // ---------- the foreign-language thread (translation) ----------

    @Test
    fun `the Tokyo post opens its own thread, with replies in three languages`() {
        val thread = ordered("3klang0002")

        assertEquals(
            listOf("ja"),
            thread
                .filterIsInstance<ThreadItem.Focus>()
                .single()
                .post.langs
                .toList(),
        )
        assertEquals(setOf("ja", "de", "en"), thread.replies.flatMap { it.post.langs }.toSet())
        assertTrue(thread.none { it is ThreadItem.OtherReplies })
    }

    // ---------- the conversation generated under every other post ----------

    @Test
    fun `an ordinary post's thread nests replies and links mentions, tags and urls`() {
        val thread = ordered("3kfeed0001")

        assertEquals(listOf(1, 2, 3), thread.replies.take(3).map { it.depth })
        val embeds = thread.replies.map { it.post.embed::class.simpleName }
        assertTrue("Record" in embeds && "RecordWithMedia" in embeds, embeds.toString())
        val focusAuthor =
            thread
                .filterIsInstance<ThreadItem.Focus>()
                .single()
                .post.author.did
        // The opened post's author answers in their own thread.
        assertEquals(
            focusAuthor,
            thread.replies[1]
                .post.author.did,
        )
    }

    @Test
    fun `a reply opened from the feed shows the posts it answers above it`() {
        // A reply two levels down in a feed cluster, and a lone reply.
        assertEquals(listOf("ancestor:null", "ancestor:null", "focus:null"), ordered("3kfeedrc03").take(3).map { it.describe() })
        assertEquals(listOf("ancestor:null", "focus:null"), ordered("3kbenchrep01").take(2).map { it.describe() })
    }

    private companion object {
        const val VIEWER_DID = "did:plc:benchnubecita0000000000000"
    }
}
