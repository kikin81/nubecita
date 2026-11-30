package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.text.GraphemeCounter
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.DraftsPage
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * The drafts logic, shared by both flavors on top of a [DraftRemote].
 *
 * Two server behaviours shape it:
 * - There is no "get one draft" call, so the wire copy of every draft seen in
 *   a listing is kept in [known]. An update is built from that copy, which is
 *   how content this app can't show survives a save.
 * - `updateDraft` answers success for an id that no longer exists. Every
 *   update is therefore confirmed by reading the list again, and a draft that
 *   turns out to be gone is saved as a new one.
 */
internal class DefaultDraftRepository
    @Inject
    constructor(
        private val remote: DraftRemote,
        private val deviceIdentity: DraftDeviceIdentity,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : DraftRepository {
        /** The server's copy of each draft, as last listed, created or updated. */
        private val known = ConcurrentHashMap<String, Draft>()

        override suspend fun getDrafts(cursor: String?): Result<DraftsPage> =
            draftResult("getDrafts") {
                val device = deviceIdentity.get()
                val page = listPage(cursor)
                DraftsPage(
                    drafts = page.drafts.map { it.toSavedDraft(ourDeviceId = device.id, resolveImage = { null }) }.toImmutableList(),
                    cursor = page.cursor,
                )
            }

        override suspend fun save(
            content: DraftContent,
            draftId: String?,
            dropOtherDeviceMedia: Boolean,
        ): Result<String> =
            draftResult("save") {
                if (GraphemeCounter.count(content.text) > DraftRepository.MAX_GRAPHEMES) throw DraftError.TooLong
                val device = deviceIdentity.get()
                val base = draftId?.let { known[it] ?: find(it) }
                if (draftId == null || base == null) {
                    return@draftResult create(content.toWireDraft(base = null, device = device, imageRefs = emptyList(), dropOtherDeviceMedia = false))
                }
                val wire = content.toWireDraft(base = base, device = device, imageRefs = emptyList(), dropOtherDeviceMedia = dropOtherDeviceMedia)
                remote.update(draftId, wire)
                // The update may have been swallowed: the draft could have been
                // deleted or posted from another app since it was listed.
                if (find(draftId) != null) draftId else create(wire)
            }

        override suspend fun delete(draftId: String): Result<Unit> =
            draftResult("delete") {
                remote.delete(draftId)
                known.remove(draftId)
                Unit
            }

        private suspend fun create(wire: Draft): String = remote.create(wire).also { known[it] = wire }

        private suspend fun listPage(cursor: String?): DraftRemotePage =
            remote.list(cursor = cursor, limit = DraftRepository.PAGE_SIZE).also { page ->
                page.drafts.forEach { known[it.id.raw] = it.draft }
            }

        /** Reads the list from the start until [id] turns up or the list ends. */
        private suspend fun find(id: String): Draft? {
            var cursor: String? = null
            repeat(MAX_LOOKUP_PAGES) {
                val page = listPage(cursor)
                page.drafts.firstOrNull { it.id.raw == id }?.let { return it.draft }
                // A cursor that doesn't advance would loop forever.
                if (page.cursor == null || page.cursor == cursor) {
                    known.remove(id)
                    return null
                }
                cursor = page.cursor
            }
            return null
        }

        private suspend fun <T> draftResult(
            action: String,
            block: suspend () -> T,
        ): Result<T> =
            withContext(dispatcher) {
                runCatchingCancellable { block() }.fold(
                    onSuccess = { Result.success(it) },
                    onFailure = { failure ->
                        val error = failure.toDraftError()
                        if (error is DraftError.Failed) Timber.tag(TAG).w(failure, "%s failed: %s", action, failure.javaClass.name)
                        Result.failure(error)
                    },
                )
            }

        private fun Throwable.toDraftError(): DraftError =
            when {
                this is DraftError -> this
                this is XrpcError && errorName == DRAFT_LIMIT_ERROR -> DraftError.LimitReached
                else -> DraftError.Failed(this)
            }

        private companion object {
            const val TAG = "DraftRepository"
            const val DRAFT_LIMIT_ERROR = "DraftLimitReached"

            // 5,000 drafts at 100 a page: far past any limit the server could
            // enforce, and a bound on a listing that never ends.
            const val MAX_LOOKUP_PAGES = 50
        }
    }
