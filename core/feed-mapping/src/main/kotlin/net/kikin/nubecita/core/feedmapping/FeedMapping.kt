package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.actor.ProfileView
import io.github.kikin81.atproto.app.bsky.actor.ProfileViewBasic
import io.github.kikin81.atproto.app.bsky.embed.ExternalView
import io.github.kikin81.atproto.app.bsky.embed.GalleryView
import io.github.kikin81.atproto.app.bsky.embed.GalleryViewImage
import io.github.kikin81.atproto.app.bsky.embed.ImagesView
import io.github.kikin81.atproto.app.bsky.embed.RecordView
import io.github.kikin81.atproto.app.bsky.embed.RecordViewBlocked
import io.github.kikin81.atproto.app.bsky.embed.RecordViewDetached
import io.github.kikin81.atproto.app.bsky.embed.RecordViewNotFound
import io.github.kikin81.atproto.app.bsky.embed.RecordViewRecord
import io.github.kikin81.atproto.app.bsky.embed.RecordViewRecordEmbedsUnion
import io.github.kikin81.atproto.app.bsky.embed.RecordWithMediaView
import io.github.kikin81.atproto.app.bsky.embed.RecordWithMediaViewMediaUnion
import io.github.kikin81.atproto.app.bsky.embed.VideoView
import io.github.kikin81.atproto.app.bsky.feed.GeneratorView
import io.github.kikin81.atproto.app.bsky.feed.Post
import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.github.kikin81.atproto.app.bsky.feed.PostViewEmbedUnion
import io.github.kikin81.atproto.app.bsky.feed.ViewerState
import io.github.kikin81.atproto.app.bsky.graph.ListView
import io.github.kikin81.atproto.app.bsky.graph.StarterPackViewBasic
import io.github.kikin81.atproto.app.bsky.labeler.LabelerView
import io.github.kikin81.atproto.runtime.AtField
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Language
import io.github.kikin81.atproto.runtime.UnknownOpenUnionMember
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.Json
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.ThreadPositionUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.data.models.toVerifiedBadge
import kotlin.time.Instant
import io.github.kikin81.atproto.app.bsky.actor.ViewerState as ActorViewerState

/**
 * `Json` instance used to decode the embedded `post.record: JsonObject`
 * payload as a strongly-typed [Post]. Mirrors `XrpcClient.DefaultJson`
 * (`ignoreUnknownKeys = true`) so server additions to the post record
 * schema (new tags, labels, embed payload variants) don't break decode
 * for fields the mapper doesn't read.
 */
private val recordJson: Json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

/**
 * Project a [PostView] into the UI-ready [PostUi]. Returns `null` when
 * the embedded `record: JsonObject` cannot be decoded as a well-formed
 * `app.bsky.feed.post` record (missing required `text` / `createdAt`,
 * type-incompatible value), or when the decoded `createdAt` is not a
 * parseable RFC3339 timestamp.
 *
 * The returned [PostUi] carries `repostedBy = null`. Feed-specific
 * callers that need to surface a `ReasonRepost` author overlay the
 * field via `.copy(repostedBy = ...)` — the per-feed-entry reason
 * lives on [io.github.kikin81.atproto.app.bsky.feed.FeedViewPost.reason]
 * and isn't visible from a bare [PostView], so it's a feed-layer
 * concern not a core projection concern.
 *
 * Also returns `null` when [viewerIsGuest] is `true` and the author asks to
 * be shown only to signed-in people ([asksForSignedInViewers]); a quoted post
 * by such an author maps to [EmbedUi.RecordUnavailable] instead. Every post
 * the app shows passes through here, which is why the rule lives here.
 *
 * @param viewerIsGuest whether the reader is known to have no session. Pass
 *   `SessionStateProvider.viewerIsGuest`; never derive it from a null
 *   [viewerDid], which is also what a signed-in reader's cold start looks like
 *   while the session is still loading. The default hides nothing, so a caller
 *   that cannot tell errs towards showing a signed-in reader everything.
 */
