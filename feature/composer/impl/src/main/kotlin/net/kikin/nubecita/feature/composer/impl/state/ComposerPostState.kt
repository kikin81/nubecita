package net.kikin.nubecita.feature.composer.impl.state

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.data.models.KlipyMediaUi

/**
 * What one post of the composer holds, apart from its text and selection.
 *
 * The text lives in that post's `TextFieldState`, owned by its
 * `ComposerPostEditor` (the editor-surface exception to the MVI baseline, see
 * `ComposerViewModel`). [graphemeCount] and [isOverLimit] are projected here by
 * the editor's snapshot collector so the UI gates read them the usual way.
 *
 * @property id Stable for the composer's lifetime: the list key and the handle
 *   for events about this post.
 * @property graphemeCount Grapheme-cluster count of the post's text — what the
 *   counter renders. NOT `text.length` (UTF-16 code units) and NOT
 *   `text.codePointCount` (codepoints): both miscount emoji ZWJ sequences.
 * @property byteCount UTF-8 byte length of the post's text exactly as it is
 *   sent. The server rejects text over 3,000 bytes even when it is within 300
 *   graphemes (emoji sequences run to 25+ bytes per grapheme), so this is
 *   limited separately. Written with [graphemeCount] in one update.
 * @property isOverLimit `true` iff [graphemeCount] is over the AT Protocol post
 *   limit of 300 or [byteCount] is over 3,000. The collector keeps all three
 *   consistent on every update.
 * @property attachments Up to 10 image attachments (a gallery above 4). Cap
 *   enforced by the editor; the picker also caps via `maxItems`.
 * @property video The single attached video, or null. Mutually exclusive with
 *   [attachments], [pickedGif] and [externalLink] — a post carries one video or
 *   up to ten images, never both.
 * @property externalLink External link-preview card lifecycle;
 *   [ExternalLinkStatus.Idle] when there's no card. Mutually exclusive with
 *   [attachments] (images win); may coexist with a quote. Never blocks submit.
 * @property pickedGif A KLIPY GIF/sticker the user picked, or `null`. It holds
 *   the single external-embed slot: mutually exclusive with [attachments] and it
 *   suppresses the auto-detected [externalLink] card. Posted as an
 *   `app.bsky.embed.external` via `KlipyMediaUi.toExternalEmbedUri`.
 * @property restoredLink A link or GIF that came with a draft, held apart from
 *   its preview so it is saved back exactly as it was, whatever the preview
 *   fetch does. Cleared when the user removes the card or attaches other media.
 * @property quotePostUri The quoted post: from `ComposerRoute.quotePostUri`, a
 *   pasted post link, or a draft. `null` when not quoting.
 * @property quotePostLoad The quoted post's fetch lifecycle. `null` when not
 *   quoting; starts at [QuoteLoadStatus.Loading]. Submit is gated on `Loaded`
 *   (the embed ref needs the CID).
 * @property originIndex This post's index in the draft as it was opened or last
 *   saved, so saving it again builds on the server's copy of that post. `null`
 *   for a post added since, and for every post of a composer with no draft.
 *   No two posts hold the same one.
 */
@Immutable
internal data class ComposerPostState(
    val id: String,
    val graphemeCount: Int = 0,
    val byteCount: Int = 0,
    val isOverLimit: Boolean = false,
    val attachments: ImmutableList<ComposerAttachment> = persistentListOf(),
    val video: ComposerVideo? = null,
    val externalLink: ExternalLinkStatus = ExternalLinkStatus.Idle,
    val pickedGif: KlipyMediaUi? = null,
    val restoredLink: RestoredLink? = null,
    val quotePostUri: String? = null,
    val quotePostLoad: QuoteLoadStatus? = null,
    val originIndex: Int? = null,
) {
    /**
     * True when this is a gallery post (more than 4 images, emitted as
     * `app.bsky.embed.gallery`) and at least one image still has blank alt
     * text. Galleries require a description on every photo; images embeds (≤4)
     * do not. Drives both the submit gate and the "needs alt" hint.
     */
    val isGalleryMissingAlt: Boolean
        get() = attachments.size > GALLERY_ALT_REQUIRED_ABOVE && attachments.any { it.alt.isBlank() }

    /** A GIF holds the embed slot: one picked here, or one that came with a draft. */
    val hasGif: Boolean
        get() = pickedGif != null || restoredLink?.isGif == true

    /**
     * Whether this post, with [text] as its text, says anything: text, images,
     * a GIF, a video or a loaded quote. An empty-text quote post is valid: the
     * embed is the content.
     */
    fun hasContent(text: CharSequence): Boolean =
        text.isNotBlank() ||
            attachments.isNotEmpty() ||
            hasGif ||
            video != null ||
            quotePostLoad is QuoteLoadStatus.Loaded
}

/**
 * The item whose alt text is being edited: the post's image at [index], or the
 * post's video when [index] is `ComposerViewModel.VIDEO_ALT_EDIT_TARGET`.
 */
@Immutable
internal data class AltEditTarget(
    val postId: String,
    val index: Int,
)

/** Above this image count, a post is a gallery and every photo must have alt text. */
internal const val GALLERY_ALT_REQUIRED_ABOVE = 4
