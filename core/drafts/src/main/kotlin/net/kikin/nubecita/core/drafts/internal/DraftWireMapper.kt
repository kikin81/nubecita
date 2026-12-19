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
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.drafts.DraftRepository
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
    val posts = draft.posts
    val first = posts.firstOrNull()
    val blocker =
        when {
            first == null -> DraftBlocker.Unreadable
            posts.size > DraftRepository.MAX_POSTS -> DraftBlocker.TooManyPosts
            posts.any { it.labels != null } -> DraftBlocker.ContentWarning
            draft.hasUnreadableShape() -> DraftBlocker.Unreadable
            draft.threadgateAllow.orEmpty().any { it is ThreadgateListRule } -> DraftBlocker.ListReplyRule
            else -> null
        }
    if (first == null || blocker != null) return blocked(blocker ?: DraftBlocker.Unreadable, updated)

    val imageCount = posts.sumOf { it.imageRefs().size }
    val videoCount = posts.sumOf { it.embedVideos.orEmpty().size }
    val ours = draft.deviceId == ourDeviceId
    // Another device's references are never resolved: the files aren't here.
    val attachments: List<List<ComposerAttachment>> =
        posts.map { post -> if (ours) post.imageRefs().mapNotNull { it.toAttachmentOrNull(resolveImage) } else emptyList() }
    val media: DraftMedia =
        when {
            imageCount == 0 && videoCount == 0 -> DraftMedia.None
            ours -> {
                val found = attachments.sumOf { it.size }
                DraftMedia.OnThisDevice(imageCount = found, missingCount = imageCount - found)
            }
            else -> DraftMedia.OnOtherDevice(imageCount = imageCount, videoCount = videoCount, deviceName = draft.deviceName)
        }
    val contents = posts.mapIndexed { index, post -> post.toContent(origin = index, attachments = attachments[index]) }
    return SavedDraft(
        id = id.raw,
        updatedAt = updated,
        previewText = first.text,
        postCount = posts.size,
        hasQuote = contents.first().quote != null,
        linkUri = contents.first().linkUri,
        media = media,
        blocker = null,
        content =
            DraftContent(
                posts = contents.toImmutableList(),
                langs =
                    draft.langs
                        ?.takeIf { it.isNotEmpty() }
                        ?.map { it.raw }
                        ?.toImmutableList(),
                audience = PostAudience(reply = draft.replyAudience(), allowQuotes = draft.postgateEmbeddingRules.isNullOrEmpty()),
            ),
    )
}

private fun DraftPost.toContent(
    origin: Int,
    attachments: List<ComposerAttachment>,
) = DraftPostContent(
    text = text,
    quote = embedRecords?.firstOrNull()?.record,
    linkUri =
        embedExternals
            ?.firstOrNull()
            ?.uri
            ?.raw,
    attachments = attachments.toImmutableList(),
    origin = origin,
)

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

/** Anything the composer couldn't hold, in the draft or on any of its posts, short of the named blockers. */
private fun Draft.hasUnreadableShape(): Boolean =
    threadgateAllow.orEmpty().any { !it.isKnownReplyRule() } ||
        postgateEmbeddingRules.orEmpty().any { it !is PostgateDisableRule } ||
        posts.any { it.hasUnreadableShape() }

private fun DraftPost.hasUnreadableShape(): Boolean =
    embedRecords.orEmpty().size > 1 ||
        embedExternals.orEmpty().size > 1 ||
        embedGallery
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
): Boolean = !dropOtherDeviceMedia && deviceId != device.id && posts.any { it.hasMedia() }

/** The image files this device wrote for the draft, across all its posts. Empty for a draft another device saved. */
internal fun Draft.ourImageNames(device: DeviceIdentity): Set<String> = if (deviceId == device.id) posts.flatMap { it.imageRefs() }.map { it.localRef.path }.toSet() else emptySet()

private fun DraftEmbedImage.toAttachmentOrNull(resolveImage: (String) -> Uri?): ComposerAttachment? {
    val name = localRef.path
    val mimeType = DRAFT_IMAGE_TYPES[name.substringAfterLast('.', "").lowercase(Locale.ROOT)] ?: return null
    val uri = resolveImage(name) ?: return null
    return ComposerAttachment(uri = uri, mimeType = mimeType, alt = alt.orEmpty())
}

private fun parseInstantOrNull(raw: String): Instant? =
    try {
        Instant.parse(raw)
    } catch (e: IllegalArgumentException) {
        null
    }

/**
 * The draft to send for [this] content. An update starts each post from
 * [base]'s post at that post's origin, the server's copy, and replaces only
 * what the composer owns: text, the quote, the link and this device's images.
 * Everything else on that base post (`topic`, other fields) goes back as it
 * came, and moves with the post when it was reordered. A post with no origin
 * starts empty, as does any post after the first to claim an origin; a base post
 * no post points at is dropped. The languages and the
 * reply and quote rules apply to the thread and are written once.
 *
 * Media another device saved is kept, with that device's id and name, unless
 * [dropOtherDeviceMedia] is set. The draft is stamped with [device] when it is
 * new or when it now carries this device's images.
 *
 * @param imageRefs One list per post, in post order; a post with no entry has none.
 */
internal fun DraftContent.toWireDraft(
    base: Draft?,
    device: DeviceIdentity,
    imageRefs: List<List<DraftEmbedImage>>,
    dropOtherDeviceMedia: Boolean,
): Draft {
    val keepOtherDeviceMedia = base != null && base.keepsOtherDeviceMedia(device, dropOtherDeviceMedia)
    // Each base post is built on at most once: a second post claiming the same
    // origin would copy its topic and another device's media again. The first
    // claimant inherits; the rest start empty, like a post added since.
    val claimed = mutableSetOf<Int>()
    val wirePosts =
        posts.mapIndexed { index, content ->
            val basePost = content.origin?.takeIf { claimed.add(it) }?.let { base?.posts?.getOrNull(it) }
            val refs = imageRefs.getOrElse(index) { emptyList() }
            (basePost ?: DraftPost(text = content.text)).copy(
                text = content.text,
                embedRecords = content.quote?.let { listOf(DraftEmbedRecord(it)) },
                embedExternals = content.linkUri?.let { listOf(DraftEmbedExternal(WireUri(it))) },
                embedImages = if (keepOtherDeviceMedia) basePost?.embedImages else refs.takeIf { it.size in 1..MAX_IMAGES_EMBED },
                embedGallery =
                    if (keepOtherDeviceMedia) {
                        basePost?.embedGallery
                    } else {
                        refs.takeIf { it.size > MAX_IMAGES_EMBED }?.let { DraftEmbedGallery(it) }
                    },
                embedVideos = if (keepOtherDeviceMedia) basePost?.embedVideos else null,
            )
        }
    val stampOurs = !keepOtherDeviceMedia && (base == null || imageRefs.any { it.isNotEmpty() })
    return (base ?: Draft(posts = emptyList())).copy(
        deviceId = if (stampOurs) device.id else base?.deviceId,
        deviceName = if (stampOurs) device.name else base?.deviceName,
        langs = langs?.takeIf { it.isNotEmpty() }?.take(MAX_DRAFT_LANGS)?.map(::Language),
        threadgateAllow = audience.reply.toThreadgateAllow(),
        postgateEmbeddingRules = if (audience.allowQuotes) null else listOf<DraftPostgateEmbeddingRulesUnion>(PostgateDisableRule()),
        posts = wirePosts,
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