fun PostView.toPostUiCore(
    viewerDid: String? = null,
    viewerIsGuest: Boolean = false,
): PostUi? {
    if (viewerIsGuest && author.labels.asksForSignedInViewers()) return null

    val postRecord =
        runCatching {
            recordJson.decodeFromJsonElement(Post.serializer(), record)
        }.getOrNull() ?: return null

    // `Datetime` is a value class wrapping the raw RFC3339 string and does
    // no validation at construction; a structurally-valid Post can still
    // carry a malformed timestamp string.
    val createdAt =
        runCatching { Instant.parse(postRecord.createdAt.raw) }
            .getOrNull() ?: return null

    return PostUi(
        id = uri.raw,
        cid = cid.raw,
        author = author.toAuthorUi(),
        createdAt = createdAt,
        text = postRecord.text,
        facets = postRecord.facets.valueOrEmpty().toImmutableList(),
        embed = embed.toEmbedUi(viewerIsGuest),
        stats =
            PostStatsUi(
                replyCount = (replyCount ?: 0L).toInt(),
                repostCount = (repostCount ?: 0L).toInt(),
                likeCount = (likeCount ?: 0L).toInt(),
                quoteCount = (quoteCount ?: 0L).toInt(),
                bookmarkCount = (bookmarkCount ?: 0L).toInt(),
            ),
        viewer = viewer.toViewerStateUi(authorViewer = author.viewer, isOwnPost = author.did.raw == viewerDid),
        repostedBy = null,
        threadRootUri =
            (postRecord.reply as? AtField.Defined)
                ?.value
                ?.root
                ?.uri
                ?.raw,
        langs = postRecord.langs.toLanguageTags(),
        editedAt = editedAt.toInstantOrNull(),
        indexedAt = indexedAt.toInstantOrNull(),
    )
}

/**
 * The edit timestamp as an [Instant], or null when the post was never edited
 * or the AppView sent a malformed value. A bad edit timestamp only loses the
 * Edited marker; unlike `createdAt` it never drops the post.
 */
internal fun Datetime?.toInstantOrNull(): Instant? = this?.let { runCatching { Instant.parse(it.raw) }.getOrNull() }

/**
 * The record's declared language tags, or empty when the field was absent.
 *
 * Absent and empty collapse to the same thing deliberately: both mean "this
 * post does not tell us what language it is in", and the translation layer
 * treats that as unknown rather than as the reader's language. Keeping them
 * distinct would buy a difference no caller can act on.
 */
private fun AtField<List<Language>>.toLanguageTags(): ImmutableList<String> {
    // Early return rather than map-then-convert: `langs` is optional and
    // absent on most posts, and this runs once per post on the feed-mapping
    // path, where the empty case would otherwise allocate both an ArrayList
    // and a persistent-list wrapper to hold nothing.
    val raw = valueOrEmpty()
    if (raw.isEmpty()) return persistentListOf()
    return raw.map { it.raw }.toImmutableList()
}

/**
 * Project a single [PostView] to [FeedItemUi.Single], or `null` when
 * [toPostUiCore] cannot produce a well-formed [PostUi] (malformed
 * embedded record, unparseable timestamp).
 *
 * Use this helper for surfaces that render posts as flat,
 * disconnected items regardless of reply context — search results,
 * notification entries, profile post lists, etc. The home timeline
 * uses a different mapping path that detects reply clusters and
 * self-thread chains; this helper deliberately stops short of that
 * projection.
 *
 * Callers should filter `null` entries at the collection boundary
 * (e.g. `posts.mapNotNull(PostView::toFlatFeedItemUiSingle)`).
 */
fun PostView.toFlatFeedItemUiSingle(
    viewerDid: String? = null,
    viewerIsGuest: Boolean = false,
): FeedItemUi.Single? = toPostUiCore(viewerDid, viewerIsGuest)?.let(FeedItemUi::Single)

