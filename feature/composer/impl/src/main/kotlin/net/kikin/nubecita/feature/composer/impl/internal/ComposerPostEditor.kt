package net.kikin.nubecita.feature.composer.impl.internal

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import io.github.kikin81.atproto.runtime.AtUri
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.text.GraphemeCounter
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.videoupload.VideoUploadError
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.KlipyMediaUi
import net.kikin.nubecita.feature.composer.impl.ComposerViewModel
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideoStage
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.PasteRejection
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import net.kikin.nubecita.feature.composer.impl.state.stageProgress
import net.kikin.nubecita.feature.composer.impl.state.withUploadState
import timber.log.Timber

/**
 * One post of the composer: its text field, its media, its link card and its
 * quote, and the jobs that serve them.
 *
 * Owned by `ComposerViewModel`, which holds one editor per post and keeps the
 * thread-wide logic (languages, audience, reply target, drafts, edit mode,
 * submit, typeahead) for itself. The editor never touches thread-wide state: it
 * reads and writes its own [ComposerPostState] through [Host], and asks the
 * host for the two thread-wide facts it needs (edit mode, a submit in flight).
 * A handler whose one state write spans this post and thread-wide fields (video
 * pick, draft load) is split: the ViewModel does the write, the editor the side
 * effects around it.
 *
 * # Text ownership
 *
 * [textFieldState] is this post's canonical text and selection: the screen's
 * text field writes it directly, never through `handleEvent` (the editor-surface
 * exception in CLAUDE.md). [start] launches a `snapshotFlow` collector over it
 * that, on every text or selection change:
 * 1. projects the grapheme count and over-limit flag onto the post's state;
 * 2. reports the active `@`-mention token to [Host.onMentionQuery];
 * 3. runs the paste-a-link scanners (a Bluesky post link becomes a quote, any
 *    other URL a link card).
 *
 * # Lifecycle
 *
 * Every job runs in [scope], a child of the ViewModel's scope. [close] cancels
 * it — the video upload, the link-card and quote fetches, the collector — and
 * deletes the shared or pasted copies the post still owns. After [close] the
 * editor does nothing and owns nothing: a fetch or copy that completes late
 * (one that didn't stop at cancellation) never writes state, edits the text,
 * sends an effect or keeps a copy — a copy that lands after close is deleted.
 *
 * @param initialText The text the field opens with.
 * @param scope A child of `viewModelScope`; [close] cancels it.
 */
