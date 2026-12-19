package net.kikin.nubecita.core.posts.internal

import android.net.Uri
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.posting.ThreadDraft
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.posting.ThreadSubmission
import net.kikin.nubecita.core.postinteractions.PostDeletionListener
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import timber.log.Timber
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock

// @Singleton on the class, not only on the OutgoingPostStore binding: the
// deletion-listener set binds this type directly, and without it that set would
// hold a second, empty store.
@Singleton
internal class DefaultOutgoingPostStore
    @Inject
    constructor(
        private val postingRepository: PostingRepository,
        private val postRepository: PostRepository,
        private val currentAccountRepository: CurrentAccountRepository,
        private val sharedMediaStore: SharedMediaStore,
        private val postInteractionsCache: PostInteractionsCache,
        private val draftRepository: DraftRepository,
        @param:ApplicationScope private val scope: CoroutineScope,
        private val clock: Clock,
    ) : OutgoingPostStore,
        PostDeletionListener,
        SentPostEdits {
        private val _posts = MutableStateFlow<ImmutableList<OutgoingPost>>(persistentListOf())
        override val posts: StateFlow<ImmutableList<OutgoingPost>> = _posts.asStateFlow()

        // What a thread needs after submit: its content, the submission with the
        // rkeys fixed at submit so every retry sends the same ones, and the local
        // ids of its entries in post order. Immutable, so the map needs no lock.
        private class ThreadRecord(
            val threadId: String,
            val thread: ThreadDraft,
            val submission: ThreadSubmission,
            val localIds: List<String>,
        )

        private val threads = ConcurrentHashMap<String, ThreadRecord>()

        override fun submit(draft: PostDraft): String =
            start(
                ThreadDraft(
                    posts = listOf(ThreadPostContent(draft.text, draft.attachments, draft.quote, draft.external, draft.video)),
                    replyTo = draft.replyTo,
                    replyToUri = draft.replyToUri,
                    langs = draft.langs,
                    audience = draft.audience,
                    ownedCopyUris = draft.ownedCopyUris,
                    draftId = draft.draftId,
                ),
            ).localIds
                .first()

        override fun submitThread(thread: ThreadDraft): String = start(thread).threadId

        private fun start(thread: ThreadDraft): ThreadRecord {
            val submission =
                ThreadSubmission(
                    posts = thread.posts,
                    rkeys = postingRepository.newRkeys(thread.posts.size),
                    replyTo = thread.replyTo,
                    langs = thread.langs,
                    audience = thread.audience,
                )
            val threadId = UUID.randomUUID().toString()
            val author = currentAuthor()
            val localIds = thread.posts.map { UUID.randomUUID().toString() }
            val entries =
                thread.posts.mapIndexed { index, content ->
                    val draft = thread.draftOf(index, content, parentUri = if (index == 0) thread.replyToUri else "$LOCAL_ID_PREFIX${localIds[index - 1]}")
                    OutgoingPost(
                        localId = localIds[index],
                        draft = draft,
                        post = draft.toLocalPost(localIds[index], author),
                        status = OutgoingPostStatus.Sending,
                        threadId = threadId,
                        threadIndex = index,
                        threadSize = thread.posts.size,
                    )
                }
            val record = ThreadRecord(threadId, thread, submission, localIds)
            // The record first: an entry must never be visible without it, or its
            // thread could be retried or discarded with nothing to send.
            threads[threadId] = record
            _posts.update { (entries + it).toImmutableList() }
            // Count the reply on its parent everywhere right away; undone if the
            // user discards it after a failed send. Once per thread: only its
            // first post replies to the thread's target.
            thread.replyToUri?.let(postInteractionsCache::noteReplySent)
            send(threadId, isRetry = false)
            return record
        }

        override fun retry(localId: String) {
            val threadId = find(localId)?.threadId ?: return
            // One atomic step flips Failed to Sending and tells us whether this call
            // did it, so two retries (or a retry racing a send) send the thread once.
            val before =
                _posts.getAndUpdate { list ->
                    list.map { if (it.threadId == threadId && it.status is OutgoingPostStatus.Failed) it.copy(status = OutgoingPostStatus.Sending) else it }.toImmutableList()
                }
            if (before.none { it.threadId == threadId && it.status is OutgoingPostStatus.Failed }) return
            send(threadId, isRetry = true)
        }

        override fun discard(localId: String) {
            val threadId = find(localId)?.threadId ?: return
            // Only a failed thread goes; one that is sending or sent is left alone.
            val before =
                _posts.getAndUpdate { list ->
                    if (list.any { it.threadId == threadId && it.status is OutgoingPostStatus.Failed }) {
                        list.filterNot { it.threadId == threadId }.toImmutableList()
                    } else {
                        list
                    }
                }
            if (before.none { it.threadId == threadId && it.status is OutgoingPostStatus.Failed }) return
            val thread = threads.remove(threadId)?.thread ?: return
            thread.replyToUri?.let(postInteractionsCache::noteReplyDiscarded)
            deleteOwnedCopies(thread.ownedCopyUris)
        }

        /**
         * Forgets a sent post that has since been deleted.
         *
         * Surfaces hide a sent entry only while their loaded list holds the same
         * URI, so deleting the real row is exactly what would put this copy back
         * on screen. It also stops counting on its parent, for the same reason a
         * discarded reply does.
         */
        override suspend fun onPostDeleted(postUri: String) {
            val before = _posts.getAndUpdate { list -> list.filterNot { it.post.id == postUri }.toImmutableList() }
            // Only a thread's first post counted on the thread's reply target; the
            // others reply to a post of the same thread.
            before
                .firstOrNull { it.post.id == postUri && it.threadIndex == 0 }
                ?.replyToUri
                ?.let(postInteractionsCache::noteReplyDiscarded)
            // The record goes only when this deletion took the thread's last entry.
            val deleted = before.firstOrNull { it.post.id == postUri } ?: return
            if (before.none { it.threadId == deleted.threadId && it.post.id != postUri }) threads.remove(deleted.threadId)
        }

        /**
         * Shows the edited version of a sent post. The entry keeps its local id
         * and status, so list keys don't change; a post the store doesn't hold
         * is left alone.
         */
        override fun onPostEdited(post: PostUi) {
            _posts.update { list ->
                list.map { if (it.post.id == post.id) it.copy(post = post) else it }.toImmutableList()
            }
        }

        private fun send(
            threadId: String,
            isRetry: Boolean,
        ) {
            val record = threads[threadId]
            if (record == null) {
                // Nothing to send with: fail the thread so the user can discard it
                // instead of leaving it Sending for good.
                markFailed(threadId, IllegalStateException("no record for outgoing thread $threadId"))
                return
            }
            scope.launch {
                // A publish whose answer was lost may have landed. A retry asks
                // first, and a failed lookup leaves the thread Failed with nothing
                // sent: sending blind could write it twice.
                val result =
                    if (isRetry) {
                        postingRepository.confirmPublished(record.submission).fold(
                            onSuccess = { landed -> landed?.let { Result.success(it) } ?: postingRepository.publishThread(record.submission) },
                            onFailure = { Result.failure(it) },
                        )
                    } else {
                        postingRepository.publishThread(record.submission)
                    }
                result.fold(
                    onSuccess = { uris ->
                        if (uris.size == record.localIds.size) {
                            markSent(threadId, record, uris.map { it.raw })
                        } else {
                            markFailed(threadId, IllegalStateException("expected ${record.localIds.size} uris, got ${uris.size}"))
                        }
                    },
                    onFailure = { markFailed(threadId, it) },
                )
            }
        }

        private fun markFailed(
            threadId: String,
            throwable: Throwable,
        ) {
            Timber.tag(TAG).w(throwable, "Sending an outgoing thread failed")
            val error = throwable as? ComposerError ?: ComposerError.RecordCreationFailed(throwable)
            replaceThread(threadId) { it.copy(status = OutgoingPostStatus.Failed(error)) }
        }

        private fun markSent(
            threadId: String,
            record: ThreadRecord,
            uris: List<String>,
        ) {
            replaceThread(threadId) { entry ->
                val uri = uris[entry.threadIndex]
                entry.copy(
                    // Entry i + 1 now replies to the real URI of entry i.
                    draft = if (entry.threadIndex == 0) entry.draft else entry.draft.copy(replyToUri = uris[entry.threadIndex - 1]),
                    post = entry.post.copy(id = uri),
                    status = OutgoingPostStatus.Sent(uri),
                )
            }
            trimSent()
            deleteOwnedCopies(record.thread.ownedCopyUris)
            deleteSourceDraft(record.thread.draftId)
            record.localIds.forEachIndexed { index, localId -> scope.launch { fetchServerCopy(localId, uris[index]) } }
        }

        /**
         * Swaps the local projection for the AppView's copy (real CID, facets,
         * embeds). The AppView indexes a new record about a second after
         * `createRecord` returns, so the first read can miss.
         */
        private suspend fun fetchServerCopy(
            localId: String,
            uri: String,
        ) {
            for (backoff in SERVER_COPY_BACKOFF_MS) {
                delay(backoff)
                // Only the post we asked for replaces the local copy; anything else
                // would show the wrong post in its place.
                val server = postRepository.getPost(uri).getOrNull()?.takeIf { it.id == uri } ?: continue
                replace(localId) { it.copy(post = server) }
                return
            }
            Timber.tag(TAG).d("Server copy not indexed yet; keeping the local post")
        }

        /**
         * The shared account is fetched at sign-in, so by the time a post is
         * submitted it normally carries the display name and avatar already. If it
         * hasn't loaded yet, the handle-only seed is used and the server copy that
         * replaces the local post shortly after sending carries the real author.
         */
        private fun currentAuthor(): AuthorUi =
            currentAccountRepository.account.value?.toAuthorUi()
                ?: AuthorUi(did = "", handle = "", displayName = "", avatarUrl = null)

        /**
         * Keeps the newest [OutgoingPostStore.MAX_SENT] sent threads, each whole,
         * and forgets exactly the threads it dropped. The dropped ids come from the
         * list the update replaced, outside the update lambda, which may run twice.
         */
        private fun trimSent() {
            val before = _posts.getAndUpdate { it.withoutOldSentThreads() }
            val kept = before.withoutOldSentThreads().mapTo(HashSet()) { it.threadId }
            before
                .map { it.threadId }
                .filterNot { it in kept }
                .toSet()
                .forEach { threads.remove(it) }
        }

        private fun ImmutableList<OutgoingPost>.withoutOldSentThreads(): ImmutableList<OutgoingPost> {
            val sentThreads = LinkedHashSet<String>()
            return filter { entry ->
                if (entry.status !is OutgoingPostStatus.Sent) return@filter true
                sentThreads += entry.threadId
                sentThreads.size <= OutgoingPostStore.MAX_SENT
            }.toImmutableList()
        }

        private fun deleteOwnedCopies(copies: List<Uri>) {
            if (copies.isEmpty()) return
            scope.launch { copies.forEach { sharedMediaStore.delete(it) } }
        }

        /**
         * The thread is on the server, so the draft it was opened from is done.
         * Best effort: a failure leaves a stale draft the user can delete from
         * the list, which is better than reporting a sent thread as failed.
         */
        private fun deleteSourceDraft(draftId: String?) {
            if (draftId == null) return
            scope.launch {
                draftRepository.delete(draftId).onFailure {
                    Timber.tag(TAG).w(it, "Couldn't delete the draft a sent thread came from")
                }
            }
        }

        private fun find(localId: String): OutgoingPost? = _posts.value.firstOrNull { it.localId == localId }

        private fun replace(
            localId: String,
            transform: (OutgoingPost) -> OutgoingPost,
        ) {
            _posts.update { list ->
                list.map { if (it.localId == localId) transform(it) else it }.toImmutableList()
            }
        }

        /** Changes every entry of the thread in one update, so surfaces never see it half moved. */
        private fun replaceThread(
            threadId: String,
            transform: (OutgoingPost) -> OutgoingPost,
        ) {
            _posts.update { list ->
                list.map { if (it.threadId == threadId) transform(it) else it }.toImmutableList()
            }
        }

        private fun ThreadDraft.draftOf(
            index: Int,
            content: ThreadPostContent,
            parentUri: String?,
        ): PostDraft =
            PostDraft(
                text = content.text,
                attachments = content.attachments,
                replyTo = if (index == 0) replyTo else null,
                replyToUri = parentUri,
                langs = langs,
                audience = audience,
                quote = content.quote,
                external = content.external,
                video = content.video,
                // The thread owns these, not any one post: they sit on the first entry.
                ownedCopyUris = if (index == 0) ownedCopyUris else emptyList(),
                draftId = if (index == 0) draftId else null,
            )

        private fun PostDraft.toLocalPost(
            localId: String,
            author: AuthorUi,
        ): PostUi =
            PostUi(
                id = "$LOCAL_ID_PREFIX$localId",
                // Empty until the server copy arrives; marks the post as a local projection.
                cid = "",
                author = author,
                createdAt = clock.now(),
                text = text,
                facets = persistentListOf(),
                embed = localEmbed(),
                stats = PostStatsUi(),
                viewer = ViewerStateUi(isOwnPost = true),
                repostedBy = null,
            )

        /** Images render from their local URIs; other embeds appear once the server copy loads. */
        private fun PostDraft.localEmbed(): EmbedUi =
            if (attachments.isEmpty()) {
                EmbedUi.Empty
            } else {
                EmbedUi.Images(
                    items =
                        attachments
                            .map { ImageUi(fullsizeUrl = it.uri.toString(), thumbUrl = null, altText = it.alt.ifBlank { null }, aspectRatio = null) }
                            .toImmutableList(),
                )
            }

        private companion object {
            const val TAG = "OutgoingPostStore"
            const val LOCAL_ID_PREFIX = "local:"
            val SERVER_COPY_BACKOFF_MS = longArrayOf(500L, 1_000L, 2_000L)
        }
    }

private fun CurrentAccount.toAuthorUi(): AuthorUi = AuthorUi(did = did, handle = handle, displayName = displayName, avatarUrl = avatarUrl)
