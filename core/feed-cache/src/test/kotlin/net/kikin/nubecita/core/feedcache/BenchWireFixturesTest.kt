package net.kikin.nubecita.core.feedcache

import io.github.kikin81.atproto.app.bsky.actor.GetProfilesResponse
import io.github.kikin81.atproto.app.bsky.actor.ProfileViewDetailed
import io.github.kikin81.atproto.app.bsky.feed.GetActorLikesResponse
import io.github.kikin81.atproto.app.bsky.feed.GetAuthorFeedResponse
import io.github.kikin81.atproto.app.bsky.feed.GetFeedResponse
import io.github.kikin81.atproto.app.bsky.feed.GetPostThreadResponse
import io.github.kikin81.atproto.app.bsky.feed.GetTimelineResponse
import io.github.kikin81.atproto.app.bsky.feed.ThreadViewPost
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.app.bsky.richtext.FacetMention
import io.github.kikin81.atproto.app.bsky.richtext.FacetTag
import io.github.kikin81.atproto.app.bsky.unspecced.GetPostThreadV2Response
import io.github.kikin81.atproto.app.bsky.unspecced.ThreadItemPost
import io.github.kikin81.atproto.com.atproto.repo.GetRecordResponse
import io.github.kikin81.atproto.runtime.XrpcClient
import net.kikin.nubecita.core.feedmapping.toPostUiCore
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.StandardSiteUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Every wire fixture the bench HTTP engine serves must decode with the SDK's
 * own serializers and survive the production mapper. One that does not turns
 * the screen it feeds into an error state, and a benchmark or profile run then
 * measures less than it claims to without failing.
 *
 * Reads the generated files straight from `:core:auth`'s bench assets
 * (regenerate with `scripts/benchmark/bench_fixtures_to_wire.py`). The thread
 * fixtures' shapes are covered next to the thread mappers, in `:core:posts`.
 */
class BenchWireFixturesTest {
    private val json = XrpcClient.DefaultJson
    private val dir = File("../auth/src/bench/assets/xrpc")

    private fun text(path: String): String = File(dir, path).readText()

