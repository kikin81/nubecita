package net.kikin.nubecita.feature.composer.impl

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.kikin81.atproto.runtime.AtUri
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.actors.ActorRepository
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.text.GraphemeCounter
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.feedmapping.isGifExternalUri
import net.kikin.nubecita.core.moderation.PostAudienceDefaultRepository
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.core.videoupload.VideoUploadError
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.KlipyMediaUi
import net.kikin.nubecita.data.models.toExternalEmbedUri
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.data.ParentFetchSource
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.internal.ExternalLinkDetector
import net.kikin.nubecita.feature.composer.impl.internal.QuoteLinkDetector
import net.kikin.nubecita.feature.composer.impl.internal.TextLinkScanner
import net.kikin.nubecita.feature.composer.impl.internal.findActiveMentionStart
import net.kikin.nubecita.feature.composer.impl.internal.toDraftContent
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideo
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideoStage
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.ParentLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.PasteRejection
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import net.kikin.nubecita.feature.composer.impl.state.hasGif
import net.kikin.nubecita.feature.composer.impl.state.isBusy
import net.kikin.nubecita.feature.composer.impl.state.isEditing
import net.kikin.nubecita.feature.composer.impl.state.isGalleryMissingAlt
import net.kikin.nubecita.feature.composer.impl.state.readyEmbed
import net.kikin.nubecita.feature.composer.impl.state.stageProgress
import net.kikin.nubecita.feature.composer.impl.state.withUploadState
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/**
 * Presenter for the unified composer screen. Drives both new-post
 * and reply modes from one VM / one state machine, using only the
 * route's `replyToUri` argument to disambiguate.
 *
 * # Text-input ownership exception
 *
 * The composer's text and selection live in [textFieldState], a
 * Compose `TextFieldState` exposed as a public `val`. The screen
 * Composable wires the `OutlinedTextField(state = ...)` overload
 * directly; the IME's writes are local to the field and never
 * round-trip through `handleEvent` / `setState`. The VM observes
 * the field via `snapshotFlow { textFieldState.text.toString() to
 * textFieldState.selection }` collected from `init` and uses each
 * snapshot to:
 *
 * 1. Update [ComposerState.graphemeCount] / [ComposerState.isOverLimit]
 *    via the existing [GraphemeCounter].
 * 2. Detect the active `@`-mention token (via
 *    `currentMentionToken`) and feed the typeahead pipeline.
 *
 * This is a deliberate, **editor-only** departure from the repo's
 * MVI baseline (which says the VM owns canonical state and the UI
 * is a pure projection). The rationale is documented in
 * `openspec/changes/add-composer-mention-typeahead/design.md`:
 * the value/onValueChange round-trip is the canonical source of
 * cursor-jump bugs once the reducer does any non-trivial work, and
 * the typeahead feature requires non-trivial work on every
 * keystroke. The exception does NOT generalize to other screens.
 *
 * # Lifecycle
 *
 * - Constructor receives the [ComposerRoute] via Hilt assisted
 *   injection (Nav3 canonical pattern — see `:feature:postdetail:impl`'s
 *   `PostDetailViewModel.Factory` for the precedent). The route
 *   carries `replyToUri: String?`; null means new-post mode, non-null
 *   means reply mode.
 * - In reply mode, `init` kicks off a parent fetch via
 *   [ParentFetchSource]. State transitions Loading → Loaded or
 *   Loading → Failed; submit is blocked until Loaded.
 * - `init` also constructs [textFieldState] and launches the
 *   `snapshotFlow` collector + the typeahead `MutableSharedFlow`
 *   pipeline (debounce 150ms → distinctUntilChanged → mapLatest).
 *
 * # Constructor contract (append-only)
 *
 * New dependencies are appended, never reordered or renamed. The
 * share-target slice appended [SharedMediaStore] (resolves a shared
 * image into an attachment + owns its copy's lifecycle) and the
 * `@ApplicationScope` [kotlinx.coroutines.CoroutineScope] (for the
 * dismiss-time cleanup that must outlive `viewModelScope`). The future
 * `:core:drafts` adds `DraftRepository` as the next param.
 *
 * # Process death
 *
 * V1 does NOT survive process death. Neither the [textFieldState]
 * nor the rest of the composer's working state is persisted via
 * [androidx.lifecycle.SavedStateHandle] (explicit non-goal per the
 * unified-composer spec). If the process is killed mid-compose, the
 * draft is lost. The `:core:drafts` follow-up adds disk-backed
 * draft persistence which addresses this for non-empty drafts.
 *
 * The character counter, the `isOverLimit` flag, the
 * AddAttachments cap, and every reducer's logic remain unit-testable
 * — see `ComposerViewModelTest`. The new typeahead pipeline lands
 * its own dedicated tests in `ComposerViewModelTypeaheadTest` (next
 * commit).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ComposerViewModel.Factory::class)
internal class ComposerViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: ComposerRoute,
        private val outgoingPostStore: OutgoingPostStore,
        private val videoUploadRepository: VideoUploadRepository,
        private val parentFetchSource: ParentFetchSource,
        private val quotePostFetcher: QuotePostFetcher,
        private val actorRepository: ActorRepository,
        private val localeProvider: LocaleProvider,
        private val postAudienceDefaultRepository: PostAudienceDefaultRepository,
        private val externalLinkMetadataRepository: ExternalLinkMetadataRepository,
        // Exposed (not private) so `ComposerScreen` can drive the post-publish
        // in-app review request on the host Activity's scope. The VM never calls
        // it — it has no Activity handle, and launching here would cancel when the
        // composer route pops. See `ReviewManager` and design D2/D3.
        val reviewManager: ReviewManager,
        // Slice C (share target): resolves route.sharedImageUri into an attachment
        // and owns the app-owned copy's lifecycle (delete on remove/publish/dismiss).
        private val sharedMediaStore: SharedMediaStore,
        // Deletes on dismiss run here, not in viewModelScope — onCleared cancels
        // viewModelScope, so a launch there would never complete.
        @param:ApplicationScope private val applicationScope: CoroutineScope,
        // The posting identity shown beside the text field.
        private val currentAccountRepository: CurrentAccountRepository,
        // Saves the composer as a draft on the account. Deleting a draft once
        // its post is sent is the outgoing-post store's job, not the composer's.
        private val draftRepository: DraftRepository,
        // Edit mode (route.editPostUri): loads the viewer's own post and saves
        // the edit in place.
        private val postEditor: PostEditor,
    ) : MviViewModel<ComposerState, ComposerEvent, ComposerEffect>(
            // Pre-fill the audience from the synced default — a point-in-time read
            // of the repo's seeded/refreshed StateFlow at open, mirroring
            // deviceLocaleTag. Deliberately NOT observed for the composer's
            // lifetime: once open, `audience` is the user's to edit, so a later
            // coordinator refresh must not clobber an in-progress selection. The
            // coordinator refreshes on sign-in, well before a user-initiated
            // compose, so the seed reflects the server default in practice.
            initialState =
                ComposerState(
                    replyToUri = route.replyToUri,
                    quotePostUri = route.quotePostUri,
                    audience = postAudienceDefaultRepository.default.value,
                    author = currentAccountRepository.account.value?.toAuthorUi(),
                    editPostUri = route.editPostUri,
                    editLoad = route.editPostUri?.let { EditLoadStatus.Loading },
                ),
        ) {
        @AssistedFactory
        interface Factory {
            fun create(route: ComposerRoute): ComposerViewModel
        }

        /**
         * Canonical text and selection for the composer. Constructed
         * once in init; never re-assigned. Seeded, in precedence order:
         * with `@handle ` (cursor after it) when [ComposerRoute.mentionHandle]
         * is set — composing from another user's profile; else with
         * [ComposerRoute.sharedText] verbatim when a link/text was shared into
         * Nubecita via the Android share target (a seeded URL then auto-cards
         * through the existing `ExternalLinkDetector`); else empty. The `@handle`
         * token resolves to a mention facet on submit via the shared
         * FacetExtractor. The screen's `OutlinedTextField(state = textFieldState)`
         * reads and writes directly; the IME never round-trips through the
         * VM reducer. See class Kdoc for the rationale.
         */
        val textFieldState: TextFieldState =
            TextFieldState(
                initialText =
                    route.mentionHandle
                        ?.trim()
                        ?.removePrefix("@")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "@$it " }
                        ?: route.sharedText?.takeIf { it.isNotBlank() }
                        ?: "",
            )

        /**
         * BCP-47 tag for the device's primary locale, captured once at
         * VM construction. The language chip and the language picker
         * both read this for fallback display when
         * [ComposerState.selectedLangs] is `null` — keeping a single
         * VM-level read of [LocaleProvider] means screen-level UI
         * tests can configure the value through a fake `LocaleProvider`
         * instead of fighting the JVM's `Locale.getDefault()`.
         */
        val deviceLocaleTag: String = localeProvider.primaryLanguageTag()

        /**
         * Per-VM hot stream driving the typeahead lookup. The
         * `snapshotFlow` collector below emits the active
         * `@`-mention token here on every text/selection change;
         * the pipeline downstream dedupes, `mapLatest`s + delays
         * for the debounce window, then resolves through
         * [actorRepository]. The empty string is a sentinel
         * meaning "no active token" — it cancels any in-flight
         * query via `mapLatest` immediately (no upstream debounce
         * to wait through) and resolves to [TypeaheadStatus.Idle].
         *
         * `extraBufferCapacity = 1` paired with
         * [BufferOverflow.DROP_OLDEST] makes `tryEmit` always
         * succeed: when the buffer is full, the older token is
         * dropped in favor of the newer one — which is exactly
         * what we want for typeahead, where stale tokens carry no
         * value.
         */
        private val queryFlow =
            MutableSharedFlow<String>(
                extraBufferCapacity = 1,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )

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
                alreadyHandled = { uiState.value.quotePostUri != null || uiState.value.isEditing },
                onDetected = { matchedText, atUri ->
                    setState { copy(quotePostUri = atUri) }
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
                    // An edit can't add a card: the embed stays as posted.
                    uiState.value.isEditing ||
                        uiState.value.attachments.isNotEmpty() ||
                        uiState.value.externalLink != ExternalLinkStatus.Idle ||
                        uiState.value.pickedGif != null ||
                        // A link that came with a draft holds the one card slot.
                        uiState.value.restoredLink != null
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
         * Deliberately NOT part of [ComposerState]: it changes about four times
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

        init {
            // Follow the account: it is seeded with the handle and enriched with the
            // display name and avatar once the profile loads.
            viewModelScope.launch {
                currentAccountRepository.account.collect { account ->
                    setState { copy(author = account?.toAuthorUi()) }
                }
            }
            uiState.value.replyToUri?.let { uri ->
                launchParentFetch(uri)
            }
            uiState.value.quotePostUri?.let { uri ->
                launchQuoteFetch(uri)
            }
            route.editPostUri?.let(::launchEditLoad)

            // Shared image (Android share target): resolve the app-owned copy into
            // an attachment. A gone/unreadable copy resolves to null → the composer
            // opens text-only (graceful missing-file), never crashes.
            route.sharedImageUri?.let { uriString ->
                viewModelScope.launch {
                    sharedMediaStore.attachmentFor(uriString)?.let { attachment ->
                        ownedCopyUris += attachment.uri
                        handleAddAttachments(listOf(attachment))
                    }
                }
            }

            // Snapshot collector — drives the grapheme counter and
            // feeds the typeahead query flow. Runs once per snapshot
            // frame after a write to textFieldState.text or
            // textFieldState.selection.
            snapshotFlow { textFieldState.text.toString() to textFieldState.selection.end }
                .onEach { (text, cursor) ->
                    val count = GraphemeCounter.count(text)
                    setState { copy(graphemeCount = count, isOverLimit = count > MAX_GRAPHEMES) }

                    val tokenStart = findActiveMentionStart(text, cursor)
                    if (tokenStart == null) {
                        // Synchronous Idle dismissal so the dropdown
                        // disappears immediately when the cursor leaves
                        // the active token. The "" sentinel below
                        // also cancels any in-flight query via
                        // mapLatest so a stale Suggestions write
                        // can't race in after the dismissal.
                        setState { copy(typeahead = TypeaheadStatus.Idle) }
                        queryFlow.tryEmit("")
                    } else {
                        val token = text.substring(tokenStart + 1, cursor)
                        queryFlow.tryEmit(token)
                    }

                    // Paste-a-link: attach a pasted Bluesky post link as a quote.
                    quoteLinkScanner.scan(text)
                    // Paste-a-link: attach a CardyB preview card for an external URL.
                    externalLinkScanner.scan(text)
                }.launchIn(viewModelScope)

            // Typeahead lookup pipeline — dedupe + mapLatest with
            // the debounce delay INSIDE the suspending block.
            // Putting `delay` inside `mapLatest` (rather than using
            // a separate upstream `.debounce()` operator) means a
            // newer emission cancels both the in-flight repo call
            // AND any still-pending debounce delay — so when the
            // cursor leaves the active token (snapshot emits the
            // "" sentinel), an in-flight query that's about to
            // return can't sneak in a stale `Suggestions` write
            // after the synchronous `Idle` was already set by the
            // snapshot collector.
            //
            // Failures collapse to Idle (hidden dropdown) per the
            // design's hide-on-error decision; surfacing a snackbar
            // on every flap of a flaky connection during typing
            // would be more annoying than helpful.
            queryFlow
                .distinctUntilChanged()
                .mapLatest { query ->
                    if (query.isEmpty()) {
                        // Skip the debounce on the empty sentinel —
                        // we want the dropdown to clear immediately,
                        // and any in-flight prior-token query is
                        // already being cancelled by mapLatest.
                        TypeaheadStatus.Idle
                    } else {
                        delay(TYPEAHEAD_DEBOUNCE)
                        setState { copy(typeahead = TypeaheadStatus.Querying(query)) }
                        actorRepository.searchTypeahead(query).fold(
                            onSuccess = { actors ->
                                if (actors.isEmpty()) {
                                    TypeaheadStatus.NoResults(query)
                                } else {
                                    TypeaheadStatus.Suggestions(query, actors.toImmutableList())
                                }
                            },
                            onFailure = { TypeaheadStatus.Idle },
                        )
                    }
                }.onEach { status -> setState { copy(typeahead = status) } }
                .launchIn(viewModelScope)
        }

        override fun handleEvent(event: ComposerEvent) {
            // Drafts mutate the current state; a submit in flight has
            // already snapshotted text + attachments + replyTo into
            // the createPost call. Letting drafts continue to mutate
            // the visible state would mean the UI shows content
            // different from what's actually being posted — and on
            // Success the composer closes leaving the user thinking
            // they posted the new content. Block draft mutations
            // (attachments, typeahead inserts) and parent-fetch
            // retries while submitting; only Submit itself is allowed
            // through (and is gated by canSubmit, which itself
            // rejects when submitInFlight). Text input is gated at
            // the UI layer via OutlinedTextField's `enabled = false`
            // — the IME can't write to a disabled field, so no
            // snapshot fires.
            val submitInFlight =
                uiState.value.submitStatus.isBusy ||
                    uiState.value.submitStatus is ComposerSubmitStatus.Success
            // A draft whose images are on another device can't take media from
            // this one until that media is removed: the draft would name files
            // from two devices, and no device could post it.
            // An edit changes only text and languages: no media goes in, and a
            // draft can't stand in for a post that already exists.
            val editing = uiState.value.isEditing
            val mediaLocked = uiState.value.draftMedia is DraftMedia.OnOtherDevice || editing
            when (event) {
                is ComposerEvent.AddAttachments -> if (!submitInFlight && !mediaLocked) handleAddAttachments(event.attachments)
                is ComposerEvent.PasteImages -> if (!submitInFlight && !mediaLocked) handlePasteImages(event)
                is ComposerEvent.RemoveAttachment -> if (!submitInFlight) handleRemoveAttachment(event.index)
                is ComposerEvent.MoveAttachment -> if (!submitInFlight) handleMoveAttachment(event.from, event.to)
                is ComposerEvent.OpenAltEditor -> if (!submitInFlight) handleOpenAltEditor(event.index)
                ComposerEvent.CloseAltEditor -> handleCloseAltEditor()
                is ComposerEvent.SetAltText -> if (!submitInFlight) handleSetAltText(event.index, event.text)
                ComposerEvent.Submit -> handleSubmit()
                ComposerEvent.RetryParentLoad -> if (!submitInFlight) handleRetryParentLoad()
                ComposerEvent.RetryQuoteLoad -> if (!submitInFlight) handleRetryQuoteLoad()
                ComposerEvent.RemoveQuote -> if (!submitInFlight) handleRemoveQuote()
                ComposerEvent.RemoveExternalLink -> if (!submitInFlight) handleRemoveExternalLink()
                is ComposerEvent.GifPicked -> if (!submitInFlight && !mediaLocked) handleGifPicked(event.media)
                ComposerEvent.RemoveGif -> if (!submitInFlight) handleRemoveGif()
                is ComposerEvent.VideoPicked -> if (!submitInFlight && !mediaLocked) handleVideoPicked(event.uri)
                ComposerEvent.RemoveVideo -> if (!submitInFlight) handleRemoveVideo()
                ComposerEvent.RetryVideoUpload -> if (!submitInFlight) handleRetryVideoUpload()
                ComposerEvent.OpenVideoAltEditor -> if (!submitInFlight) handleOpenVideoAltEditor()
                is ComposerEvent.SetVideoAlt -> if (!submitInFlight) handleSetVideoAlt(event.text)
                is ComposerEvent.TypeaheadResultClicked ->
                    if (!submitInFlight) handleTypeaheadResultClicked(event.actor)
                is ComposerEvent.LanguageSelectionConfirmed ->
                    if (!submitInFlight) handleLanguageSelectionConfirmed(event.tags)
                is ComposerEvent.AudienceSelectionConfirmed ->
                    if (!submitInFlight) handleAudienceSelectionConfirmed(event.audience, event.saveAsDefault)
                ComposerEvent.SaveDraft -> if (!submitInFlight && !editing) handleSaveDraft(thenOpen = null)
                is ComposerEvent.DraftPicked -> if (!submitInFlight && !editing) handleDraftPicked(event.draft)
                is ComposerEvent.SaveDraftThenOpen -> if (!submitInFlight && !editing) handleSaveDraft(thenOpen = event.draft)
                is ComposerEvent.DraftDeleted -> handleDraftDeleted(event.draftId)
                ComposerEvent.RemoveDraftMedia -> if (!submitInFlight) handleRemoveDraftMedia()
            }
        }

        private fun handleAddAttachments(incoming: List<net.kikin.nubecita.core.posting.ComposerAttachment>) {
            // GIF XOR images — the UI disables the add-image affordance while a GIF
            // is attached; this is the defensive backstop.
            if (uiState.value.hasGif) return
            // Video XOR images, same backstop. A picker result carrying both is
            // routed by MIME before reaching here, so this covers only a
            // programmatic path.
            if (uiState.value.video != null) return
            Timber.tag(TAG).d(
                "handleAddAttachments() — incoming=%d, currentAttachments=%d",
                incoming.size,
                uiState.value.attachments.size,
            )
            setState {
                val remaining = (MAX_ATTACHMENTS - attachments.size).coerceAtLeast(0)
                if (remaining == 0 || incoming.isEmpty()) {
                    this
                } else {
                    val accepted = incoming.take(remaining)
                    copy(attachments = (attachments + accepted).toImmutableList())
                }
            }
            Timber.tag(TAG).d(
                "handleAddAttachments() done — attachments now=%d",
                uiState.value.attachments.size,
            )
            // Card XOR images: adding images clears a link card. Non-memoizing —
            // `forget` the URL so removing all images restores the card.
            val hasCard = uiState.value.externalLink != ExternalLinkStatus.Idle || uiState.value.restoredLink != null
            if (uiState.value.attachments.isNotEmpty() && hasCard) {
                externalFetchJob?.cancel()
                cardedLinkText?.let { externalLinkScanner.forget(it) }
                cardedLinkText = null
                setState { copy(externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
            }
        }

        private fun handleRemoveAttachment(index: Int) {
            val removed = uiState.value.attachments.getOrNull(index)
            setState {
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
            if (uiState.value.attachments.isEmpty()) {
                externalLinkScanner.scan(textFieldState.text.toString())
            }
        }

        override fun onCleared() {
            super.onCleared()
            // Composer dismissed (nav entry popped). Delete any shared/pasted copy
            // that was never published. The publish path already deleted them (set
            // cleared) when the post succeeded; the boot-time sweepOrphans() is the
            // backstop for the process-death case where this never runs.
            deleteOwnedCopies()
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

        /**
         * Runs on [applicationScope] so the delete survives `viewModelScope`
         * cancellation (the dismiss path reaches this from [onCleared]).
         */
        private fun deleteOwnedCopy(uri: Uri) {
            applicationScope.launch { sharedMediaStore.delete(uri) }
        }

        /** Forget and delete one owned copy that won't be attached. */
        private fun discardOwnedCopy(uri: Uri) {
            ownedCopyUris.remove(uri)
            deleteOwnedCopy(uri)
        }

        /**
         * Copy each pasted `content://` into app-owned storage, then attach what
         * fits. Anything not attached is deleted again and reported through
         * [ComposerEffect.PasteNotAdded], so a paste never silently does nothing.
         * Copying first (rather than checking the cap first) keeps the grant
         * window short: [ComposerEvent.PasteImages.grantHolder] is only held
         * until the copies finish.
         */
        private fun handlePasteImages(event: ComposerEvent.PasteImages) {
            if (event.uris.isEmpty()) return
            // The coroutine captures `event`, which keeps grantHolder (and so the
            // IME read grant) reachable until the copies below have finished.
            viewModelScope.launch {
                // Register each copy the moment it exists, so a dismiss (onCleared)
                // mid-paste deletes it too. The only remaining gap, a cancel between
                // copyIn finishing and this coroutine resuming, is left to the
                // boot-time sweepOrphans() backstop.
                val copies =
                    event.uris.map { source ->
                        val copy = sharedMediaStore.copyIn(source) ?: return@map null
                        ownedCopyUris += copy
                        sharedMediaStore.attachmentFor(copy.toString()) ?: run {
                            discardOwnedCopy(copy)
                            null
                        }
                    }

                val readable = copies.filterNotNull()
                val (gifs, images) = readable.partition { it.mimeType == GIF_MIME }
                gifs.forEach { discardOwnedCopy(it.uri) }

                val state = uiState.value
                val blockedByMedia = state.hasGif || state.video != null
                val submitting = state.submitStatus.isBusy
                val room = (MAX_ATTACHMENTS - state.attachments.size).coerceAtLeast(0)
                val accepted = if (blockedByMedia || submitting) emptyList() else images.take(room)
                images.drop(accepted.size).forEach { discardOwnedCopy(it.uri) }
                if (accepted.isNotEmpty()) handleAddAttachments(accepted)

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

        private fun handleMoveAttachment(
            from: Int,
            to: Int,
        ) {
            setState {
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

        private fun handleOpenAltEditor(index: Int) {
            setState {
                if (index in attachments.indices) copy(altEditTarget = index) else this
            }
        }

        private fun handleCloseAltEditor() {
            setState { copy(altEditTarget = null) }
        }

        private fun handleSetAltText(
            index: Int,
            text: String,
        ) {
            setState {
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
         * the pipeline transitions `state.typeahead` back to Idle.
         */
        private fun handleTypeaheadResultClicked(actor: ActorUi) {
            val text = textFieldState.text
            val cursor = textFieldState.selection.end
            val atPos = findActiveMentionStart(text, cursor) ?: return
            val insertion = "@${actor.handle} "
            textFieldState.edit {
                replace(atPos, cursor, insertion)
                placeCursorBeforeCharAt(atPos + insertion.length)
            }
        }

        private fun handleLanguageSelectionConfirmed(tags: List<String>) {
            if (tags.size > MAX_LANGS) {
                // Defensive guard. The picker UI also enforces the cap
                // by rendering unchecked checkboxes as `enabled = false`
                // once 3 are selected. This catches programmatic
                // dispatch (tests, future automation) that bypasses
                // the UI.
                Timber.tag(TAG).w(
                    "LanguageSelectionConfirmed over cap (%d > %d) — ignoring",
                    tags.size,
                    MAX_LANGS,
                )
                return
            }
            // Normalize to ImmutableList at the state boundary so
            // `selectedLangs` cannot be mutated by a caller still
            // holding a reference to the event's `tags` argument.
            // ComposerState declares the field as `ImmutableList<String>?`
            // for Compose stability + this defense.
            setState { copy(selectedLangs = tags.toImmutableList()) }
        }

        /**
         * Commit the picker's audience to state (so the chip + submit reflect it
         * immediately), and — when the user checked "save as default" — persist it
         * as the synced account default. The save is fire-and-forget against the
         * optimistic repo; a real failure (not cancellation) surfaces a non-blocking
         * [ComposerEffect.ShowAudienceSaveError] while the local selection stands.
         */
        private fun handleAudienceSelectionConfirmed(
            audience: PostAudience,
            saveAsDefault: Boolean,
        ) {
            setState { copy(audience = audience) }
            if (!saveAsDefault) return
            viewModelScope.launch {
                try {
                    postAudienceDefaultRepository.setDefault(audience)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    Timber.tag(TAG).w(throwable, "save audience default failed")
                    sendEffect(ComposerEffect.ShowAudienceSaveError)
                }
            }
        }

        private fun handleSubmit() {
            if (uiState.value.isEditing) {
                handleSaveEdit()
                return
            }
            val current = uiState.value
            val text = textFieldState.text.toString()
            // `replyToUri` is a full parent AT-URI carrying a third-
            // party DID. Per the repo's redaction policy (see
            // :core:auth DefaultXrpcClientProvider.redactDid + the
            // rkey-only postdetail logging), log just the rkey so a
            // future crash-reporter tree can't surface the full DID.
            // For diagnostics, "submitting in reply mode to <rkey>" is
            // sufficient — the parent identity is recoverable from
            // the navigation route argument if needed.
            Timber.tag(TAG).d(
                "handleSubmit() — text.len=%d, attachments=%d, replyToRkey=%s, submitStatus=%s",
                text.length,
                current.attachments.size,
                current.replyToUri?.substringAfterLast('/') ?: "null",
                current.submitStatus::class.simpleName,
            )
            if (!canSubmit(current, text)) {
                Timber.tag(TAG).w("handleSubmit() blocked by canSubmit gate — no-op")
                return
            }

            // Resolve reply refs upfront — `Loaded` is required by canSubmit
            // when replyToUri is set, so the cast is safe.
            // canSubmit guarantees Loaded when replyToUri/quotePostUri is set; the
            // `as?` keeps these safe (and concise) against any future state-ordering
            // change — a non-Loaded status resolves to null rather than throwing.
            val replyTo: ReplyRefs? =
                (current.replyParentLoad as? ParentLoadStatus.Loaded)?.post?.let {
                    ReplyRefs(parent = it.parentRef, root = it.rootRef)
                }
            val quote = (current.quotePostLoad as? QuoteLoadStatus.Loaded)?.post?.ref
            // A picked GIF is posted through the external-embed slot (a KLIPY GIF
            // *is* an app.bsky.embed.external), taking precedence over any
            // auto-detected link card. It's mutually exclusive with attachments.
            val external =
                current.pickedGif?.toLinkPreview()
                    ?: current.restoredLink?.toLinkPreview(current.externalLink)
                    ?: (current.externalLink as? ExternalLinkStatus.Loaded)?.preview

            // Hand the post to the app-scoped store and close: it uploads in the
            // application scope, so the post appears in the feed, the profile and
            // its thread right away, and a failure surfaces there (Retry / Discard)
            // rather than holding the composer open.
            val ownedCopies = ownedCopyUris.toList()
            // The store owns these now and deletes them once the post is sent or
            // discarded; onCleared must not delete media the upload still needs.
            ownedCopyUris.clear()
            outgoingPostStore.submit(
                PostDraft(
                    text = text,
                    attachments = current.attachments.toList(),
                    replyTo = replyTo,
                    replyToUri = route.replyToUri,
                    langs = current.selectedLangs,
                    audience = current.audience,
                    quote = quote,
                    external = external,
                    video = current.video?.readyEmbed(),
                    ownedCopyUris = ownedCopies,
                    draftId = current.draftId,
                ),
            )
            setState { copy(submitStatus = ComposerSubmitStatus.Success) }
            sendEffect(ComposerEffect.Submitted)
        }

        /**
         * Open the post at [uri] for editing: the editor checks it can still be
         * edited, then the text field and languages take the post's own.
         */
        private fun launchEditLoad(uri: String) {
            viewModelScope.launch {
                postEditor
                    .load(uri)
                    .onSuccess { post ->
                        textFieldState.setTextAndPlaceCursorAtEnd(post.text)
                        setState {
                            copy(
                                editLoad = EditLoadStatus.Ready(post),
                                // Empty stays null rather than an empty pick, so the
                                // language line reads as for any post with none chosen.
                                selectedLangs = post.langs.takeIf { it.isNotEmpty() }?.toImmutableList(),
                            )
                        }
                    }.onFailure { throwable ->
                        val reason = (throwable as? ComposerError.EditNotAllowed)?.reason ?: EditBlockReason.NotFound
                        setState { copy(editLoad = EditLoadStatus.Unavailable(reason)) }
                    }
            }
        }

        /**
         * Save the edit. Unlike a new post, the composer waits: the edit is only
         * done once Bluesky serves it, and a rejected edit has to say so here,
         * where the text can still be changed or the edit given up.
         */
        private fun handleSaveEdit() {
            val current = uiState.value
            val post = (current.editLoad as? EditLoadStatus.Ready)?.post ?: return
            val text = textFieldState.text.toString()
            val inFlight = current.submitStatus.isBusy || current.submitStatus is ComposerSubmitStatus.Success
            if (inFlight || current.isOverLimit) return
            // A post with media, a link card or a quote may have no text.
            if (text.isBlank() && !post.hasEmbed) return
            setState { copy(submitStatus = ComposerSubmitStatus.Submitting) }
            viewModelScope.launch {
                postEditor
                    .save(post, text, current.selectedLangs ?: emptyList())
                    .onSuccess {
                        setState { copy(submitStatus = ComposerSubmitStatus.Success) }
                        sendEffect(ComposerEffect.NavigateBack)
                    }.onFailure { throwable ->
                        val error = throwable as? ComposerError ?: ComposerError.RecordCreationFailed(throwable)
                        setState { copy(submitStatus = ComposerSubmitStatus.Error(error)) }
                        sendEffect(ComposerEffect.ShowError(error))
                    }
            }
        }

        private fun handleRetryParentLoad() {
            val uri = uiState.value.replyToUri ?: return
            // Ignore retry if already loading.
            if (uiState.value.replyParentLoad is ParentLoadStatus.Loading) return
            launchParentFetch(uri)
        }

        private fun launchParentFetch(rawUri: String) {
            setState { copy(replyParentLoad = ParentLoadStatus.Loading) }
            viewModelScope.launch {
                val result = parentFetchSource.fetchParent(AtUri(rawUri))
                result.fold(
                    onSuccess = { post ->
                        setState { copy(replyParentLoad = ParentLoadStatus.Loaded(post)) }
                        // Threadgate defence: if the gate changed since the user
                        // tapped reply, tell them once. canSubmit also blocks the
                        // send so a queued submit can't slip through.
                        if (!post.canViewerReply) {
                            sendEffect(ComposerEffect.ShowError(ComposerError.ReplyNotAllowed))
                        }
                    },
                    onFailure = { throwable ->
                        val cause = (throwable as? ComposerError) ?: ComposerError.RecordCreationFailed(throwable)
                        setState { copy(replyParentLoad = ParentLoadStatus.Failed(cause)) }
                    },
                )
            }
        }

        private fun handleRetryQuoteLoad() {
            val uri = uiState.value.quotePostUri ?: return
            // Ignore retry if already loading.
            if (uiState.value.quotePostLoad is QuoteLoadStatus.Loading) return
            launchQuoteFetch(uri)
        }

        private fun handleRemoveQuote() {
            // Detach the quote without touching the reply context or text.
            setState { copy(quotePostUri = null, quotePostLoad = null) }
        }

        /** Manual dismiss of the link card: clear it, cancel any fetch, keep the URL memoized. */
        private fun handleRemoveExternalLink() {
            externalFetchJob?.cancel()
            cardedLinkText = null
            // Note: not forgetting the URL from the scanner — a manual dismiss
            // should stay dismissed while the URL remains in the text.
            setState { copy(externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
        }

        /**
         * A KLIPY GIF was picked. It takes the single external-embed slot, so
         * clear any auto-detected link card + its in-flight fetch (the scanner is
         * also suppressed while [ComposerState.pickedGif] is set). A GIF and
         * images can't coexist; the add-image affordance is disabled meanwhile.
         */
        private fun handleGifPicked(media: KlipyMediaUi) {
            // GIF XOR images — the UI disables the GIF chip while photos exist;
            // this is the defensive backstop, symmetric with handleAddAttachments.
            if (uiState.value.attachments.isNotEmpty()) return
            if (uiState.value.video != null) return
            externalFetchJob?.cancel()
            // Forget the carded URL (non-memoizing, like the images-XOR clear) so
            // removing the GIF later re-detects and restores the card.
            cardedLinkText?.let { externalLinkScanner.forget(it) }
            cardedLinkText = null
            setState { copy(pickedGif = media, externalLink = ExternalLinkStatus.Idle, restoredLink = null) }
        }

        /**
         * Attach [uri] and start uploading it immediately.
         *
         * Attaching a video clears photos, a GIF and any link card: a post
         * carries one video or up to four images, never both. The clear is
         * announced via [ComposerEffect.ShowMessage] rather than done silently
         * — a user who picked six items and sees one appear cannot otherwise
         * tell a deliberate constraint from a bug.
         */
        private fun handleVideoPicked(uri: android.net.Uri) {
            val previous = uiState.value
            val displaced =
                previous.attachments.isNotEmpty() ||
                    previous.pickedGif != null ||
                    previous.restoredLink != null ||
                    previous.externalLink != ExternalLinkStatus.Idle

            externalFetchJob?.cancel()
            // Non-memoizing, like the images-XOR clear, so removing the video
            // later re-detects a URL still present in the text.
            cardedLinkText?.let { externalLinkScanner.forget(it) }
            cardedLinkText = null

            setState {
                copy(
                    video = ComposerVideo(uri = uri),
                    attachments = persistentListOf(),
                    pickedGif = null,
                    externalLink = ExternalLinkStatus.Idle,
                    restoredLink = null,
                    altEditTarget = null,
                )
            }

            if (displaced) {
                sendEffect(ComposerEffect.VideoReplacedOtherMedia)
            }
            startVideoUpload(uri)
        }

        private fun handleRemoveVideo() {
            videoUploadJob?.cancel()
            videoUploadJob = null
            _videoProgress.value = null
            setState { copy(video = null) }
            // A URL still in the text can re-detect its card now the video is
            // gone; removal doesn't change text, so re-scan explicitly.
            externalLinkScanner.scan(textFieldState.text.toString())
        }

        private fun handleRetryVideoUpload() {
            val uri = uiState.value.video?.uri ?: return
            _videoProgress.value = null
            setState {
                copy(video = video?.copy(stage = ComposerVideoStage.CheckingLimits, error = null, embed = null))
            }
            startVideoUpload(uri)
        }

        /**
         * Reuse the image alt editor for the video.
         *
         * The editor is index-addressed for the gallery, so the video borrows a
         * sentinel index rather than growing a second editor. One editor, one
         * set of behaviours to keep working.
         */
        private fun handleOpenVideoAltEditor() {
            if (uiState.value.video == null) return
            setState { copy(altEditTarget = VIDEO_ALT_EDIT_TARGET) }
        }

        private fun handleSetVideoAlt(text: String) {
            setState { copy(video = video?.copy(alt = text)) }
        }

        /**
         * Collect the pipeline into state.
         *
         * Scoped to [viewModelScope], so discarding the composer cancels the
         * transcode and any in-flight request without a bespoke cancel path —
         * the repository's flow is cold and cancellation-aware. No server-side
         * cleanup is issued for an abandoned upload: the job expires on its own,
         * and inventing a cancel request would add a failure mode without
         * removing one.
         */
        private fun startVideoUpload(uri: android.net.Uri) {
            videoUploadJob?.cancel()
            videoUploadJob =
                videoUploadRepository
                    .upload(uri)
                    .onEach { state ->
                        // Guard against a late emission from a job whose video
                        // was already removed or replaced.
                        if (uiState.value.video?.uri == uri) {
                            _videoProgress.value = state.stageProgress()
                            setState { copy(video = video?.withUploadState(state)) }
                        }
                    }.catch { cause ->
                        Timber.tag(TAG).w(cause, "video upload flow failed")
                        if (uiState.value.video?.uri == uri) {
                            _videoProgress.value = null
                            setState {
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
                    }.launchIn(viewModelScope)
        }

        private fun handleRemoveGif() {
            // A GIF that came with a draft is shown through the same card.
            setState { copy(pickedGif = null, restoredLink = restoredLink?.takeUnless { it.isGif }) }
            // A URL still in the text can re-detect its card now that the GIF is
            // gone; removal doesn't change text, so re-scan explicitly (mirrors
            // handleRemoveAttachment).
            externalLinkScanner.scan(textFieldState.text.toString())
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
            setState { copy(externalLink = ExternalLinkStatus.Loading(url)) }
            externalFetchJob =
                viewModelScope.launch {
                    val preview = externalLinkMetadataRepository.fetch(url)
                    // Check-and-set atomically against the *current* state (this read
                    // is across the fetch suspension, so it must reflect any change —
                    // e.g. images attached or the card dismissed meanwhile).
                    setState {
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
            setState { copy(quotePostLoad = QuoteLoadStatus.Loading) }
            quoteFetchJob =
                viewModelScope.launch {
                    val result = quotePostFetcher.fetchQuote(AtUri(rawUri))
                    result.fold(
                        onSuccess = { post ->
                            if (pasteLinkText != null && !post.canViewerQuote) {
                                // Paste of a quote-gated post: reject the attach, keep the
                                // pasted URL as plain text, and tell the user once.
                                setState { copy(quotePostUri = null, quotePostLoad = null) }
                                sendEffect(ComposerEffect.ShowError(ComposerError.QuoteNotAllowed))
                            } else {
                                setState { copy(quotePostLoad = QuoteLoadStatus.Loaded(post)) }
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
                            setState { copy(quotePostLoad = QuoteLoadStatus.Failed(cause)) }
                            // On a paste failure the URL is intentionally left in the text
                            // (the Failed tile offers retry); nothing to strip.
                        },
                    )
                }
        }

        /** Remove the first occurrence of [linkText] (and a single trailing space) from the field. */
        private fun stripQuoteLinkFromText(linkText: String) {
            val current = textFieldState.text.toString()
            val idx = current.indexOf(linkText)
            if (idx < 0) return
            var end = idx + linkText.length
            if (end < current.length && current[end] == ' ') end += 1
            textFieldState.edit { replace(idx, end, "") }
        }

        /**
         * Save the composer as a draft: a new one, or an update when it came
         * from a draft. A reply can't be saved (a draft has no reply target).
         * The composer is frozen while the save runs, so what is saved is what
         * was on screen; a failure unfreezes it with everything intact.
         *
         * @param thenOpen Load this draft once the save has succeeded, instead
         *   of closing the composer. Not loaded when the save fails.
         */
        private fun handleSaveDraft(thenOpen: SavedDraft?) {
            val current = uiState.value
            if (current.replyToUri != null) return
            val text = textFieldState.text.toString()
            val content = current.toDraftContent(text)
            if (!content.hasSomethingToSave()) {
                thenOpen?.let(::handleDraftPicked)
                return
            }
            if (GraphemeCounter.count(text) > DraftRepository.MAX_GRAPHEMES) {
                sendEffect(ComposerEffect.ShowDraftError(DraftError.TooLong))
                return
            }
            setState { copy(submitStatus = ComposerSubmitStatus.SavingDraft) }
            viewModelScope.launch {
                draftRepository
                    .save(content = content, draftId = current.draftId, dropOtherDeviceMedia = current.dropOtherDeviceMedia)
                    .onSuccess { id ->
                        setState {
                            copy(
                                submitStatus = ComposerSubmitStatus.Idle,
                                draftId = id,
                                loadedDraft = content,
                                // The save applied the removal, and dropped any
                                // image the draft named that is no longer here.
                                dropOtherDeviceMedia = false,
                                draftMedia = draftMedia.afterSave(content.attachments.size),
                            )
                        }
                        // Saved on the way to another draft: stay open and load
                        // it. Otherwise the save was the goodbye.
                        if (thenOpen != null) handleDraftPicked(thenOpen) else sendEffect(ComposerEffect.DraftSaved)
                    }.onFailure { failure ->
                        setState { copy(submitStatus = ComposerSubmitStatus.Idle) }
                        sendEffect(ComposerEffect.ShowDraftError(failure as? DraftError ?: DraftError.Failed(failure)))
                    }
            }
        }

        /**
         * Replace everything the composer holds with [draft]'s content. The
         * caller has already asked the user about any unsaved content.
         *
         * The draft's images belong to the draft, not the composer: they are
         * not added to [ownedCopyUris], so removing one or closing the composer
         * leaves the draft's files alone.
         */
        private fun handleDraftPicked(draft: SavedDraft) {
            val content = draft.content ?: return
            if (uiState.value.replyToUri != null) return

            externalFetchJob?.cancel()
            // A quote still loading belongs to the content being replaced; left
            // running, it would land on the draft as a quote it never had.
            quoteFetchJob?.cancel()
            videoUploadJob?.cancel()
            videoUploadJob = null
            _videoProgress.value = null
            cardedLinkText = null
            // The composer's own shared or pasted copies are being replaced.
            deleteOwnedCopies()

            val restoredLink = content.linkUri?.let { RestoredLink(uri = it, isGif = isGifExternalUri(it)) }
            // State before text: the text change runs the link scanners, which
            // must already see the draft's quote and link as taken.
            setState {
                copy(
                    attachments = content.attachments,
                    selectedLangs = content.langs,
                    audience = content.audience,
                    quotePostUri = content.quote?.uri?.raw,
                    quotePostLoad = null,
                    externalLink = ExternalLinkStatus.Idle,
                    pickedGif = null,
                    video = null,
                    altEditTarget = null,
                    submitStatus = ComposerSubmitStatus.Idle,
                    draftId = draft.id,
                    loadedDraft = content,
                    restoredLink = restoredLink,
                    draftMedia = draft.media,
                    dropOtherDeviceMedia = false,
                )
            }
            textFieldState.setTextAndPlaceCursorAtEnd(content.text)
            content.quote?.let { launchQuoteFetch(it.uri.raw) }
            // The preview is only decoration: the saved URL stays in
            // restoredLink whatever this fetch returns. A GIF needs none.
            restoredLink?.takeUnless { it.isGif }?.let { launchRestoredLinkPreview(it.uri) }
        }

        /**
         * The loaded draft was deleted from the list. Keep the text and
         * anything added in this session, drop the link to the draft and the
         * images that were deleted with it: what's left is simply unsaved.
         */
        private fun handleDraftDeleted(draftId: String) {
            if (uiState.value.draftId != draftId) return
            setState {
                // The draft's image files were deleted with it. An attachment
                // still pointing at one could be neither saved nor posted, so
                // those go too; images picked in this session stay.
                val deletedWithDraft = loadedDraft?.attachments.orEmpty()
                copy(
                    draftId = null,
                    loadedDraft = null,
                    attachments = attachments.filterNot { it in deletedWithDraft }.toImmutableList(),
                    altEditTarget = null,
                    draftMedia = DraftMedia.None,
                    dropOtherDeviceMedia = false,
                )
            }
        }

        /**
         * "Remove them": give up the images and video another device saved
         * with this draft. Nothing is sent yet; the next save drops them, and
         * from then on the draft can take this device's media and be posted.
         */
        private fun handleRemoveDraftMedia() {
            if (uiState.value.draftMedia !is DraftMedia.OnOtherDevice) return
            setState { copy(draftMedia = DraftMedia.None, dropOtherDeviceMedia = true) }
        }

        /** What a draft's media looks like once a save has gone through with [attachmentCount] images. */
        private fun DraftMedia.afterSave(attachmentCount: Int): DraftMedia =
            when (this) {
                // Kept as it was: the save sent the other device's media back untouched.
                is DraftMedia.OnOtherDevice -> this
                DraftMedia.None, is DraftMedia.OnThisDevice ->
                    if (attachmentCount > 0) DraftMedia.OnThisDevice(imageCount = attachmentCount, missingCount = 0) else DraftMedia.None
            }

        /** Like [launchExternalFetch], but a failed or empty fetch never drops the link itself. */
        private fun launchRestoredLinkPreview(url: String) {
            externalFetchJob?.cancel()
            setState { copy(externalLink = ExternalLinkStatus.Loading(url)) }
            externalFetchJob =
                viewModelScope.launch {
                    val preview = externalLinkMetadataRepository.fetch(url)
                    setState {
                        when {
                            externalLink != ExternalLinkStatus.Loading(url) -> this
                            preview != null && restoredLink?.uri == url -> copy(externalLink = ExternalLinkStatus.Loaded(preview))
                            else -> copy(externalLink = ExternalLinkStatus.Idle)
                        }
                    }
                }
        }

        /** Something a draft can actually hold; a video alone is not saved. */
        private fun DraftContent.hasSomethingToSave(): Boolean = text.isNotBlank() || attachments.isNotEmpty() || quote != null || linkUri != null

        /**
         * What a link that came with a draft posts as: its preview when one
         * loaded, a GIF the way a picked GIF goes out, otherwise a card titled
         * with the URL.
         */
        private fun RestoredLink.toLinkPreview(status: ExternalLinkStatus): LinkPreview =
            when {
                isGif -> LinkPreview(uri = uri, title = GIF_EMBED_TITLE, description = "", imageUrl = uri)
                else -> (status as? ExternalLinkStatus.Loaded)?.preview ?: LinkPreview(uri = uri, title = uri, description = "", imageUrl = null)
            }

        /**
         * Submit is allowed iff:
         * - There's content (text, attachments, or a loaded quote — an empty-text
         *   quote post is valid because the embed itself is the content).
         * - We're not over the grapheme limit.
         * - Submission is currently `Idle` or `Error` (not in flight,
         *   not already succeeded).
         * - In reply mode, the parent has fully loaded and is replyable.
         * - In quote mode, the quote has fully loaded and is quotable.
         * - The post didn't come from a draft whose media is on another device.
         */
        private fun canSubmit(
            state: ComposerState,
            text: String,
        ): Boolean {
            val hasContent =
                text.isNotBlank() ||
                    state.attachments.isNotEmpty() ||
                    state.hasGif ||
                    state.quotePostLoad is QuoteLoadStatus.Loaded
            if (!hasContent) return false
            if (state.isOverLimit) return false
            // Posting deletes the draft, which would orphan images that only
            // exist on the device that saved them.
            if (state.draftMedia is DraftMedia.OnOtherDevice) return false
            // Gallery (>4 images, emitted as app.bsky.embed.gallery) requires
            // alt text on every photo. Images embeds (≤4) stay optional — no
            // regression to the existing image-post flow.
            if (state.isGalleryMissingAlt) return false
            val submitInFlight =
                state.submitStatus.isBusy ||
                    state.submitStatus is ComposerSubmitStatus.Success
            if (submitInFlight) return false
            // Reply mode requires the parent to be Loaded.
            val parentLoad = state.replyParentLoad
            if (state.replyToUri != null && parentLoad !is ParentLoadStatus.Loaded) return false
            // …and the threadgate must permit this viewer to reply. The appview
            // would reject the submit anyway; blocking here avoids the confusing
            // round-trip failure the launch gate exists to prevent.
            if (parentLoad is ParentLoadStatus.Loaded && !parentLoad.post.canViewerReply) return false
            // Quote mode requires the quote to be Loaded (the embed ref needs the
            // CID) and the postgate to permit this viewer to quote.
            val quoteLoad = state.quotePostLoad
            if (state.quotePostUri != null && quoteLoad !is QuoteLoadStatus.Loaded) return false
            if (quoteLoad is QuoteLoadStatus.Loaded && !quoteLoad.post.canViewerQuote) return false
            return true
        }

        /** Build the `app.bsky.embed.external` inputs for a picked KLIPY GIF. */
        private fun KlipyMediaUi.toLinkPreview(): LinkPreview =
            LinkPreview(
                uri = toExternalEmbedUri(),
                title = title ?: GIF_EMBED_TITLE,
                // No description — a GIF embed has no distinct copy, and repeating
                // the title renders as duplicated text in link-card fallback views.
                description = "",
                imageUrl = previewUrl,
            )

        companion object {
            /**
             * Sentinel [ComposerState.altEditTarget] for the video slot.
             * Negative so it can never collide with a gallery index.
             */
            const val VIDEO_ALT_EDIT_TARGET = -1

            private const val TAG = "ComposerVM"
            private const val GIF_EMBED_TITLE = "GIF"

            /** AT Protocol post-text limit per `app.bsky.richtext.facet.MAX_GRAPHEMES`. */
            const val MAX_GRAPHEMES = 300

            /**
             * Soft authoring cap on image attachments. Posts with 1–4 images
             * are emitted as `app.bsky.embed.images` and 5–10 as
             * `app.bsky.embed.gallery` (the repository chooses by count) — 10 is
             * the gallery soft limit (lexicon hard ceiling is 20). The picker's
             * `maxItems` and the add-attachment reducer both enforce this cap.
             */
            const val MAX_ATTACHMENTS = 10

            private const val GIF_MIME = "image/gif"

            /**
             * Per-post `langs` cap. Bluesky's official client lets
             * users attach up to 3 BCP-47 tags per post; we mirror
             * that in the picker (disabled checkboxes once 3 are
             * selected) and defensively in the reducer.
             */
            const val MAX_LANGS = 3

            /**
             * Debounce window for the typeahead query pipeline. 150ms
             * matches Bluesky's mobile clients' feel; below ~200ms
             * keeps the dropdown responsive, above ~100ms keeps the
             * API quiet during burst typing.
             */
            private val TYPEAHEAD_DEBOUNCE = 150.milliseconds
        }
    }

private fun CurrentAccount.toAuthorUi(): AuthorUi = AuthorUi(did = did, handle = handle, displayName = displayName, avatarUrl = avatarUrl)
