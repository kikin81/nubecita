package net.kikin.nubecita.feature.composer.impl.internal

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.data.models.toExternalEmbedUri
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.isEditing

/**
 * What saving this composer as a draft would store: the active post's content,
 * as a one-post draft. [text] comes from its text field, which lives outside
 * [ComposerState].
 *
 * The post's `origin` is always 0: a one-post composer only ever updates the
 * draft's first post, and a save with no draft to update ignores it. Keeping
 * it constant also keeps a saved draft equal to what the composer rebuilds
 * from it, which [isUnchangedDraft] relies on.
 * TODO(nubecita-951m.7): the composer saves and opens the whole thread.
 *
 * Two choices keep a reopened draft from losing content it was saved with:
 * - A quote that is still loading has no ref of its own yet. If it is the
 *   quote the draft came with, that draft's ref is used; a quote attached in
 *   this session that hasn't loaded is left out.
 * - A link that came with the draft wins over whatever its preview resolved
 *   to, so the saved URL is never rewritten.
 */
internal fun ComposerState.toDraftContent(text: String): DraftContent {
    val post = activePost
    val loadedQuote = (post.quotePostLoad as? QuoteLoadStatus.Loaded)?.post?.ref
    val restoredQuote =
        loadedDraft
            ?.posts
            ?.firstOrNull()
            ?.quote
            ?.takeIf { it.uri.raw == post.quotePostUri }
    val link =
        post.pickedGif?.toExternalEmbedUri()
            ?: post.restoredLink?.uri
            ?: (post.externalLink as? ExternalLinkStatus.Loaded)?.preview?.uri
            ?: (post.externalLink as? ExternalLinkStatus.Loading)?.url
    return DraftContent(
        posts =
            persistentListOf(
                DraftPostContent(
                    text = text,
                    quote = loadedQuote ?: restoredQuote,
                    linkUri = link,
                    attachments = post.attachments,
                    origin = 0,
                ),
            ),
        langs = selectedLangs,
        audience = audience,
    )
}

/**
 * The composer came from a draft and saving it would change nothing: it holds
 * exactly what the draft holds, no video has been attached, no media is waiting
 * to be removed from it, and it doesn't still name images that are gone from
 * this device.
 */
internal fun ComposerState.isUnchangedDraft(text: String): Boolean =
    loadedDraft != null &&
        // A draft can't hold a video, so one attached since loading doesn't
        // show up in the comparison below. It is still something to lose.
        activePost.video == null &&
        !dropOtherDeviceMedia &&
        (draftMedia as? DraftMedia.OnThisDevice)?.missingCount.let { it == null || it == 0 } &&
        toDraftContent(text) == loadedDraft

/**
 * Whether closing the composer would throw something away that the user put
 * there: text, images, a GIF (picked, or one that came with a draft) or a
 * video. A quote or a link card on its own doesn't count; that rule is older
 * than drafts and unchanged.
 */
internal fun ComposerState.hasContentToLose(text: String): Boolean =
    if (isEditing) {
        // An edit loses only what changed since the post was opened.
        (editLoad as? EditLoadStatus.Ready)?.post?.let { post ->
            text != post.text || (selectedLangs ?: post.langs) != post.langs
        } ?: false
    } else {
        activePost.let { post -> text.isNotBlank() || post.attachments.isNotEmpty() || post.hasGif || post.video != null }
    }
