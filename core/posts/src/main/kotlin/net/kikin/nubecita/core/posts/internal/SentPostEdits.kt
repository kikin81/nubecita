package net.kikin.nubecita.core.posts.internal

import net.kikin.nubecita.data.models.PostUi

/**
 * Where [DefaultPostEditor] hands a confirmed edit for the posts sent from this
 * process.
 *
 * A screen renders a post it just sent from the outgoing store until its own
 * load includes it, and those copies are not merged with the interaction
 * cache, so the cache's edit overlay never reaches them. Implemented by
 * [DefaultOutgoingPostStore]; internal so the store's public interface, and
 * every screen's fake of it, stay as they are.
 */
internal fun interface SentPostEdits {
    /** Show [post], the AppView's edited version, in place of the sent copy with the same id. */
    fun onPostEdited(post: PostUi)
}
