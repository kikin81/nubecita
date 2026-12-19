package net.kikin.nubecita.core.posting

import android.net.Uri
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import net.kikin.nubecita.data.models.PostUi

/**
 * Everything [PostingRepository.createPost] needs to submit one post, captured
 * when the composer hands the post to [OutgoingPostStore]. Kept on the
 * [OutgoingPost] so a failed send can be retried without reopening the composer.
 *
 * @property replyToUri The parent post's AT URI when this is a reply, for
 *   surfaces that place the reply under its parent. Matches [replyTo]'s parent.
 * @property ownedCopyUris App-owned copies of shared or pasted media
 *   ([SharedMediaStore]) referenced by [attachments]. The store deletes them once
 *   the post is sent or discarded; the composer no longer owns them after handoff.
 * @property draftId The saved draft this post was opened from, if any. The store
 *   deletes that draft once the post is sent, and leaves it alone if the send
 *   fails: until then the draft is the only other copy of the post.
 */
data class PostDraft(
    val text: String,
    val attachments: List<ComposerAttachment>,
    val replyTo: ReplyRefs?,
    val replyToUri: String?,
    val langs: List<String>? = null,
    val audience: PostAudience = PostAudience.DEFAULT,
    val quote: StrongRef? = null,
    val external: LinkPreview? = null,
    val video: ComposerVideoEmbed? = null,
    val ownedCopyUris: List<Uri> = emptyList(),
    val draftId: String? = null,
)

/**
 * A thread the composer hands to [OutgoingPostStore.submitThread]: [posts] written
 * together and published as one reply chain. Every field but [posts] applies to the
 * thread as a whole; [PostDraft] is what each entry of the thread keeps.
 *
 * @property posts The posts in order; at least one, at most
 *   [PostingRepository.MAX_THREAD_POSTS].
 * @property replyTo The post the first post replies to, or `null` for a new thread.
 * @property replyToUri The AT URI of that post, for surfaces that place the thread
 *   under it. Matches [replyTo]'s parent.
 * @property ownedCopyUris App-owned copies of shared or pasted media referenced by
 *   the posts' attachments; deleted once the thread is sent or discarded.
 * @property draftId The saved draft the thread was opened from, deleted once the
 *   thread is sent and left alone if the send fails.
 */
data class ThreadDraft(
    val posts: List<ThreadPostContent>,
    val replyTo: ReplyRefs? = null,
    val replyToUri: String? = null,
    val langs: List<String>? = null,
    val audience: PostAudience = PostAudience.DEFAULT,
    val ownedCopyUris: List<Uri> = emptyList(),
    val draftId: String? = null,
)

/**
 * One post the signed-in user submitted from this process, from the moment the
 * composer hands it off until it's discarded or the process dies.
 *
 * @property localId Stable client-side id, assigned at submit. Survives retries
 *   and the transition to [OutgoingPostStatus.Sent], so list keys don't change.
 * @property draft What was submitted for this entry. For entries after the first
 *   `replyTo` is `null` although the entry is a reply: the chain lives in
 *   `replyToUri` (the previous entry's `post.id`) and in the thread's submission.
 * @property post What to render. A local projection of [draft] while sending;
 *   once sent, its `id` is the real AT URI, and it's replaced by the server's
 *   copy as soon as the AppView returns it.
 * @property threadId Shared by every entry of one submitted thread; a single post
 *   is a thread of one. All entries of a thread change [status] together.
 * @property threadIndex This entry's position in its thread, from 0. Entry `i + 1`
 *   replies to entry `i`: its [draft]'s `replyToUri` is entry `i`'s `post.id`.
 * @property threadSize How many entries the thread has.
 */
data class OutgoingPost(
    val localId: String,
    val draft: PostDraft,
    val post: PostUi,
    val status: OutgoingPostStatus,
    val threadId: String,
    val threadIndex: Int,
    val threadSize: Int,
) {
    val replyToUri: String? get() = draft.replyToUri
}

sealed interface OutgoingPostStatus {
    data object Sending : OutgoingPostStatus

    /** The record exists on the PDS at [uri]. */
    data class Sent(
        val uri: String,
    ) : OutgoingPostStatus

    data class Failed(
        val error: ComposerError,
    ) : OutgoingPostStatus
}

/** The ids of the threads that failed to send. A thread appears once, however many entries it has. */
fun List<OutgoingPost>.failedThreadIds(): Set<String> = filter { it.status is OutgoingPostStatus.Failed }.mapTo(LinkedHashSet()) { it.threadId }