/**
 * Maps the [PostViewEmbedUnion] open-union variant to PostCard's
 * [EmbedUi] surface (Empty / Images / Video / External / Record /
 * RecordUnavailable / RecordWithMedia / Unsupported).
 *
 * [viewerIsGuest] reaches the quoted-post variants (see
 * [toRecordOrUnavailable]) and a link's publication (see [toStandardSiteUi]).
 */
fun PostViewEmbedUnion?.toEmbedUi(viewerIsGuest: Boolean = false): EmbedUi =
    when (this) {
        null -> EmbedUi.Empty
        is ImagesView -> toEmbedUiImages()
        is GalleryView -> toEmbedUiGallery()
        is ExternalView -> toEmbedUiExternalOrGif(viewerIsGuest)
        is RecordView -> toRecordOrUnavailable(viewerIsGuest)
        is VideoView -> toEmbedUiVideo() ?: EmbedUi.Unsupported(typeUri = "app.bsky.embed.video")
        is RecordWithMediaView -> toEmbedUiRecordWithMedia(viewerIsGuest)
        is PostViewEmbedUnion.Unknown -> EmbedUi.Unsupported(typeUri = type)
        // PostViewEmbedUnion is an open union (not sealed) — Kotlin can't prove
        // exhaustiveness across the known + Unknown variants alone. The
        // generator routes any unrecognized `$type` through the Unknown branch,
        // so this fallback is structurally unreachable; route it through the
        // UnknownOpenUnionMember `type` if a future variant slips past the
        // generator. Sentinel `"unknown"` keeps PostCard's friendly-name
        // label informative if we ever do hit this branch in production.
        else -> EmbedUi.Unsupported(typeUri = (this as? UnknownOpenUnionMember)?.type ?: "unknown")
    }

fun ProfileViewBasic.toAuthorUi(): AuthorUi =
    AuthorUi(
        did = did.raw,
        handle = handle.raw,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: handle.raw,
        avatarUrl = avatar?.raw,
        verifiedBadge = verification.toVerifiedBadge(),
        pronouns = pronouns.toDisplayPronouns(),
        viewerFollowUri = viewer?.following?.raw,
        liveStatus = status.toLiveStatusUi(viewer),
    )

/**
 * The wire `pronouns` text, trimmed, or null when unset or blank — a blank
 * string must not render as an empty "· " after a handle.
 */
