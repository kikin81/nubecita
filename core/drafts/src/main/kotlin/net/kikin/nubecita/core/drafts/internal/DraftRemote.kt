package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftView

internal data class DraftRemotePage(
    val drafts: List<DraftView>,
    val cursor: String?,
)

/**
 * The four `app.bsky.draft.*` calls and nothing else. The only part of the
 * module that differs by flavor: production talks to the server, bench keeps
 * drafts in memory. Methods throw; [DefaultDraftRepository] turns failures
 * into results.
 */
internal interface DraftRemote {
    suspend fun list(
        cursor: String?,
        limit: Int,
    ): DraftRemotePage

    /** Returns the new draft's id. */
    suspend fun create(draft: Draft): String

    /** The server ignores an [id] that doesn't exist and still answers success. */
    suspend fun update(
        id: String,
        draft: Draft,
    )

    suspend fun delete(id: String)
}
