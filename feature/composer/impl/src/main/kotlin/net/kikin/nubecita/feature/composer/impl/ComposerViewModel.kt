package net.kikin.nubecita.feature.composer.impl

import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.posting.ThreadDraft
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.core.videoupload.VideoUploadRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.KlipyMediaUi
import net.kikin.nubecita.data.models.toExternalEmbedUri
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.composer.impl.data.ParentFetchSource
import net.kikin.nubecita.feature.composer.impl.data.QuotePostFetcher
import net.kikin.nubecita.feature.composer.impl.internal.ComposerPostEditor
import net.kikin.nubecita.feature.composer.impl.internal.canBeOpenedHere
import net.kikin.nubecita.feature.composer.impl.internal.toDraftContent
import net.kikin.nubecita.feature.composer.impl.state.AltEditTarget
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideo
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.FIRST_POST_ID
import net.kikin.nubecita.feature.composer.impl.state.ParentLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import net.kikin.nubecita.feature.composer.impl.state.canPost
import net.kikin.nubecita.feature.composer.impl.state.isBusy
import net.kikin.nubecita.feature.composer.impl.state.isEditing
import net.kikin.nubecita.feature.composer.impl.state.readyEmbed
import timber.log.Timber
import java.util.Collections
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/**
 * Presenter for the unified composer screen. Drives both new-post
 * and reply modes from one VM / one state machine, using only the
 * route's `replyToUri` argument to disambiguate.
 *
 * # Text-input ownership exception
 *
 * The composer holds a list of posts, a thread; each post's text
 * and selection live in that post's [ComposerPostEditor] as a Compose
 * `TextFieldState`, reached through [textFieldState]. The screen
 * Composable wires the `OutlinedTextField(state = ...)` overload
 * directly; the IME's writes are local to the field and never
 * round-trip through `handleEvent` / `setState`. Each editor observes
 * its field via `snapshotFlow` and uses each snapshot to update the
 * post's grapheme count and over-limit flag, to run the paste-a-link
 * scanners, and to report the active `@`-mention token, which feeds
 * this VM's typeahead pipeline.
 *
 * # Thread-wide vs per-post
 *
 * Everything that belongs to one post — its text field, media, link
 * card and quote, and the jobs that serve them — lives in its
 * [ComposerPostEditor]. This VM keeps the thread-wide logic (languages,
 * audience, reply target, drafts, edit mode, submit, typeahead, the
 * alt-editor target), the list of editors (add, remove, move, which post is
 * active) and routes events: toolbar events to the active post's editor,
 * events from a post's own row to that post's. `editors` and
 * [ComposerState.posts] always hold the same ids in the same order, and
 * [ComposerState.activePostId] always names one of them.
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
 * - `init` also creates the first post's editor, starts its
 *   `snapshotFlow` collector, and launches the typeahead
 *   `MutableSharedFlow` pipeline (debounce 150ms →
 *   distinctUntilChanged → mapLatest).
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
 * V1 does NOT survive process death. Neither the posts' text fields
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
                    posts = persistentListOf(ComposerPostState(id = FIRST_POST_ID, quotePostUri = route.quotePostUri)),
                    activePostId = FIRST_POST_ID,
                    replyToUri = route.replyToUri,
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

        private val editorDeps =
            ComposerPostEditor.Deps(
                quotePostFetcher = quotePostFetcher,
                externalLinkMetadataRepository = externalLinkMetadataRepository,
                videoUploadRepository = videoUploadRepository,
                sharedMediaStore = sharedMediaStore,
                applicationScope = applicationScope,
            )

        /** One editor per post, in the order of [ComposerState.posts]. */
        private val editors = mutableListOf<ComposerPostEditor>()

        private val activeEditor: ComposerPostEditor
            get() = editor(uiState.value.activePost.id)

        /**
         * The active post's text and selection. The first post's field is
         * seeded, in precedence order: with `@handle ` (cursor after it) when
         * [ComposerRoute.mentionHandle] is set — composing from another user's
         * profile; else with [ComposerRoute.sharedText] verbatim when a
         * link/text was shared into Nubecita via the Android share target (a
         * seeded URL then auto-cards through the existing
         * `ExternalLinkDetector`); else empty. The `@handle` token resolves to
         * a mention facet on submit via the shared FacetExtractor. The screen's
         * `OutlinedTextField(state = textFieldState)` reads and writes
         * directly; the IME never round-trips through the VM reducer. See
         * class Kdoc for the rationale.
         */
        val textFieldState: TextFieldState
            get() = activeEditor.textFieldState

        /**
         * The text and selection of the post [postId]. A post that is already gone
         * (a frame composed from state a step behind the ViewModel's) gets a
         * detached empty field rather than a crash.
         */
        fun textFieldState(postId: String): TextFieldState = editorOrNull(postId)?.textFieldState ?: TextFieldState()

        /**
         * The active post's video-stage completion fraction, or null for
         * stages that have none. Deliberately NOT part of [ComposerState]: see
         * [ComposerPostEditor.videoProgress].
         */
        val videoProgress: StateFlow<Float?>
            get() = activeEditor.videoProgress

        /** [videoProgress] for the post [postId]; null throughout once that post is gone. */
        fun videoProgress(postId: String): StateFlow<Float?> = editorOrNull(postId)?.videoProgress ?: NO_PROGRESS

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
         * active post's editor reports its `@`-mention token on every
         * text/selection change, and [PostHost.onMentionQuery] emits it here;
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

        init {
            editors +=
                newEditor(
                    postId = FIRST_POST_ID,
                    initialText =
                        route.mentionHandle
                            ?.trim()
                            ?.removePrefix("@")
                            ?.takeIf { it.isNotBlank() }
                            ?.let { "@$it " }
                            ?: route.sharedText?.takeIf { it.isNotBlank() }
                            ?: "",
                )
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
            uiState.value.activePost.quotePostUri?.let { uri ->
                activeEditor.fetchQuote(uri)
            }
            route.editPostUri?.let(::launchEditLoad)

            // Shared image (Android share target): resolve the app-owned copy into
            // an attachment. A gone/unreadable copy resolves to null → the composer
            // opens text-only (graceful missing-file), never crashes.
            route.sharedImageUri?.let { uriString -> activeEditor.attachSharedImage(uriString) }

            // Snapshot collector — drives the grapheme counter, the link
            // scanners and the typeahead query flow.
            activeEditor.start()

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
            // through (and is gated by canPost, which itself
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
                ComposerEvent.AddPost -> if (!submitInFlight) handleAddPost()
                is ComposerEvent.RemovePost -> if (!submitInFlight) handleRemovePost(event.postId)
                is ComposerEvent.ConfirmRemovePost -> if (!submitInFlight) removePost(event.postId)
                is ComposerEvent.MovePost -> if (!submitInFlight) handleMovePost(event.postId, event.up)
                is ComposerEvent.PostFocused -> activatePost(event.postId)
                is ComposerEvent.AddAttachments -> if (!submitInFlight && !mediaLocked) activeEditor.addAttachments(event.attachments)
                is ComposerEvent.PasteImages -> if (!submitInFlight && !mediaLocked) editorOrNull(event.postId)?.pasteImages(event)
                is ComposerEvent.RemoveAttachment -> if (!submitInFlight) editorOrNull(event.postId)?.removeAttachment(event.index)
                is ComposerEvent.MoveAttachment -> if (!submitInFlight) editorOrNull(event.postId)?.moveAttachment(event.from, event.to)
                is ComposerEvent.OpenAltEditor -> if (!submitInFlight) handleOpenAltEditor(event.postId, event.index)
                ComposerEvent.CloseAltEditor -> handleCloseAltEditor()
                is ComposerEvent.SetAltText -> if (!submitInFlight) editorOrNull(event.postId)?.setAltText(event.index, event.text)
                ComposerEvent.Submit -> handleSubmit()
                ComposerEvent.RetryParentLoad -> if (!submitInFlight) handleRetryParentLoad()
                is ComposerEvent.RetryQuoteLoad -> if (!submitInFlight) editorOrNull(event.postId)?.retryQuoteLoad()
                is ComposerEvent.RemoveQuote -> if (!submitInFlight) editorOrNull(event.postId)?.removeQuote()
                is ComposerEvent.RemoveExternalLink -> if (!submitInFlight) editorOrNull(event.postId)?.removeExternalLink()
                is ComposerEvent.GifPicked -> if (!submitInFlight && !mediaLocked) activeEditor.pickGif(event.media)
                is ComposerEvent.RemoveGif -> if (!submitInFlight) editorOrNull(event.postId)?.removeGif()
                is ComposerEvent.VideoPicked -> if (!submitInFlight && !mediaLocked) handleVideoPicked(event.uri)
                is ComposerEvent.RemoveVideo -> if (!submitInFlight) editorOrNull(event.postId)?.removeVideo()
                is ComposerEvent.RetryVideoUpload -> if (!submitInFlight) editorOrNull(event.postId)?.retryVideoUpload()
                is ComposerEvent.OpenVideoAltEditor -> if (!submitInFlight) handleOpenVideoAltEditor(event.postId)
                is ComposerEvent.SetVideoAlt -> if (!submitInFlight) editorOrNull(event.postId)?.setVideoAlt(event.text)
                is ComposerEvent.TypeaheadResultClicked ->
                    if (!submitInFlight) activeEditor.insertMention(event.actor)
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

        /**
         * Add an empty post right after the active one, make it active and ask the
         * screen to focus it. `editors` and `posts` change together, in the same order.
         */
        private fun handleAddPost() {
            val current = uiState.value
            if (!current.canAddPost) return
            val index = current.posts.indexOfFirst { it.id == current.activePost.id } + 1
            val postId = UUID.randomUUID().toString()
            val editor = newEditor(postId = postId, initialText = "")
            editors.add(index, editor)
            setState {
                copy(
                    posts = posts.toMutableList().apply { add(index, ComposerPostState(id = postId)) }.toImmutableList(),
                    activePostId = postId,
                    typeahead = TypeaheadStatus.Idle,
                )
            }
            cancelTypeaheadQuery()
            editor.start()
            sendEffect(ComposerEffect.FocusPost(postId))
        }

        /** Delete the post [postId] at once when it is empty; otherwise ask first. */
        private fun handleRemovePost(postId: String) {
            val current = uiState.value
            if (current.posts.size <= 1) return
            val post = current.posts.firstOrNull { it.id == postId } ?: return
            val text = editorOrNull(postId)?.textFieldState?.text ?: ""
            if (post.hasContent(text)) {
                sendEffect(ComposerEffect.ShowRemovePostDialog(postId))
            } else {
                removePost(postId)
            }
        }

        /**
         * Drop the post [postId] and close its editor, which cancels its upload and
         * fetches and deletes the copies it owns. The one state write keeps
         * `activePostId` naming a post and the alt editor off a removed post. When
         * the active post goes, the one before it (or the new first post) takes
         * over with the cursor at the end. The last post stays.
         */
        private fun removePost(postId: String) {
            val current = uiState.value
            if (current.posts.size <= 1) return
            val index = current.posts.indexOfFirst { it.id == postId }
            if (index < 0) return
            val removed = editors.removeAt(index)
            val wasActive = current.activePost.id == postId
            val remaining =
                current.posts
                    .toMutableList()
                    .apply { removeAt(index) }
                    .toImmutableList()
            val nextActiveId = if (wasActive) remaining[(index - 1).coerceAtLeast(0)].id else current.activePost.id
            setState {
                copy(
                    posts = remaining,
                    activePostId = nextActiveId,
                    altEditTarget = altEditTarget?.takeUnless { it.postId == postId },
                    typeahead = if (wasActive) TypeaheadStatus.Idle else typeahead,
                )
            }
            removed.close()
            if (wasActive) {
                cancelTypeaheadQuery()
                editor(nextActiveId).textFieldState.edit { placeCursorAtEnd() }
                sendEffect(ComposerEffect.FocusPost(nextActiveId))
            }
        }

        /** Swap the post [postId] with its neighbour above ([up]) or below. Ignored at the ends. */
        private fun handleMovePost(
            postId: String,
            up: Boolean,
        ) {
            val posts = uiState.value.posts
            val index = posts.indexOfFirst { it.id == postId }
            if (index < 0) return
            val target = if (up) index - 1 else index + 1
            if (target !in posts.indices) return
            Collections.swap(editors, index, target)
            setState {
                copy(
                    posts =
                        this.posts
                            .toMutableList()
                            .apply { Collections.swap(this, index, target) }
                            .toImmutableList(),
                )
            }
        }

        /** Make the post [postId] active. Switching posts closes the typeahead and cancels its query. */
        private fun activatePost(postId: String) {
            val current = uiState.value
            if (current.activePostId == postId || current.posts.none { it.id == postId }) return
            setState { copy(activePostId = postId, typeahead = TypeaheadStatus.Idle) }
            cancelTypeaheadQuery()
        }

        /** The "" sentinel: `mapLatest` drops any query in flight and the pipeline settles on Idle. */
        private fun cancelTypeaheadQuery() {
            queryFlow.tryEmit("")
        }

        /** The live text of the post [postId]; empty once it is gone. */
        private fun postText(postId: String): CharSequence = editorOrNull(postId)?.textFieldState?.text ?: ""

        /** A fresh editor for the post [postId], bound to it through its own [ComposerPostEditor.Host]. */
        private fun newEditor(
            postId: String,
            initialText: String,
        ): ComposerPostEditor =
            ComposerPostEditor(
                id = postId,
                initialText = initialText,
                scope = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job])),
                deps = editorDeps,
                host = PostHost(postId),
            )

        private fun editor(postId: String): ComposerPostEditor = editors.first { it.id == postId }

        /** The editor of the post [postId], or null once that post is gone. */
        private fun editorOrNull(postId: String): ComposerPostEditor? = editors.firstOrNull { it.id == postId }

        /**
         * One post's window on the composer: its own state, plus the thread-wide
         * facts its editor needs. Finds its post by id on every call, never by a
         * position captured earlier: posts move.
         */
        private inner class PostHost(
            private val postId: String,
        ) : ComposerPostEditor.Host {
            override fun state(): ComposerPostState? = uiState.value.posts.firstOrNull { it.id == postId }

            override fun update(transform: (ComposerPostState) -> ComposerPostState) {
                setState { updatePost(postId, transform) }
            }

            override val isEditing: Boolean
                get() = uiState.value.isEditing

            override val isSubmitting: Boolean
                get() = uiState.value.submitStatus.isBusy

            override fun sendEffect(effect: ComposerEffect) {
                this@ComposerViewModel.sendEffect(effect)
            }

            override fun onMentionQuery(query: String?) {
                // The typeahead follows the active post.
                if (postId != uiState.value.activePostId) return
                if (query == null) {
                    // Synchronous Idle dismissal so the dropdown
                    // disappears immediately when the cursor leaves
                    // the active token. The "" sentinel below
                    // also cancels any in-flight query via
                    // mapLatest so a stale Suggestions write
                    // can't race in after the dismissal.
                    setState { copy(typeahead = TypeaheadStatus.Idle) }
                    queryFlow.tryEmit("")
                } else {
                    queryFlow.tryEmit(query)
                }
            }
        }

        override fun onCleared() {
            super.onCleared()
            // Composer dismissed (nav entry popped). Each editor deletes any
            // shared/pasted copy that was never published. The publish path
            // already took them (handed to the outgoing-post store) when the post
            // succeeded; the boot-time sweepOrphans() is the backstop for the
            // process-death case where this never runs.
            editors.forEach { it.close() }
        }

        private fun handleOpenAltEditor(
            postId: String,
            index: Int,
        ) {
            setState {
                val post = posts.firstOrNull { it.id == postId }
                if (post != null && index in post.attachments.indices) copy(altEditTarget = AltEditTarget(postId, index)) else this
            }
        }

        private fun handleCloseAltEditor() {
            setState { copy(altEditTarget = null) }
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
            // `replyToUri` is a full parent AT-URI carrying a third-
            // party DID. Per the repo's redaction policy (see
            // :core:auth DefaultXrpcClientProvider.redactDid + the
            // rkey-only postdetail logging), log just the rkey so a
            // future crash-reporter tree can't surface the full DID.
            // For diagnostics, "submitting in reply mode to <rkey>" is
            // sufficient — the parent identity is recoverable from
            // the navigation route argument if needed.
            Timber.tag(TAG).d(
                "handleSubmit() — posts=%d, replyToRkey=%s, submitStatus=%s",
                current.posts.size,
                current.replyToUri?.substringAfterLast('/') ?: "null",
                current.submitStatus::class.simpleName,
            )
            if (!current.canPost(::postText)) {
                Timber.tag(TAG).w("handleSubmit() blocked by canPost gate — no-op")
                return
            }

            // canPost guarantees Loaded when replyToUri/quotePostUri is set; the
            // `as?` keeps these safe (and concise) against any future state-ordering
            // change — a non-Loaded status resolves to null rather than throwing.
            val replyTo: ReplyRefs? =
                (current.replyParentLoad as? ParentLoadStatus.Loaded)?.post?.let {
                    ReplyRefs(parent = it.parentRef, root = it.rootRef)
                }

            // Hand the thread to the app-scoped store and close: it uploads in the
            // application scope, so the posts appear in the feed, the profile and
            // their thread right away, and a failure surfaces there (Retry /
            // Discard) rather than holding the composer open.
            outgoingPostStore.submitThread(
                ThreadDraft(
                    posts = current.posts.map { post -> post.toThreadPostContent(postText(post.id).toString()) },
                    replyTo = replyTo,
                    replyToUri = route.replyToUri,
                    langs = current.selectedLangs,
                    // Gates are for a new thread only: a reply carries none.
                    audience = if (current.replyToUri == null) current.audience else PostAudience.DEFAULT,
                    // The store owns these now and deletes them once the thread is
                    // sent or discarded; onCleared must not delete media the upload
                    // still needs. In post order.
                    ownedCopyUris = editors.flatMap { it.takeOwnedCopies() },
                    draftId = current.draftId,
                ),
            )
            setState { copy(submitStatus = ComposerSubmitStatus.Success) }
            sendEffect(ComposerEffect.Submitted)
        }

        /** What this post sends, with [text] as its text. */
        private fun ComposerPostState.toThreadPostContent(text: String): ThreadPostContent =
            ThreadPostContent(
                text = text,
                attachments = attachments.toList(),
                quote = (quotePostLoad as? QuoteLoadStatus.Loaded)?.post?.ref,
                // A picked GIF is posted through the external-embed slot (a KLIPY GIF
                // *is* an app.bsky.embed.external), taking precedence over any
                // auto-detected link card. It's mutually exclusive with attachments.
                external =
                    pickedGif?.toLinkPreview()
                        ?: restoredLink?.toLinkPreview(externalLink)
                        ?: (externalLink as? ExternalLinkStatus.Loaded)?.preview,
                video = video?.readyEmbed(),
            )

        /**
         * Open the post at [uri] for editing: the editor checks it can still be
         * edited, then the text field and languages take the post's own.
         */
        private fun launchEditLoad(uri: String) {
            viewModelScope.launch {
                postEditor
                    .load(uri)
                    .onSuccess { post ->
                        activeEditor.textFieldState.setTextAndPlaceCursorAtEnd(post.text)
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
            if (!current.canPost(::postText)) return
            val text = activeEditor.textFieldState.text.toString()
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

        /**
         * Attach [uri] to the active post and start uploading it immediately.
         *
         * Attaching a video clears photos, a GIF and any link card: a post
         * carries one video or up to four images, never both. The clear is
         * announced via [ComposerEffect.ShowMessage] rather than done silently
         * — a user who picked six items and sees one appear cannot otherwise
         * tell a deliberate constraint from a bug.
         *
         * The one state write spans the post and the thread-wide alt-editor
         * target, so it is done here; the editor does the side effects around it.
         */
        private fun handleVideoPicked(uri: Uri) {
            val editor = activeEditor
            val displaced = editor.clearForVideo()

            setState {
                updatePost(editor.id) {
                    it.copy(
                        video = ComposerVideo(uri = uri),
                        attachments = persistentListOf(),
                        pickedGif = null,
                        externalLink = ExternalLinkStatus.Idle,
                        restoredLink = null,
                    )
                }.copy(altEditTarget = null)
            }

            if (displaced) {
                sendEffect(ComposerEffect.VideoReplacedOtherMedia)
            }
            editor.startVideoUpload(uri)
        }

        /**
         * Reuse the image alt editor for the video.
         *
         * The editor is index-addressed for the gallery, so the video borrows a
         * sentinel index rather than growing a second editor. One editor, one
         * set of behaviours to keep working.
         */
        private fun handleOpenVideoAltEditor(postId: String) {
            if (uiState.value.posts
                    .firstOrNull { it.id == postId }
                    ?.video == null
            ) {
                return
            }
            setState { copy(altEditTarget = AltEditTarget(postId, VIDEO_ALT_EDIT_TARGET)) }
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
            val text = activeEditor.textFieldState.text.toString()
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
                                draftMedia = draftMedia.afterSave(content.posts.sumOf { it.attachments.size }),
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
         * The one state write spans the post and thread-wide fields, so it is
         * done here; the editor stops what the replaced content had running
         * before it, and sets the text and starts the draft's fetches after.
         */
        private fun handleDraftPicked(draft: SavedDraft) {
            val content = draft.content ?: return
            // TODO(nubecita-951m.7): open the whole thread.
            if (!draft.canBeOpenedHere) return
            val post = content.posts.firstOrNull() ?: return
            if (uiState.value.replyToUri != null) return

            val editor = activeEditor
            editor.clearForDraft()

            val restoredLink = post.linkUri?.let { RestoredLink(uri = it, isGif = isGifExternalUri(it)) }
            // State before text: the text change runs the link scanners, which
            // must already see the draft's quote and link as taken.
            setState {
                updatePost(editor.id) {
                    it.copy(
                        attachments = post.attachments,
                        quotePostUri = post.quote?.uri?.raw,
                        quotePostLoad = null,
                        externalLink = ExternalLinkStatus.Idle,
                        pickedGif = null,
                        video = null,
                        restoredLink = restoredLink,
                    )
                }.copy(
                    selectedLangs = content.langs,
                    audience = content.audience,
                    altEditTarget = null,
                    submitStatus = ComposerSubmitStatus.Idle,
                    draftId = draft.id,
                    loadedDraft = content,
                    draftMedia = draft.media,
                    dropOtherDeviceMedia = false,
                )
            }
            editor.showDraft(text = post.text, quoteUri = post.quote?.uri?.raw, restoredLink = restoredLink)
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
                val deletedWithDraft =
                    loadedDraft
                        ?.posts
                        ?.firstOrNull()
                        ?.attachments
                        .orEmpty()
                updatePost(activePostId) {
                    it.copy(attachments = it.attachments.filterNot { attachment -> attachment in deletedWithDraft }.toImmutableList())
                }.copy(
                    draftId = null,
                    loadedDraft = null,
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

        /** Something a draft can actually hold; a video alone is not saved. */
        private fun DraftContent.hasSomethingToSave(): Boolean = posts.any { it.text.isNotBlank() || it.attachments.isNotEmpty() || it.quote != null || it.linkUri != null }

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
             * Sentinel [AltEditTarget.index] for the video slot.
             * Negative so it can never collide with a gallery index.
             */
            const val VIDEO_ALT_EDIT_TARGET = -1

            private const val TAG = "ComposerVM"

            /** The progress of a post that is gone: none. */
            private val NO_PROGRESS: StateFlow<Float?> = MutableStateFlow<Float?>(null).asStateFlow()
            private const val GIF_EMBED_TITLE = "GIF"

            /** AT Protocol post-text limit per `app.bsky.richtext.facet.MAX_GRAPHEMES`. */
            const val MAX_GRAPHEMES = 300

            /**
             * AT Protocol post-text limit in UTF-8 bytes (`app.bsky.feed.post` `text`
             * maxLength), enforced alongside [MAX_GRAPHEMES]: a post of emoji can be
             * within 300 graphemes and still over 3,000 bytes.
             */
            const val MAX_TEXT_BYTES = 3000

            /**
             * Soft authoring cap on image attachments. Posts with 1–4 images
             * are emitted as `app.bsky.embed.images` and 5–10 as
             * `app.bsky.embed.gallery` (the repository chooses by count) — 10 is
             * the gallery soft limit (lexicon hard ceiling is 20). The picker's
             * `maxItems` and the add-attachment reducer both enforce this cap.
             */
            const val MAX_ATTACHMENTS = 10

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

/**
 * This state with [transform] applied to the post [postId]. Unchanged (the same
 * instance) when the post is gone or [transform] returns it as it was.
 */
private fun ComposerState.updatePost(
    postId: String,
    transform: (ComposerPostState) -> ComposerPostState,
): ComposerState {
    val index = posts.indexOfFirst { it.id == postId }
    if (index < 0) return this
    val current = posts[index]
    val updated = transform(current)
    if (updated === current) return this
    return copy(posts = posts.toMutableList().apply { this[index] = updated }.toImmutableList())
}
