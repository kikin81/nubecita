package net.kikin.nubecita.core.feedcache

import io.github.kikin81.atproto.app.bsky.actor.ProfileViewDetailed
import io.github.kikin81.atproto.app.bsky.feed.FeedViewPost
import io.github.kikin81.atproto.app.bsky.feed.GetFeedResponse
import io.github.kikin81.atproto.app.bsky.feed.GetTimelineResponse
import io.github.kikin81.atproto.app.bsky.unspecced.GetPostThreadV2Response
import io.github.kikin81.atproto.app.bsky.unspecced.ThreadItemPost
import io.github.kikin81.atproto.runtime.XrpcClient
import net.kikin.nubecita.core.feedmapping.toLiveStatusUi
import net.kikin.nubecita.core.feedmapping.toPostUiCore
import net.kikin.nubecita.data.models.LiveStatusUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.time.Instant

/**
 * The bench accounts that carry a live status, read the way the app reads them:
 * decoded with the SDK's serializers and put through the production mapper.
 *
 * One account is live and three are not, each for a different reason, so a bench
 * build shows the live mark and every way it is withheld without anyone going
 * live for real. The `live_status` journey depends on exactly this set: a fifth
 * live author, or one of the three turning live, changes what it expects to see.
 *
 * Reads the generated files from `:core:auth`'s bench assets (regenerate with
 * `scripts/benchmark/bench_fixtures_to_wire.py`). It lives in `src/test` because
 * CI runs no bench-variant unit tests.
 */
class BenchLiveStatusFixturesTest {
    private val json = XrpcClient.DefaultJson
    private val assets = File("../auth/src/bench/assets")
    private val dir = File(assets, "xrpc")

    private fun timeline(path: String = "app.bsky.feed.getTimeline.json"): List<FeedViewPost> = json.decodeFromString(GetTimelineResponse.serializer(), File(dir, path).readText()).feed

    private fun statusesByHandle(feed: List<FeedViewPost>): Map<String, List<LiveStatusUi?>> = feed.groupBy({ it.post.author.handle.raw }) { checkNotNull(it.post.toPostUiCore()).author.liveStatus }

    /**
     * Each of [handle]'s posts as (the author's DID, the mapped status). The
     * source fixture has two accounts under `carmen.codes` and two under
     * `bob.dev` (the gallery thread's authors have DIDs of their own), and a
     * status record lives in its account's repo, so the record URI follows the DID.
     */
    private fun postsBy(handle: String): List<Pair<String, LiveStatusUi?>> =
        timeline()
            .filter { it.post.author.handle.raw == handle }
            .map { it.post.author.did.raw to checkNotNull(it.post.toPostUiCore()).author.liveStatus }

    private fun statusRecord(did: String) = "at://$did/app.bsky.actor.status/self"

    @Test
    fun `carmen is live on every one of her posts, with everything the card shows`() {
        val hers = postsBy("carmen.codes")
        assertEquals(5, hers.size)
        val status = checkNotNull(hers.first().second)

        assertTrue(status.isLiveAt(NOW))
        assertEquals("https://stream.place/carmen.codes", status.link)
        assertEquals("stream.place", status.domain)
        assertEquals("Shape morphing in Compose, from scratch", status.title)
        // Report needs the record's CID, and the card's preview needs a picture.
        assertNotNull(status.cid)
        assertNotNull(status.thumbUrl)

        hers.forEach { (did, mapped) -> assertEquals(status.copy(uri = statusRecord(did)), mapped, did) }
    }

    @Test
    fun `bob's status has expired - it still maps, and the clock says it is over`() {
        val his = postsBy("bob.dev")
        assertEquals(4, his.size)
        // The server still calls it active, as a response cached before the
        // stream ended does: only the client's own clock check hides the mark.
        timeline()
            .filter { it.post.author.handle.raw == "bob.dev" }
            .forEach {
                assertEquals(
                    true,
                    it.post.author.status
                        ?.isActive,
                )
            }
        his.forEach { (did, mapped) ->
            val status = checkNotNull(mapped) { did }
            assertEquals(statusRecord(did), status.uri)
            assertEquals("twitch.tv", status.domain)
            assertFalse(status.isLiveAt(NOW))
        }
    }

