package net.kikin.nubecita.feature.composer.impl.state

import net.kikin.nubecita.core.drafts.DraftMedia

/**
 * Whether Post (or, in edit mode, Save) can go ahead. The one gate both the
 * ViewModel's submit and the screen's Post button read, so the two never
 * disagree.
 *
 * Every post must pass the per-post rules:
 * - it has content (text, images, a GIF, a video or a loaded quote — an
 *   empty-text quote post is valid, the embed is the content);
 * - it is within the grapheme and byte limits;
 * - a gallery (more than 4 images) has alt text on every photo;
 * - a quote is loaded (the embed ref needs the CID) and quotable;
 * - a video has finished uploading (a post must never be created that
 *   silently drops it; Failed stays blocked so Retry is the way forward).
 *
 * And the thread-wide ones:
 * - nothing is in flight and the composer hasn't already posted;
 * - in reply mode the parent is loaded and replyable;
 * - the content didn't come from a draft whose media is on another device
 *   (posting deletes the draft, orphaning images only that device has).
 *
 * An edit is one post and changes only text and languages: it needs text, or
 * an embed already on the post, within the limits.
 *
 * @param textOf The live text of the post with the given id. Text lives in
 *   each post's `TextFieldState`, not on this state (the editor exception).
 */
internal fun ComposerState.canPost(textOf: (postId: String) -> CharSequence): Boolean {
    if (submitStatus.isBusy || submitStatus is ComposerSubmitStatus.Success) return false
    if (isEditing) {
        val post = (editLoad as? EditLoadStatus.Ready)?.post ?: return false
        return (textOf(activePost.id).isNotBlank() || post.hasEmbed) && !activePost.isOverLimit
    }
    if (draftMedia is DraftMedia.OnOtherDevice) return false
    val parentLoad = replyParentLoad
    if (replyToUri != null && parentLoad !is ParentLoadStatus.Loaded) return false
    if (parentLoad is ParentLoadStatus.Loaded && !parentLoad.post.canViewerReply) return false
    return posts.all { it.canPost(textOf(it.id)) }
}

/** The per-post rules of [canPost]. */
private fun ComposerPostState.canPost(text: CharSequence): Boolean {
    if (!hasContent(text)) return false
    if (isOverLimit) return false
    if (isGalleryMissingAlt) return false
    video?.let { if (!it.isReady) return false }
    val quoteLoad = quotePostLoad
    if (quotePostUri != null && quoteLoad !is QuoteLoadStatus.Loaded) return false
    if (quoteLoad is QuoteLoadStatus.Loaded && !quoteLoad.post.canViewerQuote) return false
    return true
}
