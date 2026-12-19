package net.kikin.nubecita.core.posting

import io.github.kikin81.atproto.com.atproto.repo.StrongRef

/**
 * What one post of a thread says: its text and the media it carries. Mirrors the
 * per-post arguments of [PostingRepository.createPost].
 *
 * @property attachments Up to 4 images (a gallery above that), in embed order.
 * @property quote The quoted post, or `null`.
 * @property external A resolved link card, or `null`. Dropped when [attachments]
 *   are present, as for a single post.
 * @property video An uploaded video, or `null`. Outranks every other media.
 */
data class ThreadPostContent(
    val text: String,
    val attachments: List<ComposerAttachment> = emptyList(),
    val quote: StrongRef? = null,
    val external: LinkPreview? = null,
    val video: ComposerVideoEmbed? = null,
)

/**
 * A thread to publish: [posts] written together and sent as one self-reply chain.
 *
 * [rkeys] holds one record key per post, chosen by the caller from
 * [PostingRepository.newRkeys] **before** the first publish attempt and reused for
 * every retry, so a retry of a batch the server already took cannot create a second
 * copy: the server refuses a record key that exists.
 *
 * @property replyTo The post the thread replies to, or `null` to start a new thread.
 * @property langs BCP-47 tags written on every post; `null` derives them once from
 *   the device locale, as [PostingRepository.createPost] does.
 * @property audience Who may reply to and quote the thread. Top-level threads only.
 */
data class ThreadSubmission(
    val posts: List<ThreadPostContent>,
    val rkeys: List<String>,
    val replyTo: ReplyRefs? = null,
    val langs: List<String>? = null,
    val audience: PostAudience = PostAudience.DEFAULT,
) {
    init {
        require(posts.isNotEmpty()) { "a thread needs at least one post" }
        require(posts.size == rkeys.size) { "need one rkey per post: ${posts.size} posts, ${rkeys.size} rkeys" }
        require(posts.size <= PostingRepository.MAX_THREAD_POSTS) {
            "a thread holds at most ${PostingRepository.MAX_THREAD_POSTS} posts, got ${posts.size}"
        }
        // TIDs are fixed-width and base32-sortable, so string order is creation order.
        require(rkeys.zipWithNext().all { (earlier, later) -> earlier < later }) { "rkeys must be strictly increasing" }
    }
}
