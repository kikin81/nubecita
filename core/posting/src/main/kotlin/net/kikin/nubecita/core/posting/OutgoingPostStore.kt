package net.kikin.nubecita.core.posting

import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow

/**
 * App-scoped home for posts the user is sending, so a post can appear in the
 * feed, the profile and its thread the moment the composer closes, instead of
 * after the next refresh.
 *
 * The composer calls [submit] and closes right away; the upload runs in the
 * application scope, so it outlives the composer's ViewModel. Screens read
 * [posts] and show each entry on top of what they loaded from the server,
 * deduped by post URI. In memory only: an entry doesn't survive process death.
 */
interface OutgoingPostStore {
    /** Newest first. */
    val posts: StateFlow<ImmutableList<OutgoingPost>>

    /** Starts sending [draft], a thread of one post, and returns the new entry's [OutgoingPost.localId]. */
    fun submit(draft: PostDraft): String

    /**
     * Starts sending [thread], one entry per post, and returns the thread's id
     * ([OutgoingPost.threadId]). The record keys are chosen here and kept, so
     * every retry sends the same ones.
     */
    fun submitThread(thread: ThreadDraft): String

    /**
     * Re-sends the thread the entry [localId] belongs to, if it
     * [failed][OutgoingPostStatus.Failed]; no-op for any other status. First looks
     * the thread up on the server: one that already landed (its response was lost)
     * becomes Sent without a second write, and one whose lookup fails stays Failed.
     */
    fun retry(localId: String)

    /**
     * Drops the failed thread the entry [localId] belongs to, all of its entries,
     * and deletes its owned media copies. No-op while the thread is sending. Sent
     * entries stay (several screens may still be showing them; each dedupes
     * against its own data), capped at the newest [MAX_SENT] threads.
     */
    fun discard(localId: String)

    companion object {
        const val MAX_SENT = 20
    }
}
