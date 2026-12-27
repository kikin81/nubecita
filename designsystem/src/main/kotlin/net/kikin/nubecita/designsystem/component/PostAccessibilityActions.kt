package net.kikin.nubecita.designsystem.component

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.R

/**
 * Offers a post's reply, repost, quote, like and share as custom accessibility actions on
 * the card itself, so a screen reader or assistant can act on the post without going through
 * its action row. Goes on the card's own clickable.
 *
 * Compose builds the list when the card attaches, whether or not a screen reader is on, so
 * keep it to label lookups. The modifier is remembered so that an unchanged post doesn't
 * build it again. A card with no callbacks ([PostCallbacks.None]) offers nothing.
 */
@Composable
internal fun Modifier.postAccessibilityActions(
    post: PostUi,
    callbacks: PostCallbacks,
): Modifier {
    if (callbacks === PostCallbacks.None) return this
    val resources = LocalResources.current
    val actions =
        remember(post, callbacks, resources) {
            Modifier.semantics { customActions = postCustomActions(post, callbacks, resources) }
        }
    return this then actions
}

/** The same rules as the action row: no reply or quote where the post's author limits them. */
private fun postCustomActions(
    post: PostUi,
    callbacks: PostCallbacks,
    resources: Resources,
): List<CustomAccessibilityAction> {
    fun action(
        labelRes: Int,
        run: (PostUi) -> Unit,
    ) = CustomAccessibilityAction(resources.getString(labelRes)) {
        run(post)
        true
    }
    val viewer = post.viewer
    return buildList {
        if (viewer.canViewerReply) add(action(R.string.postcard_action_reply, callbacks.onReply))
        add(
            action(
                if (viewer.isRepostedByViewer) R.string.postcard_action_undo_repost else R.string.postcard_action_repost,
                callbacks.onRepost,
            ),
        )
        callbacks.onQuote?.takeIf { viewer.canViewerQuote }?.let { add(action(R.string.postcard_action_quote, it)) }
        add(
            action(
                if (viewer.isLikedByViewer) R.string.postcard_action_unlike else R.string.postcard_action_like,
                callbacks.onLike,
            ),
        )
        add(action(R.string.postcard_action_share, callbacks.onShare))
    }
}