fun String?.toDisplayPronouns(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Project a [ProfileView] (the actor shape on
 * `app.bsky.notification.listNotifications#notification`) into the
 * UI-layer [AuthorUi]. Same fields as [ProfileViewBasic.toAuthorUi] —
 * `ProfileView` adds metadata (`description`, `viewer`, `labels`, etc.)
 * that the avatar-stack / actor-list renderers don't read.
 */
fun ProfileView.toAuthorUi(): AuthorUi =
    AuthorUi(
        did = did.raw,
        handle = handle.raw,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: handle.raw,
        avatarUrl = avatar?.raw,
        verifiedBadge = verification.toVerifiedBadge(),
        pronouns = pronouns.toDisplayPronouns(),
        viewerFollowUri = viewer?.following?.raw,
        liveStatus = status.toLiveStatusUi(viewer),
    )

/**
 * Projects the post-level [ViewerState] (like / repost record URIs) into
 * the UI-layer [ViewerStateUi], folding in the author-side moderation
 * flags from the post's `author.viewer` ([app.bsky.actor.defs#viewerState]).
 *
 * Moderation lives on the **actor** viewer state, not the post viewer:
 * `muted` / `blocking` / `blockedBy` are properties of the viewer-actor
 * relationship, independent of any single post. We surface them through
 * `ViewerStateUi` so downstream `PostCard` consumers can read them off
 * the same field they already read like / repost from.
 *
 * Callers that don't have an author viewer (synthetic test fixtures,
 * pure-post contexts) pass `authorViewer = null` and get the all-defaults
 * baseline (`false` for the three flags, follow-relationship `false`).
 */
fun ViewerState?.toViewerStateUi(
    authorViewer: ActorViewerState? = null,
    isOwnPost: Boolean = false,
): ViewerStateUi =
    ViewerStateUi(
        isLikedByViewer = this?.like != null,
        isRepostedByViewer = this?.repost != null,
        isFollowingAuthor = authorViewer?.following != null,
        likeUri = this?.like?.raw,
        repostUri = this?.repost?.raw,
        // Bookmark overlay flag on the post viewer state; no record URI to carry
        // (deleteBookmark keys off the post's own AT URI).
        isBookmarked = this?.bookmarked == true,
        isAuthorMutedByViewer = authorViewer?.muted == true,
        isAuthorBlockedByViewer = authorViewer?.blocking != null,
        isAuthorBlockingViewer = authorViewer?.blockedBy == true,
        // Server-computed threadgate result; fail open when absent (no gate).
        canViewerReply = this?.replyDisabled != true,
        // Server-computed postgate result; fail open when absent (no gate).
        canViewerQuote = this?.embeddingDisabled != true,
        isOwnPost = isOwnPost,
        isPinned = this?.pinned == true,
        isThreadMuted = this?.threadMuted == true,
    )

/**
 * Wrapper-construction helpers — extracted so the parent
 * [toEmbedUi] dispatch and [toMediaEmbed] (used by
 * [toEmbedUiRecordWithMedia]) share one path. Inline construction
 * at both call sites would risk drift (e.g. an `aspectRatio`
 * calculation tweak applied in one path and forgotten in the other).
 *
 * These build on top of the payload helpers ([toImageUiList],
 * [toVideoPayload]) — the payload helpers stay because the
 * inner-quote dispatch ([toQuotedEmbedUi]) needs the inner data
 * without the parent-style wrapper.
 */
fun ImagesView.toEmbedUiImages(): EmbedUi.Images = EmbedUi.Images(items = toImageUiList())

fun GalleryView.toEmbedUiGallery(): EmbedUi.Gallery = EmbedUi.Gallery(items = toGalleryImageUiList())

fun VideoView.toEmbedUiVideo(): EmbedUi.Video? =
    toVideoPayload()?.let { p ->
        EmbedUi.Video(
            posterUrl = p.posterUrl,
            playlistUrl = p.playlistUrl,
            aspectRatio = p.aspectRatio,
            durationSeconds = p.durationSeconds,
            altText = p.altText,
        )
    }

// Returns EmbedUi.MediaEmbed (not the concrete External) so a GIF external
// embed (Klipy/Tenor/.gif) projects to EmbedUi.Gif for inline animated render;
// everything else stays the link-card External. Both callers (top-level + the
// record-with-media media slot) accept MediaEmbed.
fun ExternalView.toEmbedUiExternalOrGif(viewerIsGuest: Boolean = false): EmbedUi.MediaEmbed {
    val uri = external.uri.raw
    return if (isGifExternalUri(uri)) {
        EmbedUi.Gif(
            gifUrl = uri,
            thumbUrl = external.thumb?.raw,
            aspectRatio = gifAspectRatioOrNull(uri),
            alt = external.title.ifBlank { external.description }.takeIf { it.isNotBlank() },
        )
    } else {
        EmbedUi.External(
            uri = uri,
            domain = displayDomainOf(uri),
            title = external.title,
            description = external.description,
            thumbUrl = pictureUrl(),
            standardSite = toStandardSiteUi(viewerIsGuest),
        )
    }
}

/** Quoted-post counterpart of [toEmbedUiExternalOrGif] — GIF externals become [QuotedEmbedUi.Gif]. */
private fun ExternalView.toQuotedExternalOrGif(): QuotedEmbedUi.MediaEmbed {
    val uri = external.uri.raw
    return if (isGifExternalUri(uri)) {
        QuotedEmbedUi.Gif(
            gifUrl = uri,
            thumbUrl = external.thumb?.raw,
            aspectRatio = gifAspectRatioOrNull(uri),
            alt = external.title.ifBlank { external.description }.takeIf { it.isNotBlank() },
        )
    } else {
        QuotedEmbedUi.External(
            uri = uri,
            domain = displayDomainOf(uri),
            title = external.title,
            description = external.description,
            thumbUrl = pictureUrl(),
            // No Subscribe button in a quoted post, so it makes no difference who reads it.
            standardSite = toStandardSiteUi(viewerIsGuest = false),
        )
    }
}

/**
 * Decodes a [RecordViewRecord] into [EmbedUi.Record]. Returns `null`
 * (caller maps to `RecordUnavailable.Unknown`) when the embedded
 * `value: JsonObject` cannot be decoded as a valid `app.bsky.feed.post`
 * (missing required `text` / `createdAt`, type-incompatible value),
 * or when the decoded `createdAt` is not a parseable RFC3339 timestamp.
 *
 * The parent post is NEVER dropped because of a malformed quoted
 * record — that's the contract enforced by `FeedViewPost.toPostUiOrNull`'s
 * caller in `:feature:feed:impl`.
 */
fun RecordViewRecord.toEmbedUiRecord(): EmbedUi.Record? {
    val rec =
        runCatching { recordJson.decodeFromJsonElement(Post.serializer(), value) }
            .getOrNull() ?: return null
    val parsedCreatedAt =
        runCatching { Instant.parse(rec.createdAt.raw) }
            .getOrNull() ?: return null
    return EmbedUi.Record(
        quotedPost =
            QuotedPostUi(
                uri = uri.raw,
                cid = cid.raw,
                author = author.toAuthorUi(),
                createdAt = parsedCreatedAt,
                text = rec.text,
                facets = rec.facets.valueOrEmpty().toImmutableList(),
                embed = embeds?.firstOrNull().toQuotedEmbedUi(),
                threadPosition = ThreadPositionUi.of(index = opThreadPostIndex, count = opThreadPostCount),
                editedAt = editedAt.toInstantOrNull(),
            ),
    )
}

/**
 * Dispatches a [RecordView] over its `record` open-union member. The
 * 4 post-shaped variants map to [EmbedUi.Record] / [EmbedUi.RecordUnavailable],
 * and a feed, list, starter pack or labeler to [EmbedUi.RecordCard]. A member
 * this version does not know maps to
 * [EmbedUi.RecordUnavailable.Reason.UnsupportedType]: it exists, so calling it
 * an unavailable post would be wrong (nubecita-vszf).
 *
 * Return type is [EmbedUi.RecordOrUnavailable] (not the broader
 * `EmbedUi`) because every output is structurally one of the three.
 * Callers that need an `EmbedUi` get the upcast for free since the
 * marker extends `EmbedUi`. Callers that need to feed a
 * `RecordWithMedia.record` slot — which is `RecordOrUnavailable`-typed —
 * use it directly without an `as` cast.
 *
 * For a guest ([viewerIsGuest]), a quoted post whose author asks to be shown
 * only to signed-in people maps to
 * [EmbedUi.RecordUnavailable.Reason.SignedInOnly]: the quoting post stays, the
 * quoted one is withheld. A labeler is its account, so the same rule applies to
 * it; feeds, lists and packs are shown to guests everywhere else too.
 */
fun RecordView.toRecordOrUnavailable(viewerIsGuest: Boolean = false): EmbedUi.RecordOrUnavailable =
    when (val r = record) {
        is RecordViewRecord ->
            if (viewerIsGuest && r.author.labels.asksForSignedInViewers()) {
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.SignedInOnly)
            } else {
                r.toEmbedUiRecord() ?: EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.Unknown)
            }
        is RecordViewNotFound -> EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound)
        is RecordViewBlocked -> EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.Blocked)
        is RecordViewDetached -> EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.Detached)
        is GeneratorView -> r.toRecordCard()
        is ListView -> r.toRecordCard()
        is StarterPackViewBasic -> r.toRecordCard()
        is LabelerView ->
            if (viewerIsGuest && r.creator.labels.asksForSignedInViewers()) {
                EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.SignedInOnly)
            } else {
                r.toRecordCard()
            }
        else -> EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.UnsupportedType)
    }

