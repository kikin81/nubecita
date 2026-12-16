package net.kikin.nubecita.core.videofeed

import io.github.kikin81.atproto.app.bsky.feed.GetFeedResponse
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.json.Json
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * Unit tests for the pure video-filter that backs [toVideoPosts]. The wire →
 * [PostUi] projection (`toPostUiCore`) is covered by `:core:feed-mapping`; here
 * we verify the filter keeps exactly the video-bearing posts, since `thevids`
 * can surface mixed content.
 */
class TrendingVideoMappingTest {
    /** The one rule this projection adds beyond the filter: who may see the post. */
    @Test
    fun toVideoPosts_leavesOutSignedInOnlyAuthorsForAGuestOnly() {
        val feed = Json { ignoreUnknownKeys = true }.decodeFromString(GetFeedResponse.serializer(), SIGNED_IN_ONLY_VIDEO_FEED).feed

        assertEquals(emptyList<String>(), toVideoPosts(feed, viewerDid = null, viewerIsGuest = true).map { it.id })
        assertEquals(listOf(VIDEO_URI), toVideoPosts(feed, viewerDid = "did:plc:reader", viewerIsGuest = false).map { it.id })
        // Loading: no viewer DID yet, and not a guest.
        assertEquals(listOf(VIDEO_URI), toVideoPosts(feed, viewerDid = null, viewerIsGuest = false).map { it.id })
    }

    @Test
    fun videoPostsOnly_keepsOnlyVideoEmbeds() {
        val video = post("v1", fakeVideoEmbed())
        val image = post("i1", EmbedUi.Empty)
        val alsoVideo = post("v2", fakeVideoEmbed())

        val kept = listOf(video, image, alsoVideo).videoPostsOnly()

        assertEquals(listOf("v1", "v2"), kept.map { it.id })
    }

    @Test
    fun videoPostsOnly_preservesOrder() {
        val posts = listOf(post("a", fakeVideoEmbed()), post("b", fakeVideoEmbed()), post("c", fakeVideoEmbed()))

        assertEquals(listOf("a", "b", "c"), posts.videoPostsOnly().map { it.id })
    }

    @Test
    fun videoPostsOnly_emptyWhenNoVideos() {
        val kept = listOf(post("x", EmbedUi.Empty), post("y", EmbedUi.Empty)).videoPostsOnly()

        assertEquals(emptyList<PostUi>(), kept)
    }

    private fun fakeVideoEmbed(): EmbedUi.Video =
        EmbedUi.Video(
            posterUrl = "https://cdn.example/poster.jpg",
            playlistUrl = "https://cdn.example/playlist.m3u8",
            aspectRatio = 0.5625f,
            durationSeconds = 12,
            altText = null,
        )

    private fun post(
        id: String,
        embed: EmbedUi,
    ): PostUi =
        PostUi(
            id = id,
            cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
            author = AuthorUi(did = "did:plc:fake", handle = "alice.bsky.social", displayName = "Alice", avatarUrl = null),
            createdAt = Instant.parse("2026-07-18T12:00:00Z"),
            text = "",
            facets = persistentListOf(),
            embed = embed,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(),
            repostedBy = null,
        )

    private companion object {
        const val VIDEO_URI = "at://did:plc:carol/app.bsky.feed.post/v1"

        const val SIGNED_IN_ONLY_VIDEO_FEED = """
            {
              "feed": [
                {
                  "post": {
                    "uri": "at://did:plc:carol/app.bsky.feed.post/v1",
                    "cid": "bafyreiekyd2wqraqliwm3qolheg6txryqncxhf7zkdlqbogqlj6szorvhq",
                    "author": {
                      "did": "did:plc:carol",
                      "handle": "carol.bsky.social",
                      "labels": [
                        {
                          "src": "did:plc:carol",
                          "uri": "at://did:plc:carol/app.bsky.actor.profile/self",
                          "val": "!no-unauthenticated",
                          "cts": "2026-06-02T12:00:00Z"
                        }
                      ]
                    },
                    "indexedAt": "2026-06-02T12:00:00Z",
                    "record": {
                      "${'$'}type": "app.bsky.feed.post",
                      "text": "a video",
                      "createdAt": "2026-06-02T12:00:00Z"
                    },
                    "embed": {
                      "${'$'}type": "app.bsky.embed.video#view",
                      "cid": "bafkreivideo",
                      "playlist": "https://video.example/playlist.m3u8",
                      "aspectRatio": { "width": 9, "height": 16 }
                    }
                  }
                }
              ]
            }
        """
    }
}
