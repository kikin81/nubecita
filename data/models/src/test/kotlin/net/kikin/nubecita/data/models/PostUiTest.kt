package net.kikin.nubecita.data.models

import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import kotlin.time.Instant

internal class PostUiTest {
    @Test
    fun `two PostUi with identical content are structurally equal`() {
        val a = PostUiFixtures.fakePost(id = "p1", text = "hello")
        val b = PostUiFixtures.fakePost(id = "p1", text = "hello")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun `differing id makes posts unequal`() {
        val a = PostUiFixtures.fakePost(id = "p1")
        val b = PostUiFixtures.fakePost(id = "p2")
        assertNotEquals(a, b)
    }

    @Test
    fun `differing viewer state makes posts unequal`() {
        val a = PostUiFixtures.fakePost(viewer = ViewerStateUi(isLikedByViewer = false))
        val b = PostUiFixtures.fakePost(viewer = ViewerStateUi(isLikedByViewer = true))
        assertNotEquals(a, b)
    }

    @Test
    fun `Empty embed is the canonical no-embed value`() {
        val post = PostUiFixtures.fakePost(embed = EmbedUi.Empty)
        assertEquals(EmbedUi.Empty, post.embed)
    }

    @Test
    fun `Unsupported embed carries the type URI for debug labeling`() {
        val embed = EmbedUi.Unsupported(typeUri = "app.bsky.embed.video")
        assertEquals("app.bsky.embed.video", embed.typeUri)
    }

    @Test
    fun `RecordUnavailable Reason enumerates exactly the six expected variants in stable order`() {
        // The render layer says "Quoted post unavailable" for all of them but
        // UnsupportedType. Adding another Reason should break this test and
        // force a deliberate decision about copy + UI implications.
        //
        // SignedInOnly was that decision once (nubecita-pxvc.2): it is the
        // only variant the client decides rather than the server, and it
        // shares the chip because a guest is told why on the author's
        // profile and thread, not inside somebody else's post.
        //
        // UnsupportedType was that decision again (nubecita-vszf): the record
        // is not a post and is not missing, so it has copy of its own.
        assertEquals(
            listOf(
                EmbedUi.RecordUnavailable.Reason.NotFound,
                EmbedUi.RecordUnavailable.Reason.Blocked,
                EmbedUi.RecordUnavailable.Reason.Detached,
                EmbedUi.RecordUnavailable.Reason.SignedInOnly,
                EmbedUi.RecordUnavailable.Reason.Unknown,
                EmbedUi.RecordUnavailable.Reason.UnsupportedType,
            ),
            EmbedUi.RecordUnavailable.Reason
                .values()
                .toList(),
        )
    }

    @Test
    fun `RecordUnavailable variants with the same Reason are structurally equal`() {
        val a = EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound)
        val b = EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }

    @Test
    fun `exhaustive when over EmbedUi covers every variant including RecordWithMedia without an else branch`() {
        // Same enforcement pattern as QuotedEmbedUiTest. Adding a future
        // EmbedUi variant without updating this when forces a compile
        // error — the canonical "every dispatch site needs a new arm"
        // surface.
        val variants: List<EmbedUi> =
            listOf(
                EmbedUi.Empty,
                EmbedUi.Images(items = persistentListOf()),
                EmbedUi.Gallery(items = persistentListOf()),
                EmbedUi.Video(
                    posterUrl = null,
                    playlistUrl = "https://example/v.m3u8",
                    aspectRatio = 16f / 9f,
                    durationSeconds = null,
                    altText = null,
                ),
                EmbedUi.External(
                    uri = "https://example.com/article",
                    domain = "example.com",
                    title = "",
                    description = "",
                    thumbUrl = null,
                ),
                EmbedUi.Record(quotedPost = previewQuotedPost()),
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                EmbedUi.RecordWithMedia(
                    record = EmbedUi.Record(quotedPost = previewQuotedPost()),
                    media = EmbedUi.Images(items = persistentListOf()),
                ),
                EmbedUi.Unsupported(typeUri = "app.bsky.embed.somethingNew"),
                EmbedUi.Gif(
                    gifUrl = "https://static.klipy.com/example.gif",
                    thumbUrl = null,
                    aspectRatio = 1f,
                    alt = null,
                ),
                EmbedUi.RecordCard(
                    uri = "at://did:plc:fake/app.bsky.graph.list/1",
                    kind = EmbedUi.RecordCard.Kind.List,
                    title = "A list",
                    creatorHandle = "fake.bsky.social",
                ),
            )
        val labels =
            variants.map { embed ->
                when (embed) {
                    EmbedUi.Empty -> "empty"
                    is EmbedUi.Images -> "images"
                    is EmbedUi.Gallery -> "gallery"
                    is EmbedUi.Video -> "video"
                    is EmbedUi.External -> "external"
                    is EmbedUi.Record -> "record"
                    is EmbedUi.RecordUnavailable -> "record-unavailable"
                    is EmbedUi.RecordWithMedia -> "record-with-media"
                    is EmbedUi.Unsupported -> "unsupported"
                    is EmbedUi.Gif -> "gif"
                    is EmbedUi.RecordCard -> "record-card"
                }
            }
        assertEquals(
            listOf("empty", "images", "gallery", "video", "external", "record", "record-unavailable", "record-with-media", "unsupported", "gif", "record-card"),
            labels,
        )
    }

