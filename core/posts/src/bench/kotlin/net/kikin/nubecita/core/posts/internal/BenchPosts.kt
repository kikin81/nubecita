package net.kikin.nubecita.core.posts.internal

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import kotlin.time.Instant

/*
 * Deterministic, network-free post fixtures for the bench-flavor single-post
 * read (BenchFakePostRepository). Asset-backed (file:///android_asset/...,
 * asset:///...) so they render fully offline under the `bench` flavor.
 *
 * The thread read is not served from here: it runs the production repository
 * against wire fixtures. The gallery post, its replies and the quoted post are
 * defined a second time in scripts/benchmark/bench_fixtures_to_wire.py, with the
 * same uris, so a post opened from that thread is found here. Change both.
 *
 * The fixtures' AT-URIs are DID-based on purpose: the appview's
 * app.bsky.feed.getPosts only resolves DID-based at-uris, and the bench
 * single-post fake mirrors that (see isDidAtUri) so a deep-link's handle-based
 * URI faithfully reproduces the "Post not found" media-viewer path offline.
 */

/**
 * Whether [this] is a DID-based AT-URI (`at://did:.../...`). Mirrors the
 * appview's `getPosts` constraint: handle-based at-uris (the deep-link form
 * `at://<handle>/...`) are not resolved and surface as NotFound.
 */
internal fun String.isDidAtUri(): Boolean = startsWith("at://did:")

private fun galleryImage(
    name: String,
    alt: String,
    aspect: Float,
): ImageUi =
    ImageUi(
        fullsizeUrl = "file:///android_asset/img/posts/$name",
        thumbUrl = "file:///android_asset/img/posts/$name",
        altText = alt,
        aspectRatio = aspect,
    )