/**
 * Composes a [RecordWithMediaView] into [EmbedUi.RecordWithMedia],
 * or falls the whole composition through to
 * [EmbedUi.Unsupported] when the media side is malformed (empty
 * video playlist, unknown lexicon variant). The asymmetry with the
 * record side — which always produces a [EmbedUi.RecordOrUnavailable]
 * via graceful unavailable variants — is deliberate: half-rendering
 * a recordWithMedia (media-only without the quote) loses the post's
 * communicative intent, but the record's lexicon-defined unavailable
 * shapes carry author intent.
 */
private fun RecordWithMediaView.toEmbedUiRecordWithMedia(viewerIsGuest: Boolean): EmbedUi {
    val mediaPart =
        media.toMediaEmbed(viewerIsGuest)
            ?: return EmbedUi.Unsupported(typeUri = "app.bsky.embed.recordWithMedia")
    val recordPart = record.toRecordOrUnavailable(viewerIsGuest)
    return EmbedUi.RecordWithMedia(record = recordPart, media = mediaPart)
}

/**
 * Maps a [RecordWithMediaViewMediaUnion] to [EmbedUi.MediaEmbed].
 * Returns `null` for the malformed-media cases (empty video
 * playlist, unknown lexicon variant) — caller falls the whole
 * composition through to [EmbedUi.Unsupported].
 *
 * Routes through the same wrapper-construction helpers
 * ([toEmbedUiImages], [toEmbedUiVideo], [toEmbedUiExternalOrGif]) used by
 * the parent [toEmbedUi] dispatch — single source of truth for
 * wrapper construction, no risk of drift between the two paths.
 */
