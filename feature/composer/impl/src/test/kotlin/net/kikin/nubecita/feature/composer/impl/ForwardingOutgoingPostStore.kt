package net.kikin.nubecita.feature.composer.impl

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ThreadDraft
import net.kikin.nubecita.core.posting.ThreadPostContent

/**
 * Records each [ThreadDraft] the composer hands off and forwards each of its posts
 * to [postingRepository] straight away, so tests can keep asserting the exact
 * `createPost` arguments (langs, audience, quote, external, reply refs) the thread
 * produces. [Dispatchers.Unconfined] runs the forward eagerly, before [submitThread]
 * returns. A one-post [submit] is recorded as the one-post thread it stands for.
 */
internal class ForwardingOutgoingPostStore(
    private val postingRepository: PostingRepository,
) : OutgoingPostStore {
    val threads = mutableListOf<ThreadDraft>()

    override val posts: StateFlow<ImmutableList<OutgoingPost>> = MutableStateFlow(persistentListOf())

    override fun submit(draft: PostDraft): String =
        submitThread(
            ThreadDraft(
                posts = listOf(ThreadPostContent(draft.text, draft.attachments, draft.quote, draft.external, draft.video)),
                replyTo = draft.replyTo,
                replyToUri = draft.replyToUri,
                langs = draft.langs,
                audience = draft.audience,
                ownedCopyUris = draft.ownedCopyUris,
                draftId = draft.draftId,
            ),
        )

    override fun submitThread(thread: ThreadDraft): String {
        threads += thread
        CoroutineScope(Dispatchers.Unconfined).launch {
            thread.posts.forEachIndexed { index, post ->
                postingRepository.createPost(
                    text = post.text,
                    attachments = post.attachments,
                    replyTo = thread.replyTo.takeIf { index == 0 },
                    langs = thread.langs,
                    audience = thread.audience,
                    quote = post.quote,
                    external = post.external,
                    video = post.video,
                )
            }
        }
        return "local-${threads.size}"
    }

    override fun retry(localId: String) = Unit

    override fun discard(localId: String) = Unit
}
