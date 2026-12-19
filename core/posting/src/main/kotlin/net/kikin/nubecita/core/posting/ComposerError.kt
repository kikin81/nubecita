package net.kikin.nubecita.core.posting

/**
 * Typed failure modes surfaced by [PostingRepository.createPost]. Each
 * variant carries enough context for the consumer (the composer
 * `ViewModel`) to map directly to a `ComposerSubmitStatus.Error(cause)`
 * state without re-classifying generic exceptions.
 *
 * Inherits [Throwable] so failures can travel through `kotlin.Result`
 * (the codebase's standard error channel — see [PostThreadRepository]
 * for the same pattern). Consumers unwrap with `result.exceptionOrNull()
 * as? ComposerError` and `when`-match exhaustively.
 */
sealed class ComposerError(
    message: String?,
    cause: Throwable? = null,
) : Throwable(message, cause) {
    /**
     * Network or transport failure — couldn't reach the PDS at all.
     * Distinct from server-side rejection (which surfaces as
     * [RecordCreationFailed]) so the UI can offer a "retry" affordance
     * without re-validating input.
     */
    data class Network(
        override val cause: Throwable,
    ) : ComposerError("Network failure during post submission", cause)

    /**
     * One of the parallel `uploadBlob` calls failed. The `attachmentIndex`
     * identifies which attachment (caller-side ordering) failed so the
     * UI can highlight it. The whole submit aborts on the first such
     * failure — by design, no partial-record creation. [postIndex] is the
     * post of a thread the attachment belongs to (0 for a single post).
     */
    data class UploadFailed(
        val attachmentIndex: Int,
        override val cause: Throwable,
        val postIndex: Int = 0,
    ) : ComposerError("Image upload failed for attachment #$attachmentIndex of post #$postIndex", cause)

    /**
     * The `app.bsky.feed.post` record creation rejected after blobs
     * uploaded successfully. Typically a server-side validation error
     * (rate-limit, content-policy, malformed record).
     */
    data class RecordCreationFailed(
        override val cause: Throwable,
    ) : ComposerError("Server rejected post-record creation", cause)

    /**
     * Reply mode targeted a parent post that the PDS no longer returns
     * (deleted, blocked, account suspended). Distinct from a generic
     * record-creation failure so the UI can show a "this post is no
     * longer available" message rather than a generic error.
     */
    data object ParentNotFound : ComposerError("Reply parent is no longer available")

    /**
     * The reply target's author restricted who can reply (an
     * `app.bsky.feed.threadgate`) and this viewer isn't allowed. Surfaced
     * defensively at composer launch in case the gate changed after the user
     * tapped reply — the appview's `viewer.replyDisabled` is the source of truth.
     */
    data object ReplyNotAllowed : ComposerError("You can't reply to this post")

    /**
     * The quote target's author restricted who can quote it (an
     * `app.bsky.feed.postgate`) and this viewer isn't allowed. Surfaced
     * defensively at composer launch in case the gate changed after the user
     * chose to quote — the appview's `viewer.embeddingDisabled` is the source of
     * truth.
     */
    data object QuoteNotAllowed : ComposerError("You can't quote this post")

    /**
     * No active session, or the session's tokens couldn't be refreshed.
     * The UI routes this to the sign-in flow; retrying without re-auth
     * is futile.
     */
    data object Unauthorized : ComposerError("No authenticated session for posting")

    /**
     * An edit can't be made: the post is gone, isn't the viewer's, was already
     * edited, its edit window has closed, or the account is too new. Checked
     * when the editor opens and again before saving; [reason] says which.
     */
    data class EditNotAllowed(
        val reason: EditBlockReason,
    ) : ComposerError("This post can't be edited: $reason")

    /**
     * The post changed on the server after the editor opened (an edit from
     * another client), so saving would overwrite it. The edit is not made.
     */
    data object PostChanged : ComposerError("The post changed since editing started")

    /**
     * The edit was saved to the account's repository, but Bluesky's AppView
     * didn't show it in time. It may only be slow, or it may have rejected the
     * edit (the AppView accepts one edit, inside the window, that changes only
     * the text, facets, languages and alt text).
     */
    data object EditNotConfirmed : ComposerError("Bluesky did not confirm the edit in time")
}

/** Why [ComposerError.EditNotAllowed] refused an edit. */
enum class EditBlockReason {
    /** The post no longer exists, or could not be loaded. */
    NotFound,

    /** Someone else's post. */
    NotOwnPost,

    /** The post has already been edited once. */
    AlreadyEdited,

    /** The edit window (five minutes after posting) has closed. */
    WindowClosed,

    /** The account is younger than Bluesky's minimum for editing. */
    AccountTooNew,
}
