package net.kikin.nubecita.core.drafts.internal

import android.net.Uri
import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedExternal
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedGallery
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedImage
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedRecord
import io.github.kikin81.atproto.app.bsky.draft.DraftPost
import io.github.kikin81.atproto.app.bsky.draft.DraftPostgateEmbeddingRulesUnion
import io.github.kikin81.atproto.app.bsky.draft.DraftThreadgateAllowUnion
import io.github.kikin81.atproto.app.bsky.draft.DraftView
import io.github.kikin81.atproto.app.bsky.feed.PostgateDisableRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowerRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowingRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateListRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateMentionRule
import io.github.kikin81.atproto.runtime.Language
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.ReplyAudience
import java.util.Locale
import kotlin.time.Instant
import io.github.kikin81.atproto.runtime.Uri as WireUri

private const val MAX_DRAFT_LANGS = 3
private const val MAX_IMAGES_EMBED = 4

/**
 * The draft as the list and the composer see it. Never throws: a draft this
 * can't read comes back as [DraftBlocker.Unreadable], so one odd draft from
 * another app can't take the whole list down.
 *
 * @param resolveImage Turns one of this device's file references into the
 *   file's Uri, or `null` when it isn't there. It owns the validation of the
 *   name; it is never called for a draft another device saved.
 */
internal fun DraftView.toSavedDraft(
    ourDeviceId: String,
    resolveImage: (name: String) -> Uri?,
): SavedDraft =
    try {
        read(ourDeviceId, resolveImage)
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        blocked(DraftBlocker.Unreadable, updatedAt = parseInstantOrNull(updatedAt.raw) ?: Instant.DISTANT_PAST)
    }

private fun DraftView.read(
    ourDeviceId: String,
    resolveImage: (String) -> Uri?,
): SavedDraft {
    val updated = Instant.parse(updatedAt.raw)
    val post = draft.posts.firstOrNull()
    val blocker =
        when {
            post == null -> DraftBlocker.Unreadable
            draft.posts.size > 1 -> DraftBlocker.Thread
            post.labels != null -> DraftBlocker.ContentWarning
            draft.hasUnreadableShape(post) -> DraftBlocker.Unreadable
            draft.threadgateAllow.orEmpty().any { it is ThreadgateListRule } -> DraftBlocker.ListReplyRule
            else -> null
        }
    if (post == null || blocker != null) return blocked(blocker ?: DraftBlocker.Unreadable, updated)

    val images = post.imageRefs()
    val videoCount = post.embedVideos.orEmpty().size
    val attachments: List<ComposerAttachment>
    val media: DraftMedia
    when {
        images.isEmpty() && videoCount == 0 -> {
            attachments = emptyList()
            media = DraftMedia.None
        }
        draft.deviceId == ourDeviceId -> {
            attachments = images.mapNotNull { it.toAttachmentOrNull(resolveImage) }
            media = DraftMedia.OnThisDevice(imageCount = attachments.size, missingCount = images.size - attachments.size)
        }
        else -> {
            attachments = emptyList()
            media = DraftMedia.OnOtherDevice(imageCount = images.size, videoCount = videoCount, deviceName = draft.deviceName)
        }
    }
    val quote = post.embedRecords?.firstOrNull()?.record
    val link =
        post.embedExternals
            ?.firstOrNull()
            ?.uri
            ?.raw
    return SavedDraft(
        id = id.raw,
        updatedAt = updated,
        previewText = post.text,
        postCount = 1,
        hasQuote = quote != null,
        linkUri = link,
        media = media,
        blocker = null,
        content =
            DraftContent(
                text = post.text,
                langs =
                    draft.langs
                        ?.takeIf { it.isNotEmpty() }
                        ?.map { it.raw }
                        ?.toImmutableList(),
                audience = PostAudience(reply = draft.replyAudience(), allowQuotes = draft.postgateEmbeddingRules.isNullOrEmpty()),
                quote = quote,
                linkUri = link,
                attachments = attachments.toImmutableList(),
            ),
    )
}

private fun DraftView.blocked(
    blocker: DraftBlocker,
    updatedAt: Instant,
): SavedDraft {
    val first = draft.posts.firstOrNull()
    return SavedDraft(
        id = id.raw,
        updatedAt = updatedAt,
        previewText =
            first
                ?.text
                .orEmpty()
                .takeIf { blocker != DraftBlocker.Unreadable || draft.posts.isNotEmpty() }
                .orEmpty(),
        postCount = draft.posts.size,
        hasQuote = false,
        linkUri = null,
        media = DraftMedia.None,
        blocker = blocker,
        content = null,
    )
}

/** Anything the composer couldn't hold, short of the named blockers. */
private fun Draft.hasUnreadableShape(post: DraftPost): Boolean =
    threadgateAllow.orEmpty().any { !it.isKnownReplyRule() } ||
        postgateEmbeddingRules.orEmpty().any { it !is PostgateDisableRule } ||
        post.embedRecords.orEmpty().size > 1 ||
        post.embedExternals.orEmpty().size > 1 ||
        post.embedGallery
            ?.items
            .orEmpty()
            .any { it !is DraftEmbedImage }

