package net.kikin.nubecita.data.models

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Bluesky's post-editing rules, as the AppView enforces them.
 *
 * An author may edit a post once, within [POST_EDIT_WINDOW] of the AppView
 * indexing it, from an account at least [POST_EDIT_MIN_ACCOUNT_AGE] old. Only
 * the text (with its facets), the languages and image alt text may change.
 * The AppView keeps accepting an edit for a short grace period past the
 * window, for slow connections and skewed clocks; the UI stops offering it at
 * the window itself.
 */
public val POST_EDIT_WINDOW: Duration = 5.minutes

/** How old an account must be before its posts can be edited. */
public val POST_EDIT_MIN_ACCOUNT_AGE: Duration = 7.days

/**
 * Whether the viewer can start editing this post at [now]: it is their own,
 * it came from the AppView (so it has an [PostUi.indexedAt] and a CID), it
 * was never edited, and the window is still open.
 *
 * The account-age rule is not checked here: the post does not carry it. The
 * editor checks it when it opens.
 */
public fun PostUi.isEditableAt(now: Instant): Boolean {
    val indexed = indexedAt ?: return false
    return viewer.isOwnPost &&
        editedAt == null &&
        cid.isNotBlank() &&
        now < indexed + POST_EDIT_WINDOW
}
