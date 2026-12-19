package net.kikin.nubecita.feature.composer.impl.internal

import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.data.models.toExternalEmbedUri
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.isEditing

/**
 * What saving this composer as a draft would store: every post, in order, with
 * the thread's languages and audience. Each post's text comes from [textOf], as
 * it lives in the post's text field, outside [ComposerState]. A post's video is
 * not part of it: a draft can't hold one.
 *
 * Each post carries its [ComposerPostState.originIndex] as its origin, so a
 * save builds it on the server's copy of that post. An origin is only ever
 * given once: should two posts claim the same one, the first keeps it and the
 * rest are saved as new posts, so no base post is copied twice.
 *
 * Two choices keep a reopened draft from losing content it was saved with:
 * - A quote that is still loading has no ref of its own yet. If it is the
 *   quote the post came with, the loaded draft's ref is used; a quote attached
 *   in this session that hasn't loaded is left out.
 * - A link that came with the draft wins over whatever its preview resolved
 *   to, so the saved URL is never rewritten.
 *
 * @param textOf The live text of the post with the given id.
 */
internal fun ComposerState.toDraftContent(textOf: (postId: String) -> CharSequence): DraftContent {
    val claimed = mutableSetOf<Int>()
    return DraftContent(
        posts =
            posts
                .map { post ->
                    val origin = post.originIndex?.takeIf { claimed.add(it) }
                    post.toDraftPostContent(text = textOf(post.id).toString(), origin = origin, loadedDraft = loadedDraft)
                }.toImmutableList(),
        langs = selectedLangs,
        audience = audience,
    )
}

private fun ComposerPostState.toDraftPostContent(
    text: String,
    origin: Int?,
    loadedDraft: DraftContent?,
): DraftPostContent {
    val loadedQuote = (quotePostLoad as? QuoteLoadStatus.Loaded)?.post?.ref
    val restoredQuote =
        origin
            ?.let { loadedDraft?.posts?.getOrNull(it) }
            ?.quote
            ?.takeIf { it.uri.raw == quotePostUri }
    val link =
        pickedGif?.toExternalEmbedUri()
            ?: restoredLink?.uri
            ?: (externalLink as? ExternalLinkStatus.Loaded)?.preview?.uri
            ?: (externalLink as? ExternalLinkStatus.Loading)?.url
    return DraftPostContent(
        text = text,
        quote = loadedQuote ?: restoredQuote,
        linkUri = link,
        attachments = attachments,
        origin = origin,
    )
}

/**
 * The composer came from a draft and saving it would change nothing: every
 * post holds exactly what the draft holds, in the same order, no video has
 * been attached to any post, no media is waiting to be removed from it, and it
 * doesn't still name images that are gone from this device.
 */
internal fun ComposerState.isUnchangedDraft(textOf: (postId: String) -> CharSequence): Boolean =
    loadedDraft != null &&
        // A draft can't hold a video, so one attached since loading doesn't
        // show up in the comparison below. It is still something to lose.
        posts.none { it.video != null } &&
        !dropOtherDeviceMedia &&
        (draftMedia as? DraftMedia.OnThisDevice)?.missingCount.let { it == null || it == 0 } &&
        toDraftContent(textOf) == loadedDraft

/**
 * Whether closing the composer would throw something away that the user put
 * into any of its posts: text, images, a GIF (picked, or one that came with a
 * draft) or a video. A quote or a link card on its own doesn't count; that
 * rule is older than drafts and unchanged.
 */
internal fun ComposerState.hasContentToLose(textOf: (postId: String) -> CharSequence): Boolean =
    if (isEditing) {
        // An edit is one post, and loses only what changed since it was opened.
        (editLoad as? EditLoadStatus.Ready)?.post?.let { post ->
            textOf(activePost.id).toString() != post.text || (selectedLangs ?: post.langs) != post.langs
        } ?: false
    } else {
        posts.any { post -> textOf(post.id).isNotBlank() || post.attachments.isNotEmpty() || post.hasGif || post.video != null }
    }

/**
 * Whether Save draft is offered: a new post or thread (neither a reply, which a
 * draft can't hold the target of, nor an edit, which a draft can't stand in for)
 * where some post holds something a draft keeps. A video isn't kept, so a video
 * on its own isn't enough.
 */
internal fun ComposerState.canSaveDraft(textOf: (postId: String) -> CharSequence): Boolean =
    replyToUri == null &&
        !isEditing &&
        posts.any { post ->
            textOf(post.id).isNotBlank() ||
                post.attachments.isNotEmpty() ||
                post.hasGif ||
                post.restoredLink != null ||
                post.externalLink != ExternalLinkStatus.Idle ||
                post.quotePostLoad is QuoteLoadStatus.Loaded
        }