    @Test
    fun `elena's is disabled and alice's points at a site that is not allowed - neither maps`() {
        val feed = timeline()
        val mapped = statusesByHandle(feed)

        val elena =
            feed
                .first { it.post.author.handle.raw == "elena.draws" }
                .post.author.status
        assertEquals(true, checkNotNull(elena).isDisabled)
        // Nothing else about it would hide it: live, allowed site, far-off expiry.
        assertNotNull(
            elena
                .copy(isDisabled = null)
                .toLiveStatusUi()
                ?.takeIf { it.isLiveAt(NOW) && it.domain == "youtube.com" },
        )
        assertEquals(listOf(null), mapped.getValue("elena.draws").distinct())

        val alice =
            feed
                .first { it.post.author.handle.raw == "alice.bsky.social" }
                .post.author.status
        assertNotNull(alice)
        assertEquals(listOf(null), mapped.getValue("alice.bsky.social").distinct())
    }

    @Test
    fun `nobody else on any timeline page has a status`() {
        val withStatus = setOf("carmen.codes", "bob.dev", "elena.draws", "alice.bsky.social")
        var cursor: String? = null
        var pages = 0
        do {
            val response =
                json.decodeFromString(
                    GetTimelineResponse.serializer(),
                    File(dir, cursor?.let { "app.bsky.feed.getTimeline/$it.json" } ?: "app.bsky.feed.getTimeline.json").readText(),
                )
            response.feed.forEach { item ->
                val author = item.post.author
                assertEquals(author.handle.raw in withStatus, author.status != null, author.handle.raw)
            }
            cursor = response.cursor
            pages++
        } while (cursor != null && pages < 10)
        assertEquals(4, pages)
    }

    @Test
    fun `carmen's profiles and her posts' threads carry the same status as her feed posts`() {
        val hers = postsBy("carmen.codes")
        val byDid = hers.toMap()
        assertEquals(2, byDid.size)

        val profiles =
            (byDid.keys.map { it.replace(':', '_') } + "carmen.codes").map { name ->
                json.decodeFromString(ProfileViewDetailed.serializer(), File(dir, "app.bsky.actor.getProfile/$name.json").readText())
            }
        profiles.forEach { profile ->
            assertEquals("carmen.codes", profile.handle.raw)
            assertEquals(byDid.getValue(profile.did.raw), profile.status.toLiveStatusUi(), profile.did.raw)
        }

        timeline().filter { it.post.author.handle.raw == "carmen.codes" }.forEach { item ->
            val rkey =
                item.post.uri.raw
                    .substringAfterLast('/')
            val thread = json.decodeFromString(GetPostThreadV2Response.serializer(), File(dir, "app.bsky.unspecced.getPostThreadV2/$rkey.json").readText()).thread
            val inThread =
                thread
                    .mapNotNull { (it.value as? ThreadItemPost)?.post }
                    .single { it.uri == item.post.uri }
            assertEquals(byDid.getValue(item.post.author.did.raw), checkNotNull(inThread.toPostUiCore()).author.liveStatus, rkey)
        }
    }

    @Test
    fun `a guest sees a live author in Discover`() {
        val feed = json.decodeFromString(GetFeedResponse.serializer(), File(assets, "xrpc-guest/app.bsky.feed.getFeed/whats-hot.json").readText()).feed
        val live = feed.mapNotNull { checkNotNull(it.post.toPostUiCore()).author.liveStatus }.filter { it.isLiveAt(NOW) }
        assertEquals(1, live.size)
        assertEquals("twitch.tv", live.single().domain)
        // The same author is live for a signed-in reader of Discover.
        val signedIn = json.decodeFromString(GetFeedResponse.serializer(), File(dir, "app.bsky.feed.getFeed/whats-hot.json").readText()).feed
        assertEquals(live, signedIn.mapNotNull { checkNotNull(it.post.toPostUiCore()).author.liveStatus })
    }

    @Test
    fun `the store-capture set has no live status anywhere`() {
        val files = File(assets, "xrpc-marketing").walkTopDown().filter { it.isFile && it.extension == "json" }.toList()
        assertTrue(files.size > 50, "found ${files.size} files")
        files.forEach { assertFalse("app.bsky.actor.status" in it.readText(), it.path) }
    }

    private companion object {
        /** Any moment between the expired fixture (2020) and the live ones (2099). */
        val NOW: Instant = Instant.parse("2026-12-19T12:00:00Z")
    }
}