internal class ComposerPostEditor(
    val id: String,
    initialText: String,
    private val scope: CoroutineScope,
    private val deps: Deps,
    private val host: Host,
) {
    /** The services one post's media, link card and quote need. */
    data class Deps(
        val quotePostFetcher: QuotePostFetcher,
        val externalLinkMetadataRepository: ExternalLinkMetadataRepository,
        val videoUploadRepository: VideoUploadRepository,
        val sharedMediaStore: SharedMediaStore,
        /**
         * Deletes of owned copies run here, not in [scope]: [close] (and the
         * ViewModel's `onCleared`) cancels [scope], so a launch there would
         * never complete.
         */
        val applicationScope: CoroutineScope,
    )

    /** The editor's window on the composer, bound to this post by the ViewModel. */
    interface Host {
        /** This post's current state, or null once the post is no longer in the composer. */
        fun state(): ComposerPostState?

        /** Applies [transform] to this post's state; a no-op once the post is gone. May re-run [transform]: keep it pure. */
        fun update(transform: (ComposerPostState) -> ComposerPostState)

        /** Editing an existing post: no quote or link card can be added. */
        val isEditing: Boolean

        /** A submit is in flight: a paste that lands meanwhile is dropped. */
        val isSubmitting: Boolean

        fun sendEffect(effect: ComposerEffect)

        /** The active `@`-mention token after the `@`, or null when the cursor is in none. */
        fun onMentionQuery(query: String?)
    }

    /** This post's text and selection. See the class KDoc. */
    val textFieldState: TextFieldState = TextFieldState(initialText = initialText)

    private var closed = false

    // Paste-a-link: detect a pasted Bluesky post link and attach it as a quote.
    // The scanner memoizes already-attempted links (resolved, rejected, or
    // failed) so a link whose text remains in the field isn't re-attached on
    // every subsequent snapshot. Not persisted — paste detection is a
    // session-local editor concern. Shares its bookkeeping with external-link
    // detection via TextLinkScanner; the detector + fetch stay quote-specific.
    private val quoteLinkScanner =
        TextLinkScanner(
            detect = { text, exclude ->
                QuoteLinkDetector.detect(text, exclude)?.let { TextLinkScanner.Match(it.matchedText, it.atUri) }
            },
            // One quote max — skip while a quote is already attached. An edit
            // can't add one: the embed stays as posted.
            alreadyHandled = {
                val post = host.state()
                post == null || post.quotePostUri != null || host.isEditing
            },
            onDetected = { matchedText, atUri ->
                update { copy(quotePostUri = atUri) }
                launchQuoteFetch(atUri, pasteLinkText = matchedText)
            },
        )

    // Paste-a-link (external): detect the first non-quote URL and attach a
    // CardyB preview card. Shares the memoized-detect bookkeeping with the
    // quote scanner. Suppressed while images are attached (card XOR images) or
    // a card is already loading/loaded.
    private val externalLinkScanner =
        TextLinkScanner(
            detect = { text, exclude ->
                ExternalLinkDetector.detect(text, exclude)?.let { TextLinkScanner.Match(it.matchedText, it.matchedText) }
            },
            alreadyHandled = {
                val post = host.state()
                post == null ||
                    // An edit can't add a card: the embed stays as posted.
                    host.isEditing ||
                    post.attachments.isNotEmpty() ||
                    post.externalLink != ExternalLinkStatus.Idle ||
                    post.pickedGif != null ||
                    // A link that came with a draft holds the one card slot.
                    post.restoredLink != null
            },
            onDetected = { _, url -> launchExternalFetch(url) },
        )

    // Tracks the in-flight CardyB fetch so it can be cancelled when images are
    // added or the card is cleared (race guard — a slow response must not show
    // a card alongside images).
    private var externalFetchJob: Job? = null

    /** In-flight video upload, cancelled on remove / replace / discard. */
    private var videoUploadJob: Job? = null

    /** In-flight quote fetch, cancelled when another starts or a draft replaces the content. */
    private var quoteFetchJob: Job? = null

    private val _videoProgress = MutableStateFlow<Float?>(null)

    /**
     * The current stage's completion fraction, or null for stages that have
     * none.
     *
     * Deliberately NOT part of [ComposerPostState]: it changes about four times
     * a second, and anything in the state object recomposes the whole
     * composer body when it does — while the user is typing. Collected by
     * the progress bar alone, so a tick redraws one composable instead of
     * the screen.
     *
     * Each stage reports its own fraction rather than one global bar:
     * compression, upload and server-side processing take wildly different
     * times, so a combined percentage would stall and jump misleadingly.
     */
    val videoProgress: StateFlow<Float?> = _videoProgress.asStateFlow()

    // The typed URL currently backing the card (loading or loaded). Used to
    // `forget` it from the scanner on an image-induced clear so removing the
    // images restores the card; a manual dismiss leaves it memoized.
    private var cardedLinkText: String? = null

    // App-owned copies of images shared into Nubecita or pasted into the text
    // field, tracked so their lifecycle can be closed out (delete on remove /
    // publish / dismiss). Empty once deleted or when nothing was shared/pasted.
    private val ownedCopyUris = mutableSetOf<Uri>()

    /**
     * Launch the snapshot collector. Separate from construction so the
     * ViewModel launches it at the same point of its own start-up as before
     * (after the shared-image attach), keeping the order in which the first
     * coroutines run.
     */
    fun start() {
        // Runs once per snapshot frame after a write to textFieldState.text or
        // textFieldState.selection.
        snapshotFlow { textFieldState.text.toString() to textFieldState.selection.end }
            .onEach { (text, cursor) ->
                val count = GraphemeCounter.count(text)
                // Counted from the same string as the graphemes, which is also the
                // string submit sends, so the two limits describe one text.
                val bytes = text.encodeToByteArray().size
                update {
                    copy(
                        graphemeCount = count,
                        byteCount = bytes,
                        isOverLimit = count > ComposerViewModel.MAX_GRAPHEMES || bytes > ComposerViewModel.MAX_TEXT_BYTES,
                    )
                }

                val tokenStart = findActiveMentionStart(text, cursor)
                host.onMentionQuery(tokenStart?.let { text.substring(it + 1, cursor) })

                // Paste-a-link: attach a pasted Bluesky post link as a quote.
                quoteLinkScanner.scan(text)
                // Paste-a-link: attach a CardyB preview card for an external URL.
                externalLinkScanner.scan(text)
            }.launchIn(scope)
    }

    /**
     * Cancel everything this post has running (video upload, link-card and
     * quote fetches, the snapshot collector) and delete the shared or pasted
     * copies it still owns. Idempotent. After this the editor never writes
     * state again.
     */
    fun close() {
        closed = true
        scope.cancel()
        deleteOwnedCopies()
    }

    /**
     * Hand the owned copies to the caller, which now owns their lifecycle (the
     * outgoing-post store deletes them once the post is sent or discarded).
     * [close] then no longer deletes media the upload still needs.
     */
    fun takeOwnedCopies(): List<Uri> {
        val copies = ownedCopyUris.toList()
        ownedCopyUris.clear()
        return copies
    }

    /**
     * Resolve the app-owned copy of a shared image into an attachment. A
     * gone/unreadable copy resolves to null → the post stays text-only
     * (graceful missing-file), never crashes.
     */
    fun attachSharedImage(uriString: String) {
        scope.launch {
            deps.sharedMediaStore.attachmentFor(uriString)?.let { attachment ->
                if (own(attachment.uri)) addAttachments(listOf(attachment))
            }
        }
    }

    fun addAttachments(incoming: List<ComposerAttachment>) {
        val post = host.state() ?: return
        // GIF XOR images — the UI disables the add-image affordance while a GIF
        // is attached; this is the defensive backstop.
        if (post.hasGif) return
        // Video XOR images, same backstop. A picker result carrying both is
        // routed by MIME before reaching here, so this covers only a
        // programmatic path.
        if (post.video != null) return
        Timber.tag(TAG).d(
            "addAttachments() — incoming=%d, currentAttachments=%d",
            incoming.size,
            post.attachments.size,
        )
        update {
            val remaining = (ComposerViewModel.MAX_ATTACHMENTS - attachments.size).coerceAtLeast(0)
            if (remaining == 0 || incoming.isEmpty()) {
                this
            } else {
                val accepted = incoming.take(remaining)
                copy(attachments = (attachments + accepted).toImmutableList())
            }
        }
        val after = host.state() ?: return
        Timber.tag(TAG).d("addAttachments() done — attachments now=%d", after.attachments.size)
        // Card XOR images: adding images clears a link card. Non-memoizing —
        // `forget` the URL so removing all images restores the card.
        val hasCard = after.externalLink != ExternalLinkStatus.Idle || after.restoredLink != null
        if (after.attachments.isNotEmpty() && hasCard) {
            externalFetchJob?.cancel()
            cardedLinkText?.let { externalLinkScanner.forget(it) }
            cardedLinkText = null
            update { copy(externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
        }
    }

    fun removeAttachment(index: Int) {
        val removed = host.state()?.attachments?.getOrNull(index)
        update {
            if (index !in attachments.indices) {
                this
            } else {
                copy(attachments = attachments.toMutableList().apply { removeAt(index) }.toImmutableList())
            }
        }
        // If the removed attachment was a shared/pasted copy, it's now
        // unreferenced — delete it immediately.
        if (removed != null && ownedCopyUris.remove(removed.uri)) {
            deleteOwnedCopy(removed.uri)
        }
        // Crossed back below the card-XOR-images boundary: a URL still in the
        // text can re-detect and restore its card (image-add forgot it). Image
        // removal doesn't change text, so the snapshot collector won't fire —
        // re-scan explicitly.
        if (host.state()?.attachments?.isEmpty() == true) {
            externalLinkScanner.scan(textFieldState.text.toString())
        }
    }

    /**
     * Copy each pasted `content://` into app-owned storage, then attach what
     * fits. Anything not attached is deleted again and reported through
     * [ComposerEffect.PasteNotAdded], so a paste never silently does nothing.
     * Copying first (rather than checking the cap first) keeps the grant
     * window short: [ComposerEvent.PasteImages.grantHolder] is only held
     * until the copies finish.
     */
    fun pasteImages(event: ComposerEvent.PasteImages) {
        if (event.uris.isEmpty()) return
        // The coroutine captures `event`, which keeps grantHolder (and so the
        // IME read grant) reachable until the copies below have finished.
        scope.launch {
            // Register each copy the moment it exists, so a dismiss (close)
            // mid-paste deletes it too. The only remaining gap, a cancel between
            // copyIn finishing and this coroutine resuming, is left to the
            // boot-time sweepOrphans() backstop.
            val copies =
                event.uris.map { source ->
                    val copy = deps.sharedMediaStore.copyIn(source) ?: return@map null
                    if (!own(copy)) return@launch
                    deps.sharedMediaStore.attachmentFor(copy.toString()) ?: run {
                        discardOwnedCopy(copy)
                        null
                    }
                }

            val readable = copies.filterNotNull()
            val (gifs, images) = readable.partition { it.mimeType == GIF_MIME }
            gifs.forEach { discardOwnedCopy(it.uri) }

            // Gone means closed, and close() deletes every copy still owned.
            val state = host.state() ?: return@launch
            val blockedByMedia = state.hasGif || state.video != null
            val submitting = host.isSubmitting
            val room = (ComposerViewModel.MAX_ATTACHMENTS - state.attachments.size).coerceAtLeast(0)
            val accepted = if (blockedByMedia || submitting) emptyList() else images.take(room)
            images.drop(accepted.size).forEach { discardOwnedCopy(it.uri) }
            if (accepted.isNotEmpty()) addAttachments(accepted)

            val rejection =
                when {
                    submitting -> null
                    images.size > accepted.size && blockedByMedia -> PasteRejection.OtherMediaAttached
                    images.size > accepted.size -> PasteRejection.LimitReached
                    gifs.isNotEmpty() -> PasteRejection.Gif
                    readable.size < copies.size -> PasteRejection.Unreadable
                    else -> null
                }
            rejection?.let { sendEffect(ComposerEffect.PasteNotAdded(it)) }
        }
    }

    fun moveAttachment(
        from: Int,
        to: Int,
    ) {
        update {
            // Defensive: ignore out-of-range or no-op moves. The reorderable
            // row emits a move per single-step crossing, so `to` is always an
            // adjacent slot in practice, but guard the bounds regardless.
            if (from !in attachments.indices || to !in attachments.indices || from == to) {
                this
            } else {
                copy(
                    attachments =
                        attachments
                            .toMutableList()
                            .apply { add(to, removeAt(from)) }
                            .toImmutableList(),
                )
            }
        }
    }

    fun setAltText(
        index: Int,
        text: String,
    ) {
        update {
            if (index !in attachments.indices) {
                this
            } else {
                copy(
                    attachments =
                        attachments
                            .toMutableList()
                            .apply { this[index] = this[index].copy(alt = text) }
                            .toImmutableList(),
                )
            }
        }
    }

    /**
     * Atomically replaces the active `@`-mention substring with
     * the canonical handle followed by a trailing space, and
     * places the cursor at the end of the insertion. The trailing
     * space ensures the next-typed character starts a new word
     * — without it, the next char would append to the canonical
     * handle and immediately invalidate it.
     *
     * No-op when the `@`-position can't be re-located (the user
     * moved the cursor between suggestion-arrival and click);
     * dropping the click is safer than corrupting the text with
     * a stale insertion.
     *
     * The next snapshot emission sees the trailing whitespace
     * boundary and `findActiveMentionStart` returns null, so
     * the typeahead goes back to Idle.
     */
    fun insertMention(actor: ActorUi) {
        val text = textFieldState.text
        val cursor = textFieldState.selection.end
        val atPos = findActiveMentionStart(text, cursor) ?: return
        val insertion = "@${actor.handle} "
        textFieldState.edit {
            replace(atPos, cursor, insertion)
            placeCursorBeforeCharAt(atPos + insertion.length)
        }
    }

    /** Fetch the quote at [rawUri] (already set as the post's quote) and attach it once it loads. */
    fun fetchQuote(rawUri: String) {
        launchQuoteFetch(rawUri)
    }

    fun retryQuoteLoad() {
        val post = host.state() ?: return
        val uri = post.quotePostUri ?: return
        // Ignore retry if already loading.
        if (post.quotePostLoad is QuoteLoadStatus.Loading) return
        launchQuoteFetch(uri)
    }

    fun removeQuote() {
        // Detach the quote without touching the reply context or text.
        update { copy(quotePostUri = null, quotePostLoad = null) }
    }

    /** Manual dismiss of the link card: clear it, cancel any fetch, keep the URL memoized. */
    fun removeExternalLink() {
        externalFetchJob?.cancel()
        cardedLinkText = null
        // Note: not forgetting the URL from the scanner — a manual dismiss
        // should stay dismissed while the URL remains in the text.
        update { copy(externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
    }

    /**
     * A KLIPY GIF was picked. It takes the single external-embed slot, so
     * clear any auto-detected link card + its in-flight fetch (the scanner is
     * also suppressed while [ComposerPostState.pickedGif] is set). A GIF and
     * images can't coexist; the add-image affordance is disabled meanwhile.
     */
    fun pickGif(media: KlipyMediaUi) {
        val post = host.state() ?: return
        // GIF XOR images — the UI disables the GIF chip while photos exist;
        // this is the defensive backstop, symmetric with addAttachments.
        if (post.attachments.isNotEmpty()) return
        if (post.video != null) return
        externalFetchJob?.cancel()
        // Forget the carded URL (non-memoizing, like the images-XOR clear) so
        // removing the GIF later re-detects and restores the card.
        cardedLinkText?.let { externalLinkScanner.forget(it) }
        cardedLinkText = null
        update { copy(pickedGif = media, externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
    }

    fun removeGif() {
        // A GIF that came with a draft is shown through the same card.
        update { copy(pickedGif = null, restoredLink = restoredLink?.takeUnless { it.isGif }) }
        // A URL still in the text can re-detect its card now that the GIF is
        // gone; removal doesn't change text, so re-scan explicitly (mirrors
        // removeAttachment).
        externalLinkScanner.scan(textFieldState.text.toString())
    }

    /**
     * The side effects of picking a video that come before the ViewModel's
     * state write (which also closes the alt editor, a thread-wide field): stop
     * any link-card fetch and forget the carded URL. Returns whether the post
     * held other media the video displaces, read before anything changes.
     * The ViewModel then writes the state and calls [startVideoUpload].
     */
    fun clearForVideo(): Boolean {
        val previous = host.state()
        val displaced =
            previous != null &&
                (
                    previous.attachments.isNotEmpty() ||
                        previous.pickedGif != null ||
                        previous.restoredLink != null ||
                        previous.externalLink != ExternalLinkStatus.Idle
                )

        externalFetchJob?.cancel()
        // Non-memoizing, like the images-XOR clear, so removing the video
        // later re-detects a URL still present in the text.
        cardedLinkText?.let { externalLinkScanner.forget(it) }
        cardedLinkText = null
        return displaced
    }

    fun removeVideo() {
        videoUploadJob?.cancel()
        videoUploadJob = null
        _videoProgress.value = null
        update { copy(video = null) }
        // A URL still in the text can re-detect its card now the video is
        // gone; removal doesn't change text, so re-scan explicitly.
        externalLinkScanner.scan(textFieldState.text.toString())
    }

    fun retryVideoUpload() {
        val uri = host.state()?.video?.uri ?: return
        _videoProgress.value = null
        update {
            copy(video = video?.copy(stage = ComposerVideoStage.CheckingLimits, error = null, embed = null))
        }
        startVideoUpload(uri)
    }

    fun setVideoAlt(text: String) {
        update { copy(video = video?.copy(alt = text)) }
    }

    /**
     * Collect the upload pipeline for [uri] into the post's state.
     *
     * Scoped to [scope], so closing the post or discarding the composer
     * cancels the transcode and any in-flight request without a bespoke cancel
     * path — the repository's flow is cold and cancellation-aware. No
     * server-side cleanup is issued for an abandoned upload: the job expires on
     * its own, and inventing a cancel request would add a failure mode without
     * removing one.
     */
    fun startVideoUpload(uri: Uri) {
        videoUploadJob?.cancel()
        videoUploadJob =
            deps.videoUploadRepository
                .upload(uri)
                .onEach { state ->
                    // Guard against a late emission from a job whose video
                    // was already removed or replaced.
                    if (host.state()?.video?.uri == uri) {
                        _videoProgress.value = state.stageProgress()
                        update { copy(video = video?.withUploadState(state)) }
                    }
                }.catch { cause ->
                    Timber.tag(TAG).w(cause, "video upload flow failed")
                    if (host.state()?.video?.uri == uri) {
                        _videoProgress.value = null
                        update {
                            copy(
                                video =
                                    video?.copy(
                                        stage = ComposerVideoStage.Failed,
                                        error = VideoUploadError.Network(cause.message),
                                        embed = null,
                                    ),
                            )
                        }
                    }
                }.launchIn(scope)
    }

    /**
     * The side effects of loading a draft that come before the ViewModel's
     * state write: stop every fetch and upload this post has running (a quote
     * still loading belongs to the content being replaced; left running, it
     * would land on the draft as a quote it never had) and delete the post's
     * own shared or pasted copies, which are being replaced.
     */
    fun clearForDraft() {
        externalFetchJob?.cancel()
        quoteFetchJob?.cancel()
        videoUploadJob?.cancel()
        videoUploadJob = null
        _videoProgress.value = null
        cardedLinkText = null
        deleteOwnedCopies()
    }

    /**
     * The side effects of loading a draft that come after the ViewModel's
     * state write: the draft's text, then the fetches for its quote and its
     * link's preview. The state is written first because the text change runs
     * the link scanners, which must already see the draft's quote and link as
     * taken.
     *
     * The draft's images belong to the draft, not the post: they are not
     * owned copies, so removing one or closing the composer leaves the draft's
     * files alone.
     */
    fun showDraft(
        text: String,
        quoteUri: String?,
        restoredLink: RestoredLink?,
    ) {
        textFieldState.setTextAndPlaceCursorAtEnd(text)
        quoteUri?.let { launchQuoteFetch(it) }
        // The preview is only decoration: the saved URL stays in
        // restoredLink whatever this fetch returns. A GIF needs none.
        restoredLink?.takeUnless { it.isGif }?.let { launchRestoredLinkPreview(it.uri) }
    }

    /** Applies [transform] to this post's state, unless the editor is closed. */
    private fun update(transform: ComposerPostState.() -> ComposerPostState) {
        if (closed) return
        host.update(transform)
    }

    /** Sends [effect], unless the editor is closed: a closed post has nothing to say. */
    private fun sendEffect(effect: ComposerEffect) {
        if (closed) return
        host.sendEffect(effect)
    }

    /**
     * Takes ownership of the app-owned copy [uri], so [close] deletes it. A copy
     * that lands after [close] is deleted at once instead; returns false then.
     */
    private fun own(uri: Uri): Boolean {
        if (closed) {
            deleteOwnedCopy(uri)
            return false
        }
        ownedCopyUris += uri
        return true
    }

    /**
     * Delete every app-owned shared/pasted copy and forget them. Idempotent and
     * a no-op when nothing was shared or pasted.
     */
    private fun deleteOwnedCopies() {
        val uris = ownedCopyUris.toList()
        ownedCopyUris.clear()
        uris.forEach(::deleteOwnedCopy)
    }

    /** Runs on the application scope so the delete survives [close]. */
    private fun deleteOwnedCopy(uri: Uri) {
        deps.applicationScope.launch { deps.sharedMediaStore.delete(uri) }
    }

    /** Forget and delete one owned copy that won't be attached. */
    private fun discardOwnedCopy(uri: Uri) {
        ownedCopyUris.remove(uri)
        deleteOwnedCopy(uri)
    }

    /**
     * Fetch a CardyB preview for [url] and show a link card. Tracks the job so
     * it can be cancelled if images are added / the card is cleared mid-flight,
     * and re-checks before committing that the state is still `Loading(url)`
     * with no images — a slow response must never show a card alongside images.
     * A failed/empty fetch returns to `Idle` silently (the URL stays memoized
     * via the scanner, so it won't retry-loop).
     */
    private fun launchExternalFetch(url: String) {
        externalFetchJob?.cancel()
        cardedLinkText = url
        update { copy(externalLink = ExternalLinkStatus.Loading(url)) }
        externalFetchJob =
            scope.launch {
                val preview = deps.externalLinkMetadataRepository.fetch(url)
                // Check-and-set atomically against the *current* state (this read
                // is across the fetch suspension, so it must reflect any change —
                // e.g. images attached or the card dismissed meanwhile).
                update {
                    when {
                        // Superseded or cancelled while the fetch was in flight.
                        externalLink != ExternalLinkStatus.Loading(url) -> this
                        // Resolved with no images → show the card.
                        preview != null && attachments.isEmpty() ->
                            copy(externalLink = ExternalLinkStatus.Loaded(preview))
                        // Failed/empty, or images appeared → silent Idle (the URL
                        // stays memoized in the scanner, so it won't retry-loop).
                        else -> copy(externalLink = ExternalLinkStatus.Idle)
                    }
                }
            }
    }

    /** Like [launchExternalFetch], but a failed or empty fetch never drops the link itself. */
    private fun launchRestoredLinkPreview(url: String) {
        externalFetchJob?.cancel()
        update { copy(externalLink = ExternalLinkStatus.Loading(url)) }
        externalFetchJob =
            scope.launch {
                val preview = deps.externalLinkMetadataRepository.fetch(url)
                update {
                    when {
                        externalLink != ExternalLinkStatus.Loading(url) -> this
                        preview != null && restoredLink?.uri == url -> copy(externalLink = ExternalLinkStatus.Loaded(preview))
                        else -> copy(externalLink = ExternalLinkStatus.Idle)
                    }
                }
            }
    }

    /**
     * Resolve [rawUri] and attach it as the quote. [pasteLinkText] is non-null
     * only for the paste-a-link path — it carries the exact URL substring so it
     * can be stripped from the field on success, and it changes the gated-post
     * behavior: a paste of a quote-disabled post is **rejected** (the attach is
     * dropped and the URL left as plain text), whereas a route-launched quote of
     * a gated post stays attached but is blocked at submit (the repost menu
     * already hides Quote, so that path is only a defensive in-flight guard).
     */
    private fun launchQuoteFetch(
        rawUri: String,
        pasteLinkText: String? = null,
    ) {
        quoteFetchJob?.cancel()
        update { copy(quotePostLoad = QuoteLoadStatus.Loading) }
        quoteFetchJob =
            scope.launch {
                val result = deps.quotePostFetcher.fetchQuote(AtUri(rawUri))
                result.fold(
                    onSuccess = { post ->
                        if (pasteLinkText != null && !post.canViewerQuote) {
                            // Paste of a quote-gated post: reject the attach, keep the
                            // pasted URL as plain text, and tell the user once.
                            update { copy(quotePostUri = null, quotePostLoad = null) }
                            sendEffect(ComposerEffect.ShowError(ComposerError.QuoteNotAllowed))
                        } else {
                            update { copy(quotePostLoad = QuoteLoadStatus.Loaded(post)) }
                            // Strip the pasted link only on success — a failed or
                            // rejected resolve leaves the user's URL intact.
                            if (pasteLinkText != null) stripQuoteLinkFromText(pasteLinkText)
                            // Route-launch postgate defence (menu already hides Quote
                            // when disabled; this guards a gate change in flight).
                            if (!post.canViewerQuote) {
                                sendEffect(ComposerEffect.ShowError(ComposerError.QuoteNotAllowed))
                            }
                        }
                    },
                    onFailure = { throwable ->
                        val cause = (throwable as? ComposerError) ?: ComposerError.RecordCreationFailed(throwable)
                        update { copy(quotePostLoad = QuoteLoadStatus.Failed(cause)) }
                        // On a paste failure the URL is intentionally left in the text
                        // (the Failed tile offers retry); nothing to strip.
                    },
                )
            }
    }

    /** Remove the first occurrence of [linkText] (and a single trailing space) from the field. */
    private fun stripQuoteLinkFromText(linkText: String) {
        if (closed) return
        val current = textFieldState.text.toString()
        val idx = current.indexOf(linkText)
        if (idx < 0) return
        var end = idx + linkText.length
        if (end < current.length && current[end] == ' ') end += 1
        textFieldState.edit { replace(idx, end, "") }
    }

    private companion object {
        const val TAG = "ComposerPostEditor"
        const val GIF_MIME = "image/gif"
    }
}