    @Test
    fun `timeline decodes and every post maps with its embed kind intact`() {
        val response = json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline.json"))
        // The catch-up boundary: without it a warm-cache launch makes no request.
        assertNotNull(response.startCursor)
        assertTrue(json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline/since.json")).feed.isEmpty())
        val feed = response.feed
        assertEquals(49, feed.size)
        val posts = feed.map { checkNotNull(it.post.toPostUiCore()) { "post ${it.post.uri.raw} did not map" } }
        val kinds = posts.groupingBy { it.embed::class.simpleName.orEmpty() }.eachCount()
        // The same mix the bench fixture declares: nothing fell back to Empty or Unsupported.
        assertEquals(
            mapOf("Empty" to 18, "Images" to 12, "Gallery" to 6, "Video" to 6, "Gif" to 5, "External" to 2).toSortedMap(),
            kinds.toSortedMap(),
        )
        assertTrue(posts.any { (it.embed as? EmbedUi.Video)?.playlistUrl?.startsWith("asset:///video/") == true })
        assertEquals(3, feed.count { it.reply != null })
        assertEquals(2, feed.count { it.reason != null })
    }

    @Test
    fun `the timeline pages chain by cursor to an end, with no post on two pages`() {
        // The bench mock answers `getTimeline?cursor=<c>` from `getTimeline/<c>.json`.
        val first = json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline.json"))
        val pages = mutableListOf(first)
        var cursor = first.cursor
        while (cursor != null) {
            check(pages.size < 10) { "the timeline's cursors loop" }
            val page = json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline/$cursor.json"))
            pages += page
            cursor = page.cursor
        }
        assertEquals(listOf(49, 25, 25, 25), pages.map { it.feed.size })
        val uris = pages.flatMap { page -> page.feed.map { it.post.uri.raw } }
        assertEquals(uris.size, uris.toSet().size)
        pages.drop(1).flatMap { it.feed }.forEach { assertNotNull(it.post.toPostUiCore(), it.post.uri.raw) }
        // A post's number is its place in the timeline, so a journey can read which row is on screen.
        val older = pages.drop(1).flatMap { it.feed }.map { checkNotNull(it.post.toPostUiCore()).text }
        assertEquals((50 until 125).map { "Timeline post #$it" }, older.map { it.substringBefore(". ") })
    }

    @Test
    fun `discover, author feeds and profile decode`() {
        val discover = json.decodeFromString(GetFeedResponse.serializer(), text("app.bsky.feed.getFeed/whats-hot.json")).feed
        assertEquals(10, discover.size)
        assertEquals(
            listOf(EmbedUi.RecordCard.Kind.ModerationList, EmbedUi.RecordCard.Kind.Feed, EmbedUi.RecordCard.Kind.StarterPack),
            discover.mapNotNull { (it.post.toPostUiCore()?.embed as? EmbedUi.RecordCard)?.kind },
        )
        val sites = discover.mapNotNull { (it.post.toPostUiCore()?.embed as? EmbedUi.External)?.standardSite }
        assertEquals("Field Notes", (sites[0] as StandardSiteUi.Article).publication?.name)
        assertEquals(630L, (sites[1] as StandardSiteUi.Publication).publication.subscriberCount)
        assertEquals(2, sites.size)
        // What the publication's own card shows beyond an article's: the platform and some faces.
        assertEquals("Leaflet", sites[1].publication?.platform)
        assertEquals(3, sites[1].publication?.subscribers?.size)
        // Known, so the bench cards have a Subscribe button; both posts are of one publication.
        assertEquals(listOf(false, false), sites.map { it.publication?.subscription?.isSubscribed })
        assertEquals(1, sites.map { it.publication?.subscription?.publicationUri }.toSet().size)
        mapOf("posts_no_replies" to 6, "posts_with_replies" to 3, "posts_with_media" to 6).forEach { (filter, count) ->
            val feed = json.decodeFromString(GetAuthorFeedResponse.serializer(), text("app.bsky.feed.getAuthorFeed/$filter.json")).feed
            assertEquals(count, feed.size, filter)
            feed.forEach { assertNotNull(it.post.toPostUiCore(), "$filter ${it.post.uri.raw}") }
        }
        val likes = json.decodeFromString(GetActorLikesResponse.serializer(), text("app.bsky.feed.getActorLikes.json")).feed
        assertEquals(8, likes.size)
        val v1 = json.decodeFromString(GetPostThreadResponse.serializer(), text("app.bsky.feed.getPostThread.json")).thread
        assertTrue((v1 as ThreadViewPost).replies.orEmpty().size > 1)
    }

    @Test
    fun `rich text is linked - tags, mentions and urls carry facets over the right bytes`() {
        val feed = json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline.json")).feed
        val posts = feed.mapNotNull { it.post.toPostUiCore() }
        val tagged = posts.single { it.text.contains("#ColorADay") }
        val tags =
            tagged.facets
                .flatMap { it.features }
                .filterIsInstance<FacetTag>()
                .map { it.tag }
        // One facet per hashtag in the text, as the bench fixture reader derives them.
        assertEquals(Regex("""(?:^|\s)#(\w+)""").findAll(tagged.text).map { it.groupValues[1] }.toList(), tags)
        val bytes = tagged.text.encodeToByteArray()
        tagged.facets.forEach { facet ->
            val slice = bytes.copyOfRange(facet.index.byteStart.toInt(), facet.index.byteEnd.toInt()).decodeToString()
            assertTrue(slice.startsWith("#"), slice)
        }

        val threadFeatures =
            json
                .decodeFromString(GetPostThreadV2Response.serializer(), text("app.bsky.unspecced.getPostThreadV2/ridgewalk2357.json"))
                .thread
                .mapNotNull { (it.value as? ThreadItemPost)?.post?.toPostUiCore() }
                .flatMap { post -> post.facets.flatMap { it.features } }
        assertTrue(threadFeatures.any { it is FacetMention })
        assertTrue(threadFeatures.any { it is FacetLink })
        assertTrue(threadFeatures.any { it is FacetTag })
    }

    @Test
    fun `an author thread's posts carry the server's position in the feed`() {
        val feed = json.decodeFromString(GetTimelineResponse.serializer(), text("app.bsky.feed.getTimeline.json")).feed
        val numbered =
            feed.filter { it.opThreadPostIndex != null }.associate {
                it.post.uri.raw
                    .substringAfterLast('/') to (it.opThreadPostIndex to it.opThreadPostCount)
            }
        assertEquals(mapOf("benchthread1" to (1L to 5L), "benchthread3" to (3L to 5L)), numbered)
    }

    @Test
    fun `profiles decode - the account's own, each fixture author's, and the fallback`() {
        val files = File(dir, "app.bsky.actor.getProfile").listFiles().orEmpty().toList() + File(dir, "app.bsky.actor.getProfile.json")
        assertTrue(files.size > 50, "expected a profile per fixture author by did and by handle, found ${files.size}")
        val profiles = files.associate { it.name to json.decodeFromString(ProfileViewDetailed.serializer(), it.readText()) }
        val own = profiles.getValue("bench.nubecita.app.json")
        assertEquals(own, profiles.getValue("did_plc_benchnubecita0000000000000.json"))
        assertEquals(6, own.links.orEmpty().size)
        assertNotNull(own.pinnedPost)
        assertEquals(1, own.verification?.verifications?.size)
        // Someone the account does not follow yet, so the Follow button has something to do.
        assertNull(profiles.getValue("app.bsky.actor.getProfile.json").viewer?.following)
        assertTrue(profiles.values.any { it.viewer?.following != null })
        assertEquals(1, json.decodeFromString(GetProfilesResponse.serializer(), text("app.bsky.actor.getProfiles.json")).profiles.size)
    }

    @Test
    fun `the profile editor's records decode`() {
        val profile = json.decodeFromString(GetRecordResponse.serializer(), text("com.atproto.repo.getRecord/self.json"))
        assertEquals("app.bsky.actor.profile", profile.uri.raw.split('/')[3])
        val links = File(dir, "com.atproto.repo.getRecord").listFiles().orEmpty().filter { it.name != "self.json" }
        assertEquals(6, links.size)
        links.forEach { json.decodeFromString(GetRecordResponse.serializer(), it.readText()) }
    }

    @Test
    fun `every thread decodes to an anchor plus replies that map`() {
        val files = File(dir, "app.bsky.unspecced.getPostThreadV2").listFiles().orEmpty().toList() + File(dir, "app.bsky.unspecced.getPostThreadV2.json")
        assertTrue(files.size > 70, "expected a thread per fixture post, found ${files.size}")
        files.forEach { file ->
            val thread = json.decodeFromString(GetPostThreadV2Response.serializer(), file.readText()).thread
            assertEquals(1, thread.count { it.depth == 0L }, file.name)
            assertTrue(thread.size > 1, file.name)
            thread.forEach { item ->
                val post = (item.value as? ThreadItemPost)?.post
                checkNotNull(post) { "${file.name}: ${item.uri.raw} is not a threadItemPost" }
                assertNotNull(post.toPostUiCore(), "${file.name}: ${item.uri.raw} did not map")
            }
        }
    }
}