    @Test
    fun `Images and Gallery are both ImageContainerEmbed and share a single dispatch arm`() {
        // The shared supertype is what lets render / viewer / media-extraction
        // sites match `is ImageContainerEmbed` once instead of duplicating an
        // Images and a Gallery arm. Both still carry their own distinct type.
        val items = persistentListOf(ImageUi(fullsizeUrl = "f", thumbUrl = "t", altText = "a", aspectRatio = 1.5f))
        val embeds: List<EmbedUi> = listOf(EmbedUi.Images(items = items), EmbedUi.Gallery(items = items))
        embeds.forEach { embed ->
            val extracted =
                when (embed) {
                    is EmbedUi.ImageContainerEmbed -> embed.items
                    else -> error("expected ImageContainerEmbed, got $embed")
                }
            assertEquals(items, extracted)
        }
    }

    @Test
    fun `Gallery is a value-equal data class distinct from Images with the same items`() {
        val items = persistentListOf(ImageUi(fullsizeUrl = "f", thumbUrl = null, altText = null, aspectRatio = null))
        assertEquals(EmbedUi.Gallery(items = items), EmbedUi.Gallery(items = items))
        val images: EmbedUi = EmbedUi.Images(items = items)
        val gallery: EmbedUi = EmbedUi.Gallery(items = items)
        assertNotEquals(images, gallery)
    }

    @Test
    fun `quotedRecord returns the quoted post for top-level Record`() {
        val qp = previewQuotedPost()
        val embed: EmbedUi = EmbedUi.Record(quotedPost = qp)
        assertEquals(qp, embed.quotedRecord)
    }

    @Test
    fun `quotedRecord returns the inner quoted post for RecordWithMedia whose record is Record`() {
        val qp = previewQuotedPost()
        val embed: EmbedUi =
            EmbedUi.RecordWithMedia(
                record = EmbedUi.Record(quotedPost = qp),
                media = EmbedUi.Images(items = persistentListOf()),
            )
        assertEquals(qp, embed.quotedRecord)
    }

    @Test
    fun `quotedRecord returns null for RecordWithMedia whose record is RecordUnavailable`() {
        val embed: EmbedUi =
            EmbedUi.RecordWithMedia(
                record = EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                media = EmbedUi.Images(items = persistentListOf()),
            )
        assertEquals(null, embed.quotedRecord)
    }

    @Test
    fun `quotedRecord returns null for variants that don't carry a quoted post`() {
        val cases: List<EmbedUi> =
            listOf(
                EmbedUi.Empty,
                EmbedUi.Images(items = persistentListOf()),
                EmbedUi.Video(
                    posterUrl = null,
                    playlistUrl = "https://example/v.m3u8",
                    aspectRatio = 16f / 9f,
                    durationSeconds = null,
                    altText = null,
                ),
                EmbedUi.External(
                    uri = "https://example.com/x",
                    domain = "example.com",
                    title = "",
                    description = "",
                    thumbUrl = null,
                ),
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                EmbedUi.Unsupported(typeUri = "app.bsky.embed.somethingNew"),
            )
        cases.forEach { embed ->
            assertEquals(null, embed.quotedRecord, "expected null for $embed")
        }
    }

    @Test
    fun `imageContainer returns the embed itself for direct Images and Gallery`() {
        val images: EmbedUi = PostUiFixtures.fakeImagesEmbed(count = 3)
        val gallery: EmbedUi = PostUiFixtures.fakeGalleryEmbed(count = 7)
        assertEquals(images, images.imageContainer)
        assertEquals(gallery, gallery.imageContainer)
    }

    @Test
    fun `imageContainer unwraps the media half of RecordWithMedia when it is an image container`() {
        val media = PostUiFixtures.fakeGalleryEmbed(count = 6)
        val embed: EmbedUi =
            EmbedUi.RecordWithMedia(
                record = EmbedUi.Record(quotedPost = previewQuotedPost()),
                media = media,
            )
        assertEquals(media, embed.imageContainer)
    }

