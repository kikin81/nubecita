package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.CreateDraftRequest
import io.github.kikin81.atproto.app.bsky.draft.DeleteDraftRequest
import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftService
import io.github.kikin81.atproto.app.bsky.draft.DraftWithId
import io.github.kikin81.atproto.app.bsky.draft.GetDraftsRequest
import io.github.kikin81.atproto.app.bsky.draft.UpdateDraftRequest
import io.github.kikin81.atproto.runtime.Tid
import net.kikin.nubecita.core.auth.XrpcClientProvider
import javax.inject.Inject

/**
 * [DraftRemote] over `app.bsky.draft.*`. Builds a [DraftService] from the
 * per-session client on each call, like the other repositories.
 */
internal class XrpcDraftRemote
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
    ) : DraftRemote {
        override suspend fun list(
            cursor: String?,
            limit: Int,
        ): DraftRemotePage {
            val response = service().getDrafts(GetDraftsRequest(cursor = cursor, limit = limit.toLong()))
            return DraftRemotePage(drafts = response.drafts, cursor = response.cursor)
        }

        override suspend fun create(draft: Draft): String = service().createDraft(CreateDraftRequest(draft = draft)).id.raw

        override suspend fun update(
            id: String,
            draft: Draft,
        ) {
            service().updateDraft(UpdateDraftRequest(draft = DraftWithId(draft = draft, id = Tid(id))))
        }

        override suspend fun delete(id: String) {
            service().deleteDraft(DeleteDraftRequest(id = Tid(id)))
        }

        private suspend fun service() = DraftService(xrpcClientProvider.authenticated())
    }
