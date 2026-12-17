package net.kikin.nubecita.core.posting

import kotlin.time.Instant

/**
 * Edits the viewer's own posts (Bluesky post editing).
 *
 * Bluesky accepts one edit per post, within minutes of posting, from an
 * account at least a week old, changing only the text (and its facets), the
 * languages and image alt text. [load] checks those rules before the editor
 * shows anything; [save] writes the edit, waits for the AppView to serve it,
 * and only then shows it everywhere the post appears.
 *
 * Failures are [ComposerError]s, so the composer maps them like any other
 * submit failure. Implemented in `:core:posts`, like [OutgoingPostStore].
 */
interface PostEditor {
    /**
     * The post at [postUri] as the editor should open it, or
     * [ComposerError.EditNotAllowed] naming why it can't be edited.
     */
    suspend fun load(postUri: String): Result<EditablePost>

    /**
     * Replace [post]'s text with [text] and its languages with [langs] (empty
     * removes them). Succeeds once Bluesky serves the edited version;
     * [ComposerError.EditNotConfirmed] when it doesn't in time, and
     * [ComposerError.PostChanged] when the post changed since [load].
     */
    suspend fun save(
        post: EditablePost,
        text: String,
        langs: List<String>,
    ): Result<Unit>
}

/**
 * A post the viewer may edit, as the editor opens it.
 *
 * [text] is the post's text with shortened link labels expanded back to their
 * full URL, so the facets re-extracted on save still link where they did.
 * [cid] is the version being edited: saving refuses if the post moved on.
 */
data class EditablePost(
    val uri: String,
    val cid: String,
    val text: String,
    val langs: List<String>,
    val indexedAt: Instant,
    /** The post carries media, a link card or a quote, so an empty text is still a post. */
    val hasEmbed: Boolean,
)