    @Test
    fun `imageContainer is null for RecordWithMedia whose media is not an image container`() {
        val embed: EmbedUi =
            EmbedUi.RecordWithMedia(
                record = EmbedUi.Record(quotedPost = previewQuotedPost()),
                media =
                    EmbedUi.External(
                        uri = "https://example.com/x",
                        domain = "example.com",
                        title = "",
                        description = "",
                        thumbUrl = null,
                    ),
            )
        assertEquals(null, embed.imageContainer)
    }

    @Test
    fun `imageContainer is null for embeds that carry no flat image set`() {
        val cases: List<EmbedUi> =
            listOf(
                EmbedUi.Empty,
                EmbedUi.Record(quotedPost = previewQuotedPost()),
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                EmbedUi.Unsupported(typeUri = "app.bsky.embed.somethingNew"),
            )
        cases.forEach { embed ->
            assertEquals(null, embed.imageContainer, "expected null for $embed")
        }
    }

    @Test
    fun `video returns the embed itself for a direct Video`() {
        val video: EmbedUi = previewVideo()
        assertEquals(video, video.video)
    }

    @Test
    fun `video unwraps the media half of RecordWithMedia when it is a Video`() {
        // The nubecita-o91i regression: a quote-post carrying a video maps to
        // RecordWithMedia, so a flat `as? EmbedUi.Video` missed it entirely and
        // the fullscreen player reported "no video embed".
        val media = previewVideo()
        val embed: EmbedUi =
            EmbedUi.RecordWithMedia(
                record = EmbedUi.Record(quotedPost = previewQuotedPost()),
                media = media,
            )
        assertEquals(media, embed.video)
    }

    @Test
    fun `video is null for RecordWithMedia whose media is not a Video`() {
        // Unwrapping the media slot must not turn every quote-post into a video
        // post — images/gallery/external/gif in that slot still resolve to null.
        val cases: List<EmbedUi.MediaEmbed> =
            listOf(
                PostUiFixtures.fakeImagesEmbed(count = 2),
                PostUiFixtures.fakeGalleryEmbed(count = 5),
                EmbedUi.External(
                    uri = "https://example.com/x",
                    domain = "example.com",
                    title = "",
                    description = "",
                    thumbUrl = null,
                ),
            )
        cases.forEach { media ->
            val embed: EmbedUi =
                EmbedUi.RecordWithMedia(
                    record = EmbedUi.Record(quotedPost = previewQuotedPost()),
                    media = media,
                )
            assertEquals(null, embed.video, "expected null for media $media")
        }
    }

    @Test
    fun `video is null for embeds that carry no video`() {
        val cases: List<EmbedUi> =
            listOf(
                EmbedUi.Empty,
                EmbedUi.Images(items = persistentListOf()),
                EmbedUi.Record(quotedPost = previewQuotedPost()),
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                EmbedUi.Unsupported(typeUri = "app.bsky.embed.somethingNew"),
            )
        cases.forEach { embed ->
            assertEquals(null, embed.video, "expected null for $embed")
        }
    }

    private fun previewVideo(): EmbedUi.Video =
        EmbedUi.Video(
            posterUrl = "https://cdn/poster.jpg",
            playlistUrl = "https://example/v.m3u8",
            aspectRatio = 16f / 9f,
            durationSeconds = 30,
            altText = null,
        )

    private fun previewQuotedPost(): QuotedPostUi =
        QuotedPostUi(
            uri = "at://did:plc:fake/app.bsky.feed.post/q",
            cid = "bafyqcid000000000000000000000000000000000",
            author =
                AuthorUi(
                    did = "did:plc:fake",
                    handle = "fake.bsky.social",
                    displayName = "Fake",
                    avatarUrl = null,
                ),
            createdAt = Instant.fromEpochSeconds(0),
            text = "quoted text",
            facets = persistentListOf(),
            embed = QuotedEmbedUi.Empty,
        )

    @Test
    fun `PostStatsUi defaults are all zero`() {
        val stats = PostStatsUi()
        assertEquals(0, stats.replyCount)
        assertEquals(0, stats.repostCount)
        assertEquals(0, stats.likeCount)
        assertEquals(0, stats.quoteCount)
    }

    @Test
    fun `ViewerStateUi defaults are all false`() {
        val viewer = ViewerStateUi()
        assertEquals(false, viewer.isLikedByViewer)
        assertEquals(false, viewer.isRepostedByViewer)
        assertEquals(false, viewer.isFollowingAuthor)
    }

    @Test
    fun `createdAt round-trips through Instant_parse`() {
        val raw = "2026-04-25T12:00:00Z"
        val post = PostUiFixtures.fakePost(createdAt = Instant.parse(raw))
        assertEquals(raw, post.createdAt.toString())
    }

    @Test
    fun `facets list is immutable and structurally compared`() {
        val a = PostUiFixtures.fakePost(facets = persistentListOf())
        val b = PostUiFixtures.fakePost(facets = persistentListOf())
        assertEquals(a.facets, b.facets)
    }
}
