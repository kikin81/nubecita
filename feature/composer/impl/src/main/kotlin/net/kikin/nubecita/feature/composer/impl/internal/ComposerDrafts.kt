package net.kikin.nubecita.feature.composer.impl.internal

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.text.GraphemeCounter
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.feedmapping.isGifExternalUri
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import java.util.UUID

/**
 * The composer's drafts: saving the thread as a draft, opening a draft into
 * the composer, and keeping the composer's link to its draft right when the
 * draft is deleted or changed on another device.
 *
 * Owned by `ComposerViewModel`, which decides when each of these may run (not
 * while posting, not in edit mode) and owns the posts' editors. This class
 * reads and writes the composer's state through [Host] and never touches an
 * editor itself: opening a draft asks the host to replace them.
 *
 * # Origins
 *
 * Each post remembers its [ComposerPostState.originIndex], its index in the
 * draft as it was opened or last saved, so a save builds every post on the
 * server's copy of that post. The origins only ever come from here, and are
 * always distinct: opening gives each post its own index, a post added in the
 * session has none, moves and removals carry them along or drop them, a
 * successful save renumbers them to the new positions, and losing the draft
 * clears them all. [toDraftContent] guarantees the same when it saves.
 */
internal class ComposerDrafts(
    private val repository: DraftRepository,
    private val scope: CoroutineScope,
    private val host: Host,
) {
    /** The composer as the drafts see it. */
    interface Host {
        val state: ComposerState

        fun setState(reduce: ComposerState.() -> ComposerState)

        fun sendEffect(effect: ComposerEffect)

        /** The live text of the post with the given id; empty once it is gone. */
        fun textOf(postId: String): CharSequence

        /**
         * Close every post's editor, then build one per entry of [posts], in
         * order. In one state write the composer's posts become [posts]'
         * states, the first one active, with [thread] applied; then each new
         * editor shows its text and starts its quote and link fetches.
         */
        fun replacePosts(
            posts: List<OpenedPost>,
            thread: ComposerState.() -> ComposerState,
        )
    }

    /** One post of an opened draft: its state and the text its field opens with. */
    data class OpenedPost(
        val state: ComposerPostState,
        val text: String,
    )

    /**
     * Save the thread as a draft: a new one, or an update when it came from a
     * draft. A reply can't be saved (a draft has no reply target). The composer
     * is frozen while the save runs, so what is saved is what was on screen; a
     * failure unfreezes it with everything intact.
     *
     * @param thenOpen Open this draft once the save has succeeded, instead of
     *   closing the composer. Not opened when the save fails. When it is the
     *   draft already open, nothing happens: the composer holds newer content
     *   than that listing, and reopening it would throw that content away.
     */
    fun save(thenOpen: SavedDraft?) {
        val current = host.state
        if (current.replyToUri != null) return
        if (thenOpen != null && thenOpen.id == current.draftId) return
        val content = current.toDraftContent(host::textOf)
        if (!content.hasSomethingToSave()) {
            thenOpen?.let(::open)
            return
        }
        if (content.posts.any { GraphemeCounter.count(it.text) > DraftRepository.MAX_GRAPHEMES }) {
            host.sendEffect(ComposerEffect.ShowDraftError(DraftError.TooLong))
            return
        }
        // The posts in the order they were saved: their new origins.
        val savedIds = current.posts.map { it.id }
        host.setState { copy(submitStatus = ComposerSubmitStatus.SavingDraft) }
        scope.launch {
            repository
                .save(
                    content = content,
                    draftId = current.draftId,
                    dropOtherDeviceMedia = current.dropOtherDeviceMedia,
                    openedPostCount = current.openedDraftPostCount,
                ).onSuccess { id ->
                    val saved = content.withOriginsAtPositions()
                    host.setState {
                        copy(
                            posts = posts.map { it.copy(originIndex = savedIds.indexOf(it.id).takeIf { index -> index >= 0 }) }.toImmutableList(),
                            submitStatus = ComposerSubmitStatus.Idle,
                            draftId = id,
                            loadedDraft = saved,
                            openedDraftPostCount = saved.posts.size,
                            // The save applied the removal, and dropped any
                            // image the draft named that is no longer here.
                            dropOtherDeviceMedia = false,
                            draftMedia = draftMedia.afterSave(content.posts.sumOf { it.attachments.size }),
                        )
                    }
                    // Saved on the way to another draft: stay open and load
                    // it. Otherwise the save was the goodbye.
                    if (thenOpen != null) open(thenOpen) else host.sendEffect(ComposerEffect.DraftSaved)
                }.onFailure { failure ->
                    if (failure == DraftError.ChangedElsewhere) {
                        // Another device changed the draft since it was opened. Leave
                        // its version alone: the next save makes a new draft of this one.
                        host.setState { detachedFromDraft().copy(submitStatus = ComposerSubmitStatus.Idle) }
                    } else {
                        host.setState { copy(submitStatus = ComposerSubmitStatus.Idle) }
                    }
                    host.sendEffect(ComposerEffect.ShowDraftError(failure as? DraftError ?: DraftError.Failed(failure)))
                }
        }
    }

    /**
     * Replace everything the composer holds with [draft]: every current
     * editor is closed, then one is built per post of the draft. The caller
     * has already asked the user about any unsaved content. A draft that
     * can't be opened here, or a reply composer, is left alone. So is the
     * draft already open (or just saved): the composer holds it as it is now,
     * and [draft] is an older listing of it.
     */
    fun open(draft: SavedDraft) {
        if (draft.id == host.state.draftId) return
        if (draft.blocker != null) return
        val content = draft.content ?: return
        if (content.posts.isEmpty()) return
        if (host.state.replyToUri != null) return

        val opened = content.withOriginsAtPositions()
        val posts = opened.posts.mapIndexed { index, post -> post.toOpenedPost(originIndex = index) }
        host.replacePosts(posts) {
            copy(
                selectedLangs = content.langs,
                audience = content.audience,
                submitStatus = ComposerSubmitStatus.Idle,
                draftId = draft.id,
                loadedDraft = opened,
                openedDraftPostCount = opened.posts.size,
                draftMedia = draft.media,
                dropOtherDeviceMedia = false,
            )
        }
    }

    /**
     * The open draft was deleted from the list. Keep the text and anything
     * added in this session, drop the link to the draft and the images that
     * were deleted with it: what's left is simply unsaved.
     */
    fun onDeleted(draftId: String) {
        if (host.state.draftId != draftId) return
        host.setState {
            // The draft's image files were deleted with it. An attachment still
            // pointing at one could be neither saved nor posted, so those go too,
            // from every post; images picked in this session stay.
            val deletedWithDraft =
                loadedDraft
                    ?.posts
                    ?.flatMap { it.attachments }
                    .orEmpty()
                    .toSet()
            copy(
                posts =
                    posts
                        .map { post ->
                            if (post.attachments.none { it in deletedWithDraft }) {
                                post
                            } else {
                                post.copy(attachments = post.attachments.filterNot { it in deletedWithDraft }.toImmutableList())
                            }
                        }.toImmutableList(),
                altEditTarget = null,
            ).detachedFromDraft()
        }
    }

    /**
     * "Remove them": give up the images and video another device saved with
     * this draft. Nothing is sent yet; the next save drops them, and from then
     * on the draft can take this device's media and be posted.
     */
    fun removeOtherDeviceMedia() {
        if (host.state.draftMedia !is DraftMedia.OnOtherDevice) return
        host.setState { copy(draftMedia = DraftMedia.None, dropOtherDeviceMedia = true) }
    }

    /** This state with no draft behind it: no id, nothing loaded, no origins. The posts' content stays. */
    private fun ComposerState.detachedFromDraft(): ComposerState =
        copy(
            posts = posts.map { if (it.originIndex == null) it else it.copy(originIndex = null) }.toImmutableList(),
            draftId = null,
            loadedDraft = null,
            openedDraftPostCount = null,
            draftMedia = DraftMedia.None,
            dropOtherDeviceMedia = false,
        )

    private fun DraftPostContent.toOpenedPost(originIndex: Int): OpenedPost {
        val restoredLink = linkUri?.let { RestoredLink(uri = it, isGif = isGifExternalUri(it)) }
        return OpenedPost(
            state =
                ComposerPostState(
                    id = UUID.randomUUID().toString(),
                    attachments = attachments,
                    quotePostUri = quote?.uri?.raw,
                    restoredLink = restoredLink,
                    originIndex = originIndex,
                ),
            text = text,
        )
    }

    /** This content with each post's origin at its own position, as it is once saved or opened. */
    private fun DraftContent.withOriginsAtPositions(): DraftContent = copy(posts = posts.mapIndexed { index, post -> post.copy(origin = index) }.toImmutableList())

    /** What a draft's media looks like once a save has gone through with [attachmentCount] images. */
    private fun DraftMedia.afterSave(attachmentCount: Int): DraftMedia =
        when (this) {
            // Kept as it was: the save sent the other device's media back untouched.
            is DraftMedia.OnOtherDevice -> this
            DraftMedia.None, is DraftMedia.OnThisDevice ->
                if (attachmentCount > 0) DraftMedia.OnThisDevice(imageCount = attachmentCount, missingCount = 0) else DraftMedia.None
        }

    /** Something a draft can actually hold, in any post; a video alone is not saved. */
    private fun DraftContent.hasSomethingToSave(): Boolean = posts.any { it.text.isNotBlank() || it.attachments.isNotEmpty() || it.quote != null || it.linkUri != null }
}
