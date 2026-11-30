package net.kikin.nubecita.core.drafts

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList

/**
 * Drafts stored on the signed-in Bluesky account (`app.bsky.draft.*`).
 *
 * Every [Result.failure] carries a [DraftError]. Cancellation is rethrown.
 */
interface DraftRepository {
    /** One page of drafts, in the order the server returns them. */
    suspend fun getDrafts(cursor: String? = null): Result<DraftsPage>

    /**
     * Creates a draft when [draftId] is `null`, otherwise updates that draft.
     * Returns the id [content] now lives under: the server silently ignores an
     * update to a draft that no longer exists, so an update is confirmed and,
     * when the draft is gone, saved as a new one with a new id.
     *
     * @param dropOtherDeviceMedia Remove images and video another device saved
     *   with this draft. They are otherwise sent back untouched.
     */
    suspend fun save(
        content: DraftContent,
        draftId: String? = null,
        dropOtherDeviceMedia: Boolean = false,
    ): Result<String>

    /** Deletes the draft and any images this device saved for it. */
    suspend fun delete(draftId: String): Result<Unit>

    companion object {
        /** The lexicon's limit on a draft post's text. */
        const val MAX_GRAPHEMES = 1000

        /** `getDrafts` page size; the lexicon's maximum. */
        const val PAGE_SIZE = 100
    }
}

@Immutable
data class DraftsPage(
    val drafts: ImmutableList<SavedDraft>,
    val cursor: String?,
)

sealed class DraftError(
    cause: Throwable? = null,
) : Exception(cause) {
    /** The account has as many drafts as Bluesky allows. */
    data object LimitReached : DraftError() {
        private fun readResolve(): Any = LimitReached
    }

    /** The text is over [DraftRepository.MAX_GRAPHEMES]. Nothing was sent. */
    data object TooLong : DraftError() {
        private fun readResolve(): Any = TooLong
    }

    /** Anything else: no connection, a server error, an image that couldn't be read. */
    data class Failed(
        override val cause: Throwable?,
    ) : DraftError(cause)
}
