package net.kikin.nubecita.feature.composer.impl.state

import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.EditablePost

/**
 * Edit mode's load lifecycle: the post being edited is fetched and checked
 * against Bluesky's edit rules before the text field holds anything.
 * `null` on [ComposerState.editLoad] outside edit mode.
 */
internal sealed interface EditLoadStatus {
    data object Loading : EditLoadStatus

    /** The post can be edited; [post] is what the editor opened with. */
    data class Ready(
        val post: EditablePost,
    ) : EditLoadStatus

    /** The post can't be edited, for [reason]. Terminal: the editor only offers to close. */
    data class Unavailable(
        val reason: EditBlockReason,
    ) : EditLoadStatus
}