private fun RecordWithMediaViewMediaUnion.toMediaEmbed(viewerIsGuest: Boolean): EmbedUi.MediaEmbed? =
    when (this) {
        is ImagesView -> toEmbedUiImages()
        is GalleryView -> toEmbedUiGallery()
        is VideoView -> toEmbedUiVideo()
        is ExternalView -> toEmbedUiExternalOrGif(viewerIsGuest)
        else -> null
    }

/**
 * Inner-quote analogue of [toEmbedUiRecordWithMedia]: the doubly-quoted
 * sub-quote is dropped at the type system (see [QuotedEmbedUi]'s
 * deliberate absence of a `Record` variant) and the render layer
 * surfaces a "View thread" chip below the media. Falls the whole
 * composition through to [QuotedEmbedUi.Unsupported] when the media
 * side is malformed (empty video playlist, unknown lexicon variant) —
 * same asymmetry rationale as [toEmbedUiRecordWithMedia].
 */
private fun RecordWithMediaView.toQuotedEmbedUiRecordWithMedia(): QuotedEmbedUi {
    val mediaPart =
        media.toQuotedMediaEmbed()
            ?: return QuotedEmbedUi.Unsupported(typeUri = "app.bsky.embed.recordWithMedia")
    return QuotedEmbedUi.RecordWithMedia(media = mediaPart)
}

/**
 * Maps a [RecordWithMediaViewMediaUnion] to [QuotedEmbedUi.MediaEmbed].
 * Mirrors [toMediaEmbed] (the outer-level variant) and reuses the same
 * payload helpers ([toImageUiList], [toVideoPayload], [displayDomainOf])
 * so the wrapper-construction logic stays one source of truth.
 */
private fun RecordWithMediaViewMediaUnion.toQuotedMediaEmbed(): QuotedEmbedUi.MediaEmbed? =
    when (this) {
        is ImagesView -> QuotedEmbedUi.Images(items = toImageUiList())
        is GalleryView -> QuotedEmbedUi.Gallery(items = toGalleryImageUiList())
        is VideoView ->
            toVideoPayload()?.let { p ->
                QuotedEmbedUi.Video(
                    posterUrl = p.posterUrl,
                    playlistUrl = p.playlistUrl,
                    aspectRatio = p.aspectRatio,
                    durationSeconds = p.durationSeconds,
                    altText = p.altText,
                )
            }
        is ExternalView -> toQuotedExternalOrGif()
        else -> null
    }

