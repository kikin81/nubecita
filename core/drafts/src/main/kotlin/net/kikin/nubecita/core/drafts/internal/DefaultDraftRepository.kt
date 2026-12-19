package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedImage
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedLocalRef
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerDidOrNull
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.text.GraphemeCounter
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.DraftsPage
import net.kikin.nubecita.core.posting.ComposerAttachment
import timber.log.Timber
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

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
 *
 * Images never leave the device: a draft only names files in [imageStore].
 * The order around the server call is what keeps a draft and its files in
 * step. Files are written first, so a draft never names a file that isn't
 * there; they are removed again only when the server certainly doesn't
 * reference them.
 *
 * `@Singleton` sits on the class, not only on the [DraftRepository] binding:
 * the sign-out hook injects this type directly and must clear the same instance.
 */
@Singleton
internal class DefaultDraftRepository
    @Inject
    constructor(
        private val remote: DraftRemote,
        private val deviceIdentity: DraftDeviceIdentity,
        private val imageStore: DraftImageStore,
        private val sessionStateProvider: SessionStateProvider,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : DraftRepository {
        /** The server's copy of each draft, as last listed, created or updated, for [knownFor]. */
        private val known = ConcurrentHashMap<String, Draft>()

        @Volatile
        private var knownFor: String? = null

        /** A listing being read page by page from its start, for the orphan sweep. */
        @Volatile
        private var listing: Listing? = null

        override suspend fun getDrafts(cursor: String?): Result<DraftsPage> =
            draftResult("getDrafts") { did ->
                val device = deviceIdentity.get()
                val listed = listPage(cursor)
                val page = listed.page
                if (listed.endIsProven) {
                    trackListing(did = did, device = device, requested = cursor, page = page)
                } else {
                    // The paging stops here, but the listing may not be whole:
                    // nothing may be swept on the strength of it.
                    listing = null
                }
                DraftsPage(
                    drafts =
                        page.drafts
                            .map { it.toSavedDraft(ourDeviceId = device.id, resolveImage = { name -> imageStore.resolve(did, name) }) }
                            .toImmutableList(),
                    cursor = page.cursor,
                )
            }

        override suspend fun save(
            content: DraftContent,
            draftId: String?,
            dropOtherDeviceMedia: Boolean,
            openedPostCount: Int?,
        ): Result<String> =
            draftResult("save") { did ->
                if (content.posts.any { GraphemeCounter.count(it.text) > DraftRepository.MAX_GRAPHEMES }) throw DraftError.TooLong
                val device = deviceIdentity.get()
                val base = draftId?.let { known[it] ?: find(it) }
                // The copy the save builds on is the one it must agree with: a
                // draft with a different post count was changed elsewhere, and
                // writing posts by origin onto it would mix the two versions.
                if (base != null && openedPostCount != null && base.posts.size != openedPostCount) throw DraftError.ChangedElsewhere
                val written = mutableListOf<String>()
                val refs =
                    if (base != null && base.keepsOtherDeviceMedia(device, dropOtherDeviceMedia)) {
                        emptyList()
                    } else {
                        // Only the draft being updated may name its own files again;
                        // any other stored image (another draft's) is copied, so no
                        // two drafts ever share a file and deleting one can't empty
                        // the other.
                        val reusable = base?.ourImageNames(device).orEmpty()
                        content.posts.map { writeImages(did, it.attachments, reusable, written) }
                    }
                val wire = content.toWireDraft(base = base, device = device, imageRefs = refs, dropOtherDeviceMedia = dropOtherDeviceMedia)

                if (draftId == null || base == null) return@draftResult createOrCleanUp(did, wire, written)

                // Nothing on the server names the new files until this returns.
                orCleanUp(did, written) { remote.update(draftId, wire) }
                // From here the server's draft may name them. A failure below
                // must leave them alone: the update itself may well have landed.
                val confirmed = find(draftId)
                if (confirmed != null) {
                    val dropped = base.ourImageNames(device) - wire.ourImageNames(device)
                    if (dropped.isNotEmpty()) imageStore.delete(did, dropped)
                    draftId
                } else {
                    // The update was swallowed: the draft was deleted or posted
                    // from another app since it was listed.
                    createOrCleanUp(did, wire, written)
                }
            }

        override suspend fun delete(draftId: String): Result<Unit> =
            draftResult("delete") { did ->
                val device = deviceIdentity.get()
                val names = known[draftId]?.ourImageNames(device).orEmpty()
                remote.delete(draftId)
                known.remove(draftId)
                // A draft that was never listed here leaves its files to the sweep.
                if (names.isNotEmpty()) imageStore.delete(did, names)
            }

        /** Drops everything remembered about the listed drafts. Called on sign-out. */
        fun forget() {
            known.clear()
            knownFor = null
            listing = null
        }

        private suspend fun writeImages(
            did: String,
            attachments: List<ComposerAttachment>,
            reusable: Set<String>,
            written: MutableList<String>,
        ): List<DraftEmbedImage> =
            orCleanUp(did, written) {
                attachments.map { attachment ->
                    // An image the draft already owns is referenced again, not copied.
                    val name =
                        imageStore.nameOf(did, attachment.uri)?.takeIf { it in reusable }
                            ?: imageStore.write(did, attachment)?.also { written += it }
                            ?: throw UnreadableDraftImage()
                    DraftEmbedImage(alt = attachment.alt.takeIf { it.isNotBlank() }, localRef = DraftEmbedLocalRef(name))
                }
            }

        private suspend fun createOrCleanUp(
            did: String,
            wire: Draft,
            written: List<String>,
        ): String = orCleanUp(did, written) { remote.create(wire).also { known[it] = wire } }

        /**
         * Runs [block]; if it fails in a way that proves the server holds no
         * draft naming the files this save wrote, removes them.
         *
         * A timeout, a dropped connection or a cancellation proves nothing: the
         * request may have gone out and been applied, and deleting the files
         * then would leave a draft on the account pointing at images that are
         * gone. Those files are left for the sweep, which removes them once a
         * full listing shows nothing references them.
         */
        private suspend fun <T> orCleanUp(
            did: String,
            written: List<String>,
            block: suspend () -> T,
        ): T =
            try {
                block()
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Throwable,
            ) {
                if (written.isNotEmpty() && failure.provesNothingWasSaved()) {
                    withContext(NonCancellable) { imageStore.delete(did, written.toList()) }
                }
                throw failure
            }

        private fun Throwable.provesNothingWasSaved(): Boolean =
            when (this) {
                // The server answered, and the answer was no.
                is XrpcError -> true
                // The request never left the device.
                is UnknownHostException, is ConnectException -> true
                // Raised here before any request: an image that couldn't be read.
                is UnreadableDraftImage -> true
                else -> false
            }

        /**
         * One page, with the server's cursor trusted only as far as it can be.
         * The server hands back a cursor when nothing is left, so a non-null
         * cursor alone doesn't mean there is more. Two answers end the paging,
         * since a caller that pages until the cursor is null would otherwise
         * never stop, but they don't prove the same thing:
         *
         * - An empty page: there is nothing after this cursor. The list is over.
         * - Drafts again under a cursor that hasn't moved: the server is
         *   repeating itself. Asking again is pointless, but there may be drafts
         *   it never showed, so [ListedPage.endIsProven] is false.
         */
        private suspend fun listPage(cursor: String?): ListedPage {
            val page = remote.list(cursor = cursor, limit = DraftRepository.PAGE_SIZE)
            page.drafts.forEach { known[it.id.raw] = it.draft }
            val repeated = page.drafts.isNotEmpty() && page.cursor != null && page.cursor == cursor
            return when {
                repeated -> ListedPage(page.copy(cursor = null), endIsProven = false)
                page.drafts.isEmpty() -> ListedPage(page.copy(cursor = null), endIsProven = true)
                else -> ListedPage(page, endIsProven = true)
            }
        }

        /**
         * @property page The page, with its cursor null when the paging should stop.
         * @property endIsProven False when the paging stopped without the server
         *   showing that the list was over.
         */
        private class ListedPage(
            val page: DraftRemotePage,
            val endIsProven: Boolean,
        )

        /** Reads the list from the start until [id] turns up or the list ends. */
        private suspend fun find(id: String): Draft? {
            var cursor: String? = null
            repeat(MAX_LOOKUP_PAGES) {
                val page = listPage(cursor).page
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

        /**
         * Follows a listing from its first page. Once it has been read to the
         * end under one account, every image this device still owes a draft is
         * known, so the files nothing references can be swept. A listing that
         * starts in the middle, skips a page or crosses an account change
         * proves nothing and sweeps nothing.
         */
        private suspend fun trackListing(
            did: String,
            device: DeviceIdentity,
            requested: String?,
            page: DraftRemotePage,
        ) {
            val names = page.drafts.flatMap { it.draft.ourImageNames(device) }.toSet()
            val previous = listing
            val current =
                when {
                    requested == null -> Listing(did = did, nextCursor = page.cursor, names = names)
                    previous != null && previous.did == did && previous.nextCursor == requested ->
                        previous.copy(nextCursor = page.cursor, names = previous.names + names)
                    else -> null
                }
            if (current != null && current.nextCursor == null) {
                listing = null
                imageStore.sweep(did, current.names)
            } else {
                listing = current
            }
        }

        private suspend fun <T> draftResult(
            action: String,
            block: suspend (did: String) -> T,
        ): Result<T> =
            withContext(dispatcher) {
                runCatchingCancellable {
                    val did = sessionStateProvider.viewerDidOrNull ?: throw IllegalStateException("No signed-in account")
                    // What was listed for one account says nothing about another's drafts.
                    if (knownFor != did) {
                        forget()
                        knownFor = did
                    }
                    block(did)
                }.fold(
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

        /** An attachment couldn't be copied in: gone, too large, or not an image. Raised before any request. */
        private class UnreadableDraftImage : IllegalStateException("An image couldn't be read to save it with the draft")

        private data class Listing(
            val did: String,
            val nextCursor: String?,
            val names: Set<String>,
        )

        private companion object {
            const val TAG = "DraftRepository"
            const val DRAFT_LIMIT_ERROR = "DraftLimitReached"

            // 5,000 drafts at 100 a page: far past any limit the server could
            // enforce, and a bound on a listing that never ends.
            const val MAX_LOOKUP_PAGES = 50
        }
    }
