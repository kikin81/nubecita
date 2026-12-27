package net.kikin.nubecita.data.models

/**
 * The [QuotedPostUi] this embed carries, if any — single source of truth
 * for the question "given an [EmbedUi], where (if anywhere) is a quoted
 * post?"
 *
 * Returns:
 * - The `quotedPost` for [EmbedUi.Record].
 * - The inner `record.quotedPost` for [EmbedUi.RecordWithMedia] when its
 *   `record` slot is a resolved [EmbedUi.Record].
 * - `null` for everything else (including [EmbedUi.RecordWithMedia] whose
 *   `record` is [EmbedUi.RecordUnavailable] or [EmbedUi.RecordCard] — there's
 *   no resolved quoted post in either case).
 *
 * Both feature-feed's `FeedScreen` slot wiring and feature-feed-video's
 * `videoBindingFor` resolver consume this property rather than re-deriving
 * the chained-cast pattern at each call site. When future lexicon
 * evolution introduces another composite embed type that contains a
 * quoted post, this extension property is the single point of update.
 */
public val EmbedUi.quotedRecord: QuotedPostUi?
    get() =
        when (this) {
            is EmbedUi.Record -> quotedPost
            is EmbedUi.RecordWithMedia -> (record as? EmbedUi.Record)?.quotedPost
            else -> null
        }

/**
 * The [EmbedUi.ImageContainerEmbed] (Images or Gallery) this embed renders, if
 * any — single source of truth for "given an [EmbedUi], where (if anywhere) is
 * a flat image set?"
 *
 * Returns:
 * - The embed itself when it is a direct [EmbedUi.ImageContainerEmbed].
 * - The `media` half of an [EmbedUi.RecordWithMedia] when that media is an
 *   image container (a quote post carrying its own attached images/gallery).
 * - `null` for everything else.
 *
 * Consumers (the media viewer's resolve guard, the notification subject
 * preview) use this rather than re-deriving the direct-vs-nested cast at each
 * call site — mirrors [quotedRecord]. A future composite embed that carries a
 * media slot updates here once.
 */
public val EmbedUi.imageContainer: EmbedUi.ImageContainerEmbed?
    get() =
        when (this) {
            is EmbedUi.ImageContainerEmbed -> this
            is EmbedUi.RecordWithMedia -> media as? EmbedUi.ImageContainerEmbed
            else -> null
        }

/**
 * The [EmbedUi.Video] this embed carries in its own media slot, if any — single
 * source of truth for "given an [EmbedUi], where (if anywhere) is a directly
 * playable video?"
 *
 * Returns:
 * - The embed itself when it is a direct [EmbedUi.Video].
 * - The `media` half of an [EmbedUi.RecordWithMedia] when that media is a video
 *   (a quote post carrying its own attached video).
 * - `null` for everything else. `media` is typed [EmbedUi.MediaEmbed], so
 *   images/external/gif land here — unwrapping must not turn every quote post
 *   into a video post.
 *
 * Scoped to this embed's own media slot, exactly like [imageContainer]: a video
 * that lives inside the *quoted* post is reached via [quotedRecord] instead,
 * because it is a different post with a different identity. Consumers that need
 * both (the feed's autoplay binding) compose the two rather than re-deriving
 * either.
 *
 * A flat `as? EmbedUi.Video` at the call site missed every quote-post video and
 * surfaced "Something went wrong" on a post that plays fine elsewhere
 * (nubecita-o91i) — which is why this lives here rather than in one feature.
 */
public val EmbedUi.video: EmbedUi.Video?
    get() =
        when (this) {
            is EmbedUi.Video -> this
            is EmbedUi.RecordWithMedia -> media as? EmbedUi.Video
            else -> null
        }

/**
 * The content warning the moderation layer baked onto this embed's own media
 * slot, or `null` when none — the read side of [withMediaContentWarning].
 *
 * Reads a direct [EmbedUi.MediaEmbed] (images, gallery, video, external, gif)
 * or the `media` half of an [EmbedUi.RecordWithMedia]. Record-shaped embeds
 * return `null`: a quoted post's own media is not moderated here. Scoped to
 * this embed's own media slot, exactly like [imageContainer] and [video].
 */
public val EmbedUi.mediaContentWarning: MediaContentWarning?
    get() =
        when (this) {
            is EmbedUi.MediaEmbed -> contentWarning
            is EmbedUi.RecordWithMedia -> media.contentWarning
            else -> null
        }

/**
 * Returns a copy of this media embed with [warning] applied (pass `null` to
 * clear). Exhaustive over the [EmbedUi.MediaEmbed] variants, so a new media
 * kind becomes a compile error here. Each arm calls the variant's own `copy`,
 * so [EmbedUi.Images] and [EmbedUi.Gallery] cannot share a single
 * [EmbedUi.ImageContainerEmbed] arm.
 */
public fun EmbedUi.MediaEmbed.withContentWarning(warning: MediaContentWarning?): EmbedUi.MediaEmbed =
    when (this) {
        is EmbedUi.Images -> copy(contentWarning = warning)
        is EmbedUi.Gallery -> copy(contentWarning = warning)
        is EmbedUi.Video -> copy(contentWarning = warning)
        is EmbedUi.External -> copy(contentWarning = warning)
        is EmbedUi.Gif -> copy(contentWarning = warning)
    }

/**
 * Returns a copy of this embed with [warning] applied to its media slot.
 *
 * - A direct media embed (images / video / gif / external) is covered.
 * - A [EmbedUi.RecordWithMedia] covers only its `media` half — the quoted
 *   record carries its own separate labels and is left untouched.
 * - Every non-media embed ([EmbedUi.Empty], [EmbedUi.Record],
 *   [EmbedUi.RecordCard], [EmbedUi.RecordUnavailable], [EmbedUi.Unsupported])
 *   is returned unchanged.
 *
 * This is the single seam the moderation layer (`:core:feed-mapping`) uses to
 * stamp a precomputed decision onto a post; it does no resolving itself.
 */
public fun EmbedUi.withMediaContentWarning(warning: MediaContentWarning?): EmbedUi =
    when (this) {
        is EmbedUi.MediaEmbed -> withContentWarning(warning)
        is EmbedUi.RecordWithMedia -> copy(media = media.withContentWarning(warning))
        else -> this
    }