/**
 * Maps a quoted post's inner embed (the first element of the lexicon's
 * `embeds` list — multiples are theoretically allowed but practically
 * 0–1) to [QuotedEmbedUi]. The recursion bound is enforced here: a
 * nested [RecordView] maps to [QuotedEmbedUi.QuotedThreadChip]; the
 * mapper does NOT recurse into the doubly-quoted post.
 */
private fun RecordViewRecordEmbedsUnion?.toQuotedEmbedUi(): QuotedEmbedUi =
    when (this) {
        null -> QuotedEmbedUi.Empty
        is ImagesView -> QuotedEmbedUi.Images(items = toImageUiList())
        is VideoView ->
            toVideoPayload()?.let { p ->
                QuotedEmbedUi.Video(
                    posterUrl = p.posterUrl,
                    playlistUrl = p.playlistUrl,
                    aspectRatio = p.aspectRatio,
                    durationSeconds = p.durationSeconds,
                    altText = p.altText,
                )
            } ?: QuotedEmbedUi.Unsupported(typeUri = "app.bsky.embed.video")
        is ExternalView -> toQuotedExternalOrGif()
        is RecordView -> QuotedEmbedUi.QuotedThreadChip
        is RecordWithMediaView -> toQuotedEmbedUiRecordWithMedia()
        // NOTE: a quoted post whose OWN embed is an `app.bsky.embed.gallery#view`
        // falls here to Unsupported — `RecordViewRecordEmbedsUnion` does not yet
        // carry a gallery variant in the lexicon/SDK (unlike PostViewEmbedUnion
        // and RecordWithMediaViewMediaUnion, which do). Upstream gap; revisit when
        // the viewRecord embeds union gains `gallery#view`.
        is RecordViewRecordEmbedsUnion.Unknown -> QuotedEmbedUi.Unsupported(typeUri = type)
        // Open-union fallback — see toEmbedUi's same-shaped comment.
        else -> QuotedEmbedUi.Unsupported(typeUri = (this as? UnknownOpenUnionMember)?.type ?: "unknown")
    }

/**
 * Shared payload helpers — extracted from `toEmbedUi` and used by
 * both the parent dispatch and the inner-quote dispatch. Wrapper
 * variants ([EmbedUi.Images] vs [QuotedEmbedUi.Images], etc.)
 * remain duplicated to keep the recursion bound expressible at the
 * type system, but the underlying construction logic lives once.
 */
private fun ImagesView.toImageUiList(): ImmutableList<ImageUi> =
    images
        .map { image ->
            // Both `fullsize` and `thumb` are required by the lexicon
            // (`app.bsky.embed.images#viewImage`), so both are non-null
            // here. ImageUi.thumbUrl is still typed nullable so non-lexicon
            // sources (test fixtures, future paths) can pass null without
            // fabricating a thumb URL.
            ImageUi(
                fullsizeUrl = image.fullsize.raw,
                thumbUrl = image.thumb.raw,
                altText = image.alt.takeIf { it.isNotBlank() },
                aspectRatio = image.aspectRatio?.let { it.width.toFloat() / it.height.toFloat() },
            )
        }.toImmutableList()

/**
 * Gallery analogue of [toImageUiList] for `app.bsky.embed.gallery#view`.
 * Two wire differences from images: the items are an open union
 * ([GalleryViewItemsUnion]) so unrecognized members are dropped via
 * `filterIsInstance` rather than crashing the whole post; and the view
 * field is named `thumbnail` (vs images' `thumb`) with a non-null
 * `aspectRatio` (vs images' optional one).
 */