private fun benchTextPost(
    rkey: String,
    didSuffix: String,
    handle: String,
    displayName: String,
    avatar: String,
    createdAt: String,
    body: String,
    stats: PostStatsUi,
    embed: EmbedUi = EmbedUi.Empty,
): PostUi =
    PostUi(
        id = "at://did:plc:$didSuffix/app.bsky.feed.post/$rkey",
        cid = "bafyreibench${didSuffix}00000000000000000000000000000000000000",
        author =
            AuthorUi(
                did = "did:plc:$didSuffix",
                handle = handle,
                displayName = displayName,
                avatarUrl = "file:///android_asset/img/avatars/$avatar",
            ),
        createdAt = Instant.parse(createdAt),
        text = body,
        facets = persistentListOf(),
        embed = embed,
        stats = stats,
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * The asset-backed video post that unblocks the fullscreen player under bench
 * (resolved via `getPost` when the bench journey taps the feed's video post).
 */
internal val benchVideoPost: PostUi =
    PostUi(
        id = "at://did:plc:benchivy/app.bsky.feed.post/canyon",
        cid = "bafyreiivyf00000000000000000000000000000000000000000001",
        author =
            AuthorUi(
                did = "did:plc:benchivy",
                handle = "ivy.fpv",
                displayName = "Ivy Park",
                avatarUrl = "file:///android_asset/img/avatars/hugo.jpg",
            ),
        createdAt = Instant.parse("2026-06-01T12:00:00Z"),
        text =
            "test flight over the canyon yesterday. half a battery on hard cuts " +
                "between rim, slot, and the wash.",
        facets = persistentListOf(),
        embed =
            EmbedUi.Video(
                posterUrl = "file:///android_asset/img/posts/video-poster-3.jpg",
                playlistUrl = "asset:///video/clip-3.mp4",
                aspectRatio = 1.7777778f,
                durationSeconds = 15,
                altText = "Fast cuts between FPV drone shots over canyon terrain.",
            ),
        stats = PostStatsUi(replyCount = 9, repostCount = 2, likeCount = 41),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * The self-authored **pinned** post for the bench profile ("Nubecita Bench").
 * Resolved via `getPost` when the profile's pinned-post strongRef is displayed
 * at the top of the Posts tab. Its DID matches the bench profile so it reads as
 * an own-profile pin. Kept in sync with the `pinnedPost` ref set in
 * `:feature:profile:impl`'s bench `BenchProfileMapper`.
 */
internal val benchPinnedPost: PostUi =
    PostUi(
        id = "at://did:plc:benchnubecita0000000000000/app.bsky.feed.post/pinned0000001",
        cid = "bafyreibenchpinned00000000000000000000000000000000000001",
        author =
            AuthorUi(
                did = "did:plc:benchnubecita0000000000000",
                handle = "bench.nubecita.app",
                displayName = "Nubecita Bench",
                avatarUrl = "file:///android_asset/img/brand/app-icon.png",
            ),
        createdAt = Instant.parse("2026-05-01T09:00:00Z"),
        text =
            "Pinned: welcome to Nubecita — a fast, native Bluesky client for Android. " +
                "120hz scrolling or bust. 🐳",
        facets = persistentListOf(),
        embed = EmbedUi.Empty,
        stats = PostStatsUi(replyCount = 12, repostCount = 48, likeCount = 305),
        // The viewer's own pinned post — the appview flags it pinned for its author.
        viewer = ViewerStateUi(isOwnPost = true, isPinned = true),
        repostedBy = null,
    )

/**
 * The pinned post of the marketing set's account (Maya Ortega). Both fixture
 * sets sign in as the same DID, so this shares [benchPinnedPost]'s uri; it is
 * what `getPost` answers while the marketing set is active, or the marketing
 * profile would pin the bench account's post above its own.
 *
 * The same post as the first item of the marketing author feed, written by
 * `scripts/benchmark/bench_marketing_content.py` (`pinned`). Change both:
 * `BenchFakePostRepositoryTest` compares the two.
 */
internal val benchMarketingPinnedPost: PostUi =
    PostUi(
        id = benchPinnedPost.id,
        cid = "bafyreimkmaya0035000000000000000000000000000000",
        author =
            AuthorUi(
                did = "did:plc:benchnubecita0000000000000",
                handle = "maya.nubecita.app",
                displayName = "Maya Ortega",
                avatarUrl = "file:///android_asset/img/avatars/gabe.jpg",
            ),
        createdAt = Instant.parse("2026-06-09T08:00:00Z"),
        text =
            "New here? Start with the Ridge Walk series: three days, forty kilometres, " +
                "and one very tired pair of shoes. 🥾",
        facets = persistentListOf(),
        embed =
            EmbedUi.Images(
                items =
                    persistentListOf(
                        galleryImage("ridge-overlook.jpg", "A wide valley under broken cloud, mountains on both sides.", 1.5f),
                    ),
            ),
        stats = PostStatsUi(replyCount = 18, repostCount = 44, likeCount = 731),
        viewer = ViewerStateUi(isOwnPost = true, isPinned = true),
        repostedBy = null,
    )

/**
 * The post that opens the marketing timeline, for the media viewer: without it
 * [BenchFakePostRepository.getPost] falls back to [benchGalleryPost], whose
 * photos are the same and whose words are not.
 *
 * The same post as `gallery` in `scripts/benchmark/bench_marketing_content.py`.
 * Change both: `BenchFakePostRepositoryTest` compares the two.
 */
internal val benchMarketingGalleryPost: PostUi =
    PostUi(
        id = "at://did:plc:mkjess/app.bsky.feed.post/ridgewalk2357",
        cid = "bafyreimkjess0001000000000000000000000000000000",
        author =
            AuthorUi(
                did = "did:plc:mkjess",
                handle = "jess.trails",
                displayName = "Jess Moreno",
                avatarUrl = "file:///android_asset/img/avatars/elena.jpg",
            ),
        createdAt = Instant.parse("2026-06-14T07:30:00Z"),
        text =
            "Three days on the ridge: first light at the pass, the long walk in, " +
                "and the map that got us there.",
        facets = persistentListOf(),
        embed =
            EmbedUi.Images(
                items =
                    persistentListOf(
                        galleryImage("ridge-overlook.jpg", "A wide valley under broken cloud, mountains on both sides.", 1.5f),
                        galleryImage("ridge-trail.jpg", "A path through tall trees in morning light.", 0.75f),
                        galleryImage("ridge-flower.jpg", "Red poppies against a blue sky.", 1.0f),
                        galleryImage("topo-map.jpg", "A wall map of the world covered in coloured pins.", 1.0f),
                    ),
            ),
        stats = PostStatsUi(replyCount = 24, repostCount = 61, likeCount = 842),
        viewer =
            ViewerStateUi(
                isLikedByViewer = true,
                isFollowingAuthor = true,
                likeUri = "at://did:plc:benchnubecita0000000000000/app.bsky.feed.like/benchlike",
            ),
        repostedBy = null,
    )

/**
 * The multi-image **gallery** post used as the focus of the bench post-detail
 * thread. Tapping any image opens the media viewer, which re-reads the post via
 * `getPost(focus.id)` — DID-based, so it resolves (the deep-link fix). Backed by
 * four committed `img/posts` assets.
 */
internal val benchGalleryPost: PostUi =
    PostUi(
        // rkey is a syntactically valid 13-char TID ([2-7a-z]{13}) so the
        // post deep-link matcher (isValidRkey) accepts a deep link into this
        // bench post — `https://bsky.app/profile/jess.trails/post/ridgewalk2357`.
        id = "at://did:plc:benchjess/app.bsky.feed.post/ridgewalk2357",
        cid = "bafyreijess00000000000000000000000000000000000000000001",
        author =
            AuthorUi(
                did = "did:plc:benchjess",
                handle = "jess.trails",
                displayName = "Jessica Elena",
                avatarUrl = "file:///android_asset/img/avatars/elena.jpg",
            ),
        createdAt = Instant.parse("2026-06-02T09:30:00Z"),
        text =
            "three days on the ridge — first light on the crux pitch, the long walk in, " +
                "and the topo that got us there.",
        facets = persistentListOf(),
        embed =
            EmbedUi.Images(
                items =
                    persistentListOf(
                        galleryImage("ridge-overlook.jpg", "Sunrise over the ridge crest.", 1.5f),
                        galleryImage("ridge-trail.jpg", "The trail switchbacking up to the crux.", 0.75f),
                        galleryImage("ridge-flower.jpg", "Alpine flowers at the saddle.", 1.0f),
                        galleryImage("topo-map.jpg", "Topographic map with the route traced in red.", 1.3333334f),
                    ),
            ),
        stats = PostStatsUi(replyCount = 2, repostCount = 12, likeCount = 88),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * A quoted post that itself carries an image gallery — embedded by
 * [benchGalleryReplies]' quote reply. Tapping its image must open the media
 * viewer for THIS post (uri below), not the quoted-post detail (nubecita-5g71).
 */
internal val benchQuotedImagePost: QuotedPostUi =
    QuotedPostUi(
        uri = "at://did:plc:benchdana/app.bsky.feed.post/quotedshot",
        cid = "bafyreidana00000000000000000000000000000000000000000001",
        author =
            AuthorUi(
                did = "did:plc:benchdana",
                handle = "dana.peaks",
                displayName = "Dana",
                avatarUrl = "file:///android_asset/img/avatars/carmen.jpg",
            ),
        createdAt = Instant.parse("2026-06-02T08:00:00Z"),
        text = "reposting last spring's traverse — same saddle, different light.",
        facets = persistentListOf(),
        embed =
            QuotedEmbedUi.Images(
                items =
                    persistentListOf(
                        galleryImage("ridge-flower.jpg", "Alpine flowers at the saddle.", 1.0f),
                    ),
            ),
    )

/**
 * Replies beneath [benchGalleryPost] so the bench post-detail renders a full
 * thread (focus + replies) — a richer tablet list-detail pane than the empty
 * "select post" placeholder. Also the on-device repro fixtures for
 * nubecita-5g71:
 *  - Gabe's reply carries its OWN image gallery → tapping it must open the
 *    media viewer, not that reply's detail.
 *  - Carmen's reply QUOTES [benchQuotedImagePost] (which has an image) →
 *    tapping the quoted image must open the media viewer for the quoted post,
 *    not the quoted-post detail.
 */
internal val benchGalleryReplies: List<PostUi> =
    listOf(
        benchTextPost(
            rkey = "reply1",
            didSuffix = "benchgabe",
            handle = "gabe.climbs",
            displayName = "Gabe",
            avatar = "gabe.jpg",
            createdAt = "2026-06-02T10:05:00Z",
            body = "that second frame is unreal. what time did you start the approach? here's mine:",
            stats = PostStatsUi(replyCount = 0, repostCount = 0, likeCount = 6),
            embed =
                EmbedUi.Images(
                    items =
                        persistentListOf(
                            galleryImage("ridge-trail.jpg", "My approach shot at first light.", 0.75f),
                        ),
                ),
        ),
        benchTextPost(
            rkey = "reply2",
            didSuffix = "benchcarmen",
            handle = "carmen.alpine",
            displayName = "Carmen",
            avatar = "carmen.jpg",
            createdAt = "2026-06-02T10:40:00Z",
            body = "saving the topo. been eyeing this line all season — reminds me of this:",
            stats = PostStatsUi(replyCount = 0, repostCount = 1, likeCount = 14),
            embed = EmbedUi.Record(quotedPost = benchQuotedImagePost),
        ),
    )

/**
 * Filler replies below [benchGalleryReplies] so the bench thread is tall enough
 * to actually SCROLL the focus card up under the app bar. Without enough content
 * below the focus, the list has nowhere to go and the toolbar swap can never
 * fire on device — a fixture that silently passes by never reaching the code.
 *
 * They sit below the fold at scroll 0, so the `a09PostDetail` marketing capture
 * (which opens this thread at the top) is unaffected.
 */
internal val benchThreadFillerReplies: List<PostUi> =
    listOf(
        "the topo is the real gift here, thank you" to "benchdana",
        "how long was the approach in total?" to "benchgabe",
        "adding this to the list for september" to "benchcarmen",
        "that alpine flower shot though" to "benchdana",
        "did you bivvy at the saddle or push through?" to "benchgabe",
        "saving all four of these" to "benchcarmen",
    ).mapIndexed { index, (body, didSuffix) ->
        benchTextPost(
            rkey = "filler${index + 1}",
            didSuffix = didSuffix,
            handle =
                when (didSuffix) {
                    "benchdana" -> "dana.peaks"
                    "benchgabe" -> "gabe.climbs"
                    else -> "carmen.alpine"
                },
            displayName =
                when (didSuffix) {
                    "benchdana" -> "Dana"
                    "benchgabe" -> "Gabe"
                    else -> "Carmen"
                },
            avatar =
                when (didSuffix) {
                    "benchdana" -> "carmen.jpg"
                    "benchgabe" -> "gabe.jpg"
                    else -> "carmen.jpg"
                },
            createdAt = "2026-06-02T11:${((index + 1) * 5).toString().padStart(2, '0')}:00Z",
            body = body,
            stats = PostStatsUi(replyCount = 0, repostCount = 0, likeCount = index + 1),
        )
    }

/**
 * A `PostUi` view of [benchQuotedImagePost] (same uri + image) so the media
 * viewer's `getPost(quotedUri)` resolves when a quoted-post image is tapped.
 */
internal val benchQuotedImageAsPost: PostUi =
    PostUi(
        id = benchQuotedImagePost.uri,
        cid = benchQuotedImagePost.cid,
        author = benchQuotedImagePost.author,
        createdAt = benchQuotedImagePost.createdAt,
        text = benchQuotedImagePost.text,
        facets = persistentListOf(),
        embed =
            EmbedUi.Images(
                items =
                    persistentListOf(
                        galleryImage("ridge-flower.jpg", "Alpine flowers at the saddle.", 1.0f),
                    ),
            ),
        stats = PostStatsUi(replyCount = 0, repostCount = 3, likeCount = 20),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * Every bench post the media viewer / fullscreen player can be asked to re-read
 * by canonical (DID-based) uri: the gallery focus, each reply that carries its
 * own media, and the quoted-image post. [BenchFakePostRepository.getPost] uses
 * this before falling back to the video post.
 */
internal val benchPostsByUri: Map<String, PostUi> =
    buildMap {
        put(benchPinnedPost.id, benchPinnedPost)
        put(benchGalleryPost.id, benchGalleryPost)
        put(benchQuotedImageAsPost.id, benchQuotedImageAsPost)
        benchGalleryReplies.forEach { put(it.id, it) }
        benchThreadFillerReplies.forEach { put(it.id, it) }
    }

/**
 * The posts the marketing set answers itself, by uri: one that shares its uri
 * with a default post, and one the default set doesn't have.
 * [BenchFakePostRepository.getPost] looks here first while that set is active.
 */
internal val benchMarketingPostsByUri: Map<String, PostUi> =
    listOf(benchMarketingPinnedPost, benchMarketingGalleryPost).associateBy { it.id }
