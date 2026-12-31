package net.kikin.nubecita.feature.chats.impl.ui

import net.kikin.nubecita.core.common.navigation.AppWindowOpener
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.feature.chats.impl.MessageUi
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute

/**
 * Opens the post shared in this message in a new window, so the conversation stays in view. Null
 * without a post, or without an [opener], where a second window isn't offered.
 */
internal fun MessageUi.newWindowActionOrNull(opener: AppWindowOpener?): (() -> Unit)? {
    val post = (embed as? EmbedUi.Record)?.quotedPost ?: return null
    if (opener == null) return null
    return { opener.open(PostDetailRoute(post.uri)) }
}