private fun GalleryView.toGalleryImageUiList(): ImmutableList<ImageUi> =
    items
        .filterIsInstance<GalleryViewImage>()
        .map { image ->
            ImageUi(
                fullsizeUrl = image.fullsize.raw,
                thumbUrl = image.thumbnail.raw,
                altText = image.alt.takeIf { it.isNotBlank() },
                // Guard against malformed server data: a zero/negative dimension
                // would yield NaN/Infinity and crash Modifier.aspectRatio. Fall
                // back to null (render uses its own default aspect).
                aspectRatio =
                    image.aspectRatio
                        .takeIf { it.width > 0 && it.height > 0 }
                        ?.let { it.width.toFloat() / it.height.toFloat() },
            )
        }.toImmutableList()

/**
 * The five fields required to render a Bluesky video embed
 * (`app.bsky.embed.video#view`). Returned as `null` from
 * [toVideoPayload] when the lexicon's required `playlist` is blank;
 * each call site maps that to its own `Unsupported` variant.
 *
 * Field-by-field notes:
 * - [posterUrl] is the optional `thumbnail` URL; null when absent.
 * - [aspectRatio] falls back to 16:9 (`1.777f`) when the lexicon's
 *   optional field is absent OR carries a non-positive dimension — the
 *   render layer needs a stable, strictly-positive measure before the
 *   poster loads (a zero/negative dimension yields `0f`/Infinity/NaN and
 *   crashes `Modifier.aspectRatio`). Mirrors the image path's guard.
 * - [durationSeconds] is hard-coded to `null` in v1: the lexicon does
 *   NOT currently expose duration. Reserved for a future phase that
 *   sources it from a lexicon evolution or HLS manifest parsing
 *   (tracked in `add-feature-feed-video-embeds`).
 */
private data class VideoPayload(
    val posterUrl: String?,
    val playlistUrl: String,
    val aspectRatio: Float,
    val durationSeconds: Int?,
    val altText: String?,
)

private fun VideoView.toVideoPayload(): VideoPayload? {
    val playlistUrl = playlist.raw
    if (playlistUrl.isBlank()) return null
    val ratio =
        aspectRatio
            ?.takeIf { it.width > 0 && it.height > 0 }
            ?.let { it.width.toFloat() / it.height.toFloat() }
            ?: VIDEO_FALLBACK_ASPECT_RATIO
    return VideoPayload(
        posterUrl = thumbnail?.raw,
        playlistUrl = playlistUrl,
        aspectRatio = ratio,
        durationSeconds = null,
        altText = alt?.takeIf { it.isNotBlank() },
    )
}

private const val VIDEO_FALLBACK_ASPECT_RATIO: Float = 16f / 9f

/**
 * Precomputes the user-readable display host for an external embed URI.
 * Strips a leading `www.` from the parsed host; falls back to the full
 * URI when the input is opaque or malformed (e.g. `mailto:foo@bar.com`)
 * so the render layer always has *something* to show. `URI.host` is null for a
 * host with an underscore, which browsers do open, so that one is read from the
 * authority without its user info and port.
 *
 * Uses `java.net.URI` rather than `android.net.Uri` so the mapper stays
 * JVM-pure and the unit-test path runs without a device runtime stub.
 */
internal fun displayDomainOf(uri: String): String =
    runCatching { java.net.URI(uri) }
        .getOrNull()
        ?.let { it.host ?: it.rawAuthority?.substringAfterLast('@')?.substringBefore(':') }
        ?.lowercase()
        ?.removePrefix("www.")
        ?.ifEmpty { null }
        ?: uri

/**
 * Reads the `value` of an [AtField] for list-shaped fields, treating both
 * `Missing` (key absent) and `Null` (explicit JSON null) as an empty list.
 * The mapper doesn't need to distinguish "the author cleared this field"
 * from "the author never set it" — both produce an empty `PostUi.facets`.
 *
 * Earmarked for promotion upstream into `atproto-kotlin`'s runtime —
 * see [kikin81/atproto-kotlin#32](https://github.com/kikin81/atproto-kotlin/issues/32).
 * Delete this local extension once that lands and we bump the dep.
 */
private fun <T> AtField<List<T>>.valueOrEmpty(): List<T> = (this as? AtField.Defined)?.value ?: emptyList()