private fun DraftThreadgateAllowUnion.isKnownReplyRule(): Boolean =
    this is ThreadgateMentionRule ||
        this is ThreadgateFollowerRule ||
        this is ThreadgateFollowingRule ||
        this is ThreadgateListRule

private fun Draft.replyAudience(): ReplyAudience {
    val rules = threadgateAllow ?: return ReplyAudience.Everyone
    if (rules.isEmpty()) return ReplyAudience.Nobody
    return ReplyAudience.Combination(
        followers = rules.any { it is ThreadgateFollowerRule },
        following = rules.any { it is ThreadgateFollowingRule },
        mentioned = rules.any { it is ThreadgateMentionRule },
    )
}

/** Every image a draft post references, `embedImages` first, then the gallery. */
internal fun DraftPost.imageRefs(): List<DraftEmbedImage> = embedImages.orEmpty() + embedGallery?.items.orEmpty().filterIsInstance<DraftEmbedImage>()

internal fun DraftPost.hasMedia(): Boolean = imageRefs().isNotEmpty() || !embedVideos.isNullOrEmpty()

/**
 * An update to this draft sends its media back untouched: another device
 * saved it, and the caller hasn't asked to drop it.
 */
internal fun Draft.keepsOtherDeviceMedia(
    device: DeviceIdentity,
    dropOtherDeviceMedia: Boolean,
): Boolean = !dropOtherDeviceMedia && deviceId != device.id && posts.firstOrNull()?.hasMedia() == true

/** The image files this device wrote for the draft, across all its posts. Empty for a draft another device saved. */
internal fun Draft.ourImageNames(device: DeviceIdentity): Set<String> = if (deviceId == device.id) posts.flatMap { it.imageRefs() }.map { it.localRef.path }.toSet() else emptySet()

private fun DraftEmbedImage.toAttachmentOrNull(resolveImage: (String) -> Uri?): ComposerAttachment? {
    val name = localRef.path
    val mimeType = IMAGE_MIME_BY_EXTENSION[name.substringAfterLast('.', "").lowercase(Locale.ROOT)] ?: return null
    val uri = resolveImage(name) ?: return null
    return ComposerAttachment(uri = uri, mimeType = mimeType, alt = alt.orEmpty())
}

private val IMAGE_MIME_BY_EXTENSION =
    mapOf(
        "jpg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
    )

private fun parseInstantOrNull(raw: String): Instant? =
    try {
        Instant.parse(raw)
    } catch (e: IllegalArgumentException) {
        null
    }

/**
 * The draft to send for [this] content. An update starts from [base], the
 * server's copy, and replaces only what the composer owns: text, languages,
 * the reply and quote rules, the quoted post, the link and this device's
 * images. Everything else on [base] goes back as it came.
 *
 * Media another device saved is kept, with that device's id and name, unless
 * [dropOtherDeviceMedia] is set. The draft is stamped with [device] when it is
 * new or when it now carries this device's images.
 */
internal fun DraftContent.toWireDraft(
    base: Draft?,
    device: DeviceIdentity,
    imageRefs: List<DraftEmbedImage>,
    dropOtherDeviceMedia: Boolean,
): Draft {
    val basePost = base?.posts?.firstOrNull()
    val keepOtherDeviceMedia = base != null && base.keepsOtherDeviceMedia(device, dropOtherDeviceMedia)
    val post =
        (basePost ?: DraftPost(text = text)).copy(
            text = text,
            embedRecords = quote?.let { listOf(DraftEmbedRecord(it)) },
            embedExternals = linkUri?.let { listOf(DraftEmbedExternal(WireUri(it))) },
            embedImages = if (keepOtherDeviceMedia) basePost?.embedImages else imageRefs.takeIf { it.size in 1..MAX_IMAGES_EMBED },
            embedGallery =
                if (keepOtherDeviceMedia) {
                    basePost?.embedGallery
                } else {
                    imageRefs.takeIf { it.size > MAX_IMAGES_EMBED }?.let { DraftEmbedGallery(it) }
                },
            embedVideos = if (keepOtherDeviceMedia) basePost?.embedVideos else null,
        )
    val stampOurs = !keepOtherDeviceMedia && (base == null || imageRefs.isNotEmpty())
    return (base ?: Draft(posts = emptyList())).copy(
        deviceId = if (stampOurs) device.id else base?.deviceId,
        deviceName = if (stampOurs) device.name else base?.deviceName,
        langs = langs?.takeIf { it.isNotEmpty() }?.take(MAX_DRAFT_LANGS)?.map(::Language),
        threadgateAllow = audience.reply.toThreadgateAllow(),
        postgateEmbeddingRules = if (audience.allowQuotes) null else listOf<DraftPostgateEmbeddingRulesUnion>(PostgateDisableRule()),
        posts = listOf(post),
    )
}

// Mirrors DefaultPostingRepository.threadgateAllowRules: absent means everyone,
// an empty list means nobody.
private fun ReplyAudience.toThreadgateAllow(): List<DraftThreadgateAllowUnion>? =
    when (this) {
        ReplyAudience.Everyone -> null
        ReplyAudience.Nobody -> emptyList()
        is ReplyAudience.Combination ->
            buildList {
                if (followers) add(ThreadgateFollowerRule())
                if (following) add(ThreadgateFollowingRule())
                if (mentioned) add(ThreadgateMentionRule())
            }
    }
