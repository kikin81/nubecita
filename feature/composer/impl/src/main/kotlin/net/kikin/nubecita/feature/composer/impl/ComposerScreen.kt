package net.kikin.nubecita.feature.composer.impl

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.navigation.LocalNavHostWidth
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.image.PickedImage
import net.kikin.nubecita.core.image.rememberImagePicker
import net.kikin.nubecita.core.posting.BLUESKY_LANGUAGE_TAGS
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.savedListFocus
import net.kikin.nubecita.designsystem.spatial.LocalSpatialWorkspace
import net.kikin.nubecita.designsystem.spatial.WorkspaceToolbar
import net.kikin.nubecita.feature.composer.impl.internal.AltEditorLayer
import net.kikin.nubecita.feature.composer.impl.internal.AudiencePicker
import net.kikin.nubecita.feature.composer.impl.internal.ComposerCharacterCounter
import net.kikin.nubecita.feature.composer.impl.internal.ComposerCloseAction
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDialogAction
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDiscardDialog
import net.kikin.nubecita.feature.composer.impl.internal.ComposerEditNotice
import net.kikin.nubecita.feature.composer.impl.internal.ComposerFloatingToolbar
import net.kikin.nubecita.feature.composer.impl.internal.ComposerFocusRequest
import net.kikin.nubecita.feature.composer.impl.internal.ComposerPostActions
import net.kikin.nubecita.feature.composer.impl.internal.ComposerPostRow
import net.kikin.nubecita.feature.composer.impl.internal.ComposerReplyParentSection
import net.kikin.nubecita.feature.composer.impl.internal.ComposerSummaryLine
import net.kikin.nubecita.feature.composer.impl.internal.ComposerToolbarClearance
import net.kikin.nubecita.feature.composer.impl.internal.DraftMediaNotice
import net.kikin.nubecita.feature.composer.impl.internal.DraftsPicker
import net.kikin.nubecita.feature.composer.impl.internal.KlipyPicker
import net.kikin.nubecita.feature.composer.impl.internal.LanguagePicker
import net.kikin.nubecita.feature.composer.impl.internal.canSaveDraft
import net.kikin.nubecita.feature.composer.impl.internal.composerCloseAttempt
import net.kikin.nubecita.feature.composer.impl.internal.composerInContainer
import net.kikin.nubecita.feature.composer.impl.internal.counterContentDescription
import net.kikin.nubecita.feature.composer.impl.internal.draftsOpenAsPage
import net.kikin.nubecita.feature.composer.impl.internal.editBlockedMessage
import net.kikin.nubecita.feature.composer.impl.internal.hasContentToLose
import net.kikin.nubecita.feature.composer.impl.internal.isUnchangedDraft
import net.kikin.nubecita.feature.composer.impl.internal.postMenuSlot
import net.kikin.nubecita.feature.composer.impl.internal.removePostDialogActions
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.PasteRejection
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import net.kikin.nubecita.feature.composer.impl.state.canPost
import net.kikin.nubecita.feature.composer.impl.state.isBusy
import net.kikin.nubecita.feature.composer.impl.state.isEditing
import java.util.Locale

/**
 * Hilt-aware composer screen. Owns:
 *
 * 1. State collection from [ComposerViewModel.uiState] via
 *    `collectAsStateWithLifecycle()` — pauses collection while the
 *    screen is off-screen so background recompositions don't fire.
 * 2. The single `effects` collector (one [LaunchedEffect]) that
 *    surfaces snackbars + dismissal callbacks — per the MVI
 *    convention every screen has exactly one collector.
 * 3. The post the ViewModel asked to focus ([ComposerEffect.FocusPost]),
 *    held until that post's row has focused it, and the post waiting on
 *    the delete-post confirmation ([ComposerEffect.ShowRemovePostDialog]).
 *    On entry [ComposerScreenContent] focuses the active post itself, so
 *    the IME opens without a tap.
 *
 * Delegates rendering to [ComposerScreenContent] which previews and
 * screenshot tests can call directly with fixture inputs (no
 * ViewModel, no Hilt graph).
 *
 * Suppresses [compose:vm-forwarding-check] (ktlint) and
 * [ComposeViewModelForwarding] (slack compose-lints 1.5.0+, the
 * Android Lint counterpart). The Stateful Screen / Stateless Content
 * split is the project's standard MVI pattern (CLAUDE.md §MVI
 * conventions): `ComposerScreen` owns the VM, observes state, and
 * delegates rendering to `ComposerScreenContent` which takes typed
 * state + callbacks. compose-lints 1.5.0 broadened the rule to trace
 * through any callback expression that captures the VM — including
 * remembered lambdas like the ones below — making the pattern
 * unsuppressible without ripping out the Root/Content split across
 * every screen. Same Root/Content forwarding-suppress as the other MVI
 * screens. Revisit if a project-wide refactor away from Root/Content
 * is ever scoped.
 */
@Suppress("ktlint:compose:vm-forwarding-check", "ComposeViewModelForwarding")
@Composable
internal fun ComposerScreen(
    onNavigateBack: () -> Unit,
    onSubmit: () -> Unit,
    viewModel: ComposerViewModel,
    modifier: Modifier = Modifier,
) {
    val stateHolder = viewModel.uiState.collectAsStateWithLifecycle()
    val state by stateHolder
    val snackbarHostState = remember { SnackbarHostState() }

    // Pre-resolve snackbar copy at composition time so locale + dark-mode
    // changes participate in recomposition (lint:
    // LocalContextGetResourceValueCall). Matches the established pattern
    // in feature/feed/impl/.../FeedScreen.kt and
    // feature/postdetail/impl/.../PostDetailScreen.kt — every error is a
    // typed ComposerError variant resolved through a `when` against a
    // pre-resolved string. The `composer_error_upload_failed` template
    // is kept un-formatted so the collector can interpolate the
    // attachment ordinal at emission time without re-tripping the lint.
    val networkErrorMessage = stringResource(R.string.composer_error_network)
    val unauthorizedErrorMessage = stringResource(R.string.composer_error_unauthorized)
    val parentNotFoundErrorMessage = stringResource(R.string.composer_error_parent_not_found)
    val replyNotAllowedErrorMessage = stringResource(R.string.composer_error_reply_not_allowed)
    val quoteNotAllowedErrorMessage = stringResource(R.string.composer_error_quote_not_allowed)
    val genericErrorMessage = stringResource(R.string.composer_error_generic)
    val editChangedMessage = stringResource(R.string.composer_edit_error_changed)
    val editNotConfirmedMessage = stringResource(R.string.composer_edit_error_not_confirmed)
    val editGenericMessage = stringResource(R.string.composer_edit_error_generic)
    // Remembered so typing doesn't rebuild it; keyed on the resources so a
    // locale change does.
    val resources = LocalResources.current
    val editBlockedMessages = remember(resources) { EditBlockReason.entries.associateWith { resources.getString(editBlockedMessage(it)) } }
    val uploadFailedTemplate = stringResource(R.string.composer_error_upload_failed)
    val audienceSaveErrorMessage = stringResource(R.string.composer_audience_save_error)
    val videoReplacedMediaMessage = stringResource(R.string.composer_video_replaces_other_media)
    val pasteUnreadableMessage = stringResource(R.string.composer_paste_unreadable)
    val pasteGifMessage = stringResource(R.string.composer_paste_gif)
    val pasteLimitMessage = stringResource(R.string.composer_paste_limit_reached)
    val pasteOtherMediaMessage = stringResource(R.string.composer_paste_other_media)
    val draftErrorMessage = stringResource(R.string.composer_draft_error_generic)
    val draftLimitMessage = stringResource(R.string.composer_draft_error_limit)
    val draftTooLongMessage = stringResource(R.string.composer_draft_error_too_long)
    val draftChangedElsewhereMessage = stringResource(R.string.composer_draft_error_changed_elsewhere)

    // Stabilize the unstable lambda params via rememberUpdatedState so
    // the LaunchedEffect's restart key (Unit) doesn't capture a stale
    // reference if the composer screen is composed with new callbacks.
    // The Compose-ktlint rule `lambda-param-in-effect` enforces this.
    val currentOnNavigateBack by rememberUpdatedState(onNavigateBack)
    val currentOnSubmit by rememberUpdatedState(onSubmit)

    // The host Activity (not the composer route / LocalLifecycleOwner) owns the
    // scope for the post-publish in-app review request, so it survives this
    // screen popping on success (design D3). Non-null in the app, like the
    // paywall purchase flow; null in previews/tests, where the request is skipped.
    val reviewActivity = LocalActivity.current as? ComponentActivity

    // Stabilize the VM-event lambdas that wire ComposerScreenContent.
    // Text input no longer dispatches an event — the IME writes
    // directly to viewModel.textFieldState, observed by the VM via
    // snapshotFlow. Eliminating the value/onValueChange round-trip
    // is the entire reason for the TextFieldState migration; see
    // ComposerViewModel's Kdoc for the rationale.
    val onSubmit =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.Submit) }
        }
    val onAddAttachments =
        remember(viewModel) {
            { picked: List<PickedImage> ->
                // Map the neutral `:core:image` picker result onto the
                // composer's own attachment model at this boundary —
                // `:core:image` carries no posting knowledge.
                viewModel.handleEvent(
                    ComposerEvent.AddAttachments(
                        picked.map { ComposerAttachment(uri = it.uri, mimeType = it.mimeType) },
                    ),
                )
            }
        }
    val onCloseAltEditor =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.CloseAltEditor) }
        }
    val onSetAltText =
        remember(viewModel) {
            { postId: String, index: Int, text: String -> viewModel.handleEvent(ComposerEvent.SetAltText(postId, index, text)) }
        }
    val onSuggestionClick =
        remember(viewModel) {
            { actor: ActorUi ->
                viewModel.handleEvent(ComposerEvent.TypeaheadResultClicked(actor))
            }
        }
    val onRetryParentLoad =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RetryParentLoad) }
        }
    val onSetVideoAlt =
        remember(viewModel) {
            { postId: String, text: String -> viewModel.handleEvent(ComposerEvent.SetVideoAlt(postId, text)) }
        }
    val onAddPost =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.AddPost) }
        }
    // Each post's row names itself in what it sends, so one set serves every row.
    val postActions =
        remember(viewModel) {
            ComposerPostActions(
                onFocused = { postId -> viewModel.handleEvent(ComposerEvent.PostFocused(postId)) },
                onMove = { postId, up -> viewModel.handleEvent(ComposerEvent.MovePost(postId, up)) },
                onRemove = { postId -> viewModel.handleEvent(ComposerEvent.RemovePost(postId)) },
                onPasteImages = { postId, uris, grantHolder ->
                    viewModel.handleEvent(ComposerEvent.PasteImages(postId, uris, grantHolder))
                },
                onRemoveAttachment = { postId, index -> viewModel.handleEvent(ComposerEvent.RemoveAttachment(postId, index)) },
                onMoveAttachment = { postId, from, to -> viewModel.handleEvent(ComposerEvent.MoveAttachment(postId, from, to)) },
                onOpenAltEditor = { postId, index -> viewModel.handleEvent(ComposerEvent.OpenAltEditor(postId, index)) },
                onRetryQuoteLoad = { postId -> viewModel.handleEvent(ComposerEvent.RetryQuoteLoad(postId)) },
                onRemoveQuote = { postId -> viewModel.handleEvent(ComposerEvent.RemoveQuote(postId)) },
                onRemoveExternalLink = { postId -> viewModel.handleEvent(ComposerEvent.RemoveExternalLink(postId)) },
                onRemoveGif = { postId -> viewModel.handleEvent(ComposerEvent.RemoveGif(postId)) },
                onRemoveVideo = { postId -> viewModel.handleEvent(ComposerEvent.RemoveVideo(postId)) },
                onRetryVideoUpload = { postId -> viewModel.handleEvent(ComposerEvent.RetryVideoUpload(postId)) },
                onEditVideoAlt = { postId -> viewModel.handleEvent(ComposerEvent.OpenVideoAltEditor(postId)) },
            )
        }
    val textFieldStateOf = remember(viewModel) { { postId: String -> viewModel.textFieldState(postId) } }
    val videoProgressOf = remember(viewModel) { { postId: String -> viewModel.videoProgress(postId) } }
    // The post whose field the ViewModel asked to focus (FocusPost), until its
    // row has done it. State, not a one-off call: the row may not be composed
    // yet when the request arrives (a post just added).
    var focusRequest by remember { mutableStateOf<ComposerFocusRequest?>(null) }
    // Every request is new, so a repeat for the same post restarts the row's
    // effect. Read only by the effect collector, never in composition.
    var focusSerial by remember { mutableIntStateOf(0) }
    val onFocusPostComplete =
        remember { { request: ComposerFocusRequest -> if (focusRequest == request) focusRequest = null } }
    // The post waiting on the delete-post confirmation. rememberSaveable like the
    // other dialogs, so recreation keeps it up.
    var postAwaitingRemoval by rememberSaveable { mutableStateOf<String?>(null) }

    // Discard-confirmation gate. The composer is a transient, in-progress
    // surface — leaving it (back-press or toolbar X) while the draft has
    // content would otherwise drop unsent text. `attemptClose` is the
    // single entry point both surfaces route through:
    //
    //  - Submitting   → swallow the close attempt entirely. Back-press
    //    propagating to NavDisplay would tear down the composer mid-
    //    submit on Compact, which the spec explicitly forbids (the X
    //    button is also disabled while submitting).
    //  - hasContent   → show the discard confirmation dialog. The user
    //    has to acknowledge that work is being thrown away.
    //  - empty        → close immediately. No prompt for an empty draft.
    //
    // Dialog visibility is local Compose state, not VM state — the VM is
    // the source of truth for `attachments` / `textFieldState` /
    // `submitStatus`, but the dialog is pure UI mode (per the
    // unified-composer design.md "transient — not stored in state" note).
    // `rememberSaveable` so process death + recreate restores the dialog
    // mid-confirmation.
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }
    // Language-picker visibility. rememberSaveable so process death +
    // recreate restores the open picker mid-selection — same shape as
    // showDiscardDialog above. The picker's *draft* selection lives
    // inside LanguagePicker via its own rememberSaveable.
    var showPicker by rememberSaveable { mutableStateOf(false) }
    // Audience-picker visibility — same shape as showPicker; the draft lives
    // inside AudiencePicker via its own rememberSaveable.
    var showAudiencePicker by rememberSaveable { mutableStateOf(false) }
    // KLIPY GIF-picker visibility — same shape; KlipyPicker owns its own VM.
    var showGifPicker by rememberSaveable { mutableStateOf(false) }
    // Drafts-list visibility — same shape; DraftsPicker owns its own VM.
    var showDraftsPicker by rememberSaveable { mutableStateOf(false) }
    // The draft picked while the composer holds unsaved content, waiting on the
    // replace dialog. Plain remember: a SavedDraft isn't saveable, and the
    // activity handles its own configuration changes, so a fold keeps it.
    var draftAwaitingReplace by remember { mutableStateOf<SavedDraft?>(null) }
    // Every post's text, as the draft predicates below read it.
    val textOf = remember(viewModel) { { postId: String -> viewModel.textFieldState(postId).text } }
    // Created once and read through the state holder rather than keyed on the
    // state, which changes on every keystroke (the grapheme count): the
    // derived value recomputes on any post's text or state change, and
    // invalidates its readers only when the answer flips. Only this screen
    // reads it; the post rows never do.
    val hasContent by remember(stateHolder, textOf) {
        derivedStateOf { stateHolder.value.hasContentToLose(textOf) }
    }
    // Save draft is offered for a new post or thread where some post holds
    // something a draft can keep. A video isn't kept, so a video on its own
    // isn't enough.
    val canSaveDraft by remember(stateHolder, textOf) {
        derivedStateOf { stateHolder.value.canSaveDraft(textOf) }
    }
    // Post's gate over every post's text, derived like the two above: the
    // fields' selection and composing region change without the answer
    // changing, and reading them in composition would recompose the whole
    // content on every caret move.
    val canPost by remember(stateHolder, textOf) {
        derivedStateOf { stateHolder.value.canPost(textOf) }
    }
    // Read the state when called rather than capturing it, so the lambda
    // stays the same while the user types and the close button can skip.
    val attemptClose: () -> Unit =
        remember(stateHolder, textOf) {
            {
                val current = stateHolder.value
                when (
                    composerCloseAttempt(
                        hasContent = hasContent,
                        isBusy = current.submitStatus.isBusy,
                        isUnchangedDraft = current.isUnchangedDraft(textOf),
                    )
                ) {
                    ComposerCloseAction.Swallow -> Unit
                    ComposerCloseAction.ShowDiscardDialog -> showDiscardDialog = true
                    ComposerCloseAction.NavigateBack -> currentOnNavigateBack()
                }
            }
        }
    // BackHandler stays enabled at all times so mid-submit back-presses
    // are swallowed here rather than propagating to NavDisplay's pop
    // handler (which would close the Compact composer route mid-submit).
    //
    // While an overlay (a picker or the discard dialog) is showing, the
    // back-press dismisses THAT overlay rather than running `attemptClose()`.
    // This BackHandler fires before the overlays' own back handling (the
    // ModalBottomSheet / Popup `dismissOnBackPress`), so without handling them
    // explicitly here a back-press while the audience or language picker is open
    // would fall through to `attemptClose()` and could close the whole composer
    // mid-selection. Treating in-overlay back-press as Cancel matches the M3
    // dismissal convention.
    BackHandler(enabled = true) {
        when {
            showAudiencePicker -> showAudiencePicker = false
            showPicker -> showPicker = false
            showGifPicker -> showGifPicker = false
            // As a page the drafts list has no window of its own to catch back.
            showDraftsPicker -> showDraftsPicker = false
            showDiscardDialog -> showDiscardDialog = false
            postAwaitingRemoval != null -> postAwaitingRemoval = null
            else -> attemptClose()
        }
    }

    // Picker plumbing. The contract is captured at registration time
    // by `rememberLauncherForActivityResult`, so we re-key the helper
    // on `remainingCapacity` to keep the picker UI honest as the user
    // adds / removes attachments. See `:core:image`'s `ImagePicker.kt`.
    val remainingCapacity = ComposerViewModel.MAX_ATTACHMENTS - state.activePost.attachments.size
    val onAddImageClick =
        rememberImagePicker(
            remainingCapacity = remainingCapacity,
            onPick = onAddAttachments,
            onPickVideo = { uri -> viewModel.handleEvent(ComposerEvent.VideoPicked(uri)) },
        )

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ComposerEffect.NavigateBack -> currentOnNavigateBack()
                ComposerEffect.Submitted -> {
                    // Fire-and-forget the in-app review request on the Activity's
                    // scope so it outlives the composer pop below. All gating +
                    // fail-silence live in ReviewManager; the bench flavor no-ops.
                    reviewActivity?.let { act ->
                        act.lifecycleScope.launch { viewModel.reviewManager.onPostPublished(act) }
                    }
                    currentOnSubmit()
                }
                is ComposerEffect.ShowError -> {
                    val message =
                        when (val cause = effect.error) {
                            is ComposerError.Network -> networkErrorMessage
                            ComposerError.Unauthorized -> unauthorizedErrorMessage
                            ComposerError.ParentNotFound -> parentNotFoundErrorMessage
                            ComposerError.ReplyNotAllowed -> replyNotAllowedErrorMessage
                            ComposerError.QuoteNotAllowed -> quoteNotAllowedErrorMessage
                            is ComposerError.RecordCreationFailed ->
                                if (state.isEditing) editGenericMessage else genericErrorMessage
                            is ComposerError.EditNotAllowed -> editBlockedMessages.getValue(cause.reason)
                            ComposerError.PostChanged -> editChangedMessage
                            ComposerError.EditNotConfirmed -> editNotConfirmedMessage
                            // attachmentIndex is 0-based internally; users
                            // expect 1-based ordinals ("Image 1 failed",
                            // not "Image 0 failed").
                            is ComposerError.UploadFailed ->
                                uploadFailedTemplate.format(cause.attachmentIndex + 1)
                        }
                    // Replace, don't stack — successive failures during a
                    // flapping connection would otherwise queue snackbars
                    // indefinitely. Same pattern as PostDetailScreen.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = message) }
                }
                ComposerEffect.ShowAudienceSaveError -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = audienceSaveErrorMessage) }
                }
                // Nothing to show: the composer is going away and the draft is in the list.
                ComposerEffect.DraftSaved -> currentOnNavigateBack()
                is ComposerEffect.ShowDraftError -> {
                    val message =
                        when (effect.error) {
                            DraftError.LimitReached -> draftLimitMessage
                            DraftError.TooLong -> draftTooLongMessage
                            DraftError.ChangedElsewhere -> draftChangedElsewhereMessage
                            is DraftError.Failed -> draftErrorMessage
                        }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = message) }
                }
                ComposerEffect.VideoReplacedOtherMedia -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = videoReplacedMediaMessage) }
                }
                is ComposerEffect.FocusPost -> focusRequest = ComposerFocusRequest(effect.postId, ++focusSerial)
                is ComposerEffect.ShowRemovePostDialog -> postAwaitingRemoval = effect.postId
                is ComposerEffect.PasteNotAdded -> {
                    val message =
                        when (effect.reason) {
                            PasteRejection.Unreadable -> pasteUnreadableMessage
                            PasteRejection.Gif -> pasteGifMessage
                            PasteRejection.LimitReached -> pasteLimitMessage
                            PasteRejection.OtherMediaAttached -> pasteOtherMediaMessage
                        }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = message) }
                }
            }
        }
    }

    val onDraftPick: (SavedDraft) -> Unit =
        remember(viewModel, stateHolder, textOf) {
            { draft ->
                showDraftsPicker = false
                val current = stateHolder.value
                when {
                    // Already open: the composer holds it as it is now, the list an
                    // older copy. Nothing to ask or reopen (the ViewModel agrees).
                    draft.id == current.draftId -> Unit
                    // Unsaved content in any post would be replaced: ask first. An
                    // untouched draft, or an empty composer, has nothing to lose.
                    hasContent && !current.isUnchangedDraft(textOf) -> draftAwaitingReplace = draft
                    else -> viewModel.handleEvent(ComposerEvent.DraftPicked(draft))
                }
            }
        }
    val onDraftDelete: (String) -> Unit = { draftId -> viewModel.handleEvent(ComposerEvent.DraftDeleted(draftId)) }
    // The composer is full-screen, or inside a container (the adaptive dialog
    // card, a pane) narrower than the route area the shell gives it. Computed
    // once here; the pickers, the drafts list and the discard dialog follow it.
    // Our width comes from onSizeChanged, as the shell's does, so both are from
    // the same layout pass and a resize never compares a new width with an old
    // one. Kept in pixels and converted here, so a density change is picked up.
    // No BoxWithConstraints: this function recomposes on every keystroke. The Box
    // passes min constraints through, so the content is measured as it was before
    // this Box wrapped it.
    var ownWidthPx by remember { mutableIntStateOf(UNMEASURED_WIDTH) }
    val ownWidth = if (ownWidthPx == UNMEASURED_WIDTH) Dp.Unspecified else with(LocalDensity.current) { ownWidthPx.toDp() }
    val inContainer = composerInContainer(containerWidth = ownWidth, hostWidth = LocalNavHostWidth.current)
    Box(modifier = modifier.onSizeChanged { size -> ownWidthPx = size.width }, propagateMinConstraints = true) {
        // In a container the composer is already a floating card, so the drafts
        // list takes the card over rather than stacking a second card on it. The
        // post itself lives in the view model, so it is there on the way back.
        val draftsAsPage = draftsOpenAsPage(inContainer)
        val motion = MaterialTheme.motionScheme
        AnimatedContent(
            targetState = showDraftsPicker && draftsAsPage,
            // Built in the lambda: this function recomposes on every keystroke.
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec()) },
            label = "composer-or-drafts",
        ) { showDraftsPage ->
            if (showDraftsPage) {
                DraftsPicker(
                    asPage = true,
                    onPick = onDraftPick,
                    onDraftDelete = onDraftDelete,
                    onDismiss = { showDraftsPicker = false },
                )
            } else {
                ComposerScreenContent(
                    state = state,
                    textFieldStateOf = textFieldStateOf,
                    snackbarHostState = snackbarHostState,
                    deviceLocaleTag = viewModel.deviceLocaleTag,
                    onSubmit = onSubmit,
                    onCloseClick = attemptClose,
                    canPost = canPost,
                    onAddImageClick = onAddImageClick,
                    onSuggestionClick = onSuggestionClick,
                    onRetryParentLoad = onRetryParentLoad,
                    onLanguageChipClick = { showPicker = true },
                    onAudienceChipClick = { showAudiencePicker = true },
                    onGifChipClick = { showGifPicker = true },
                    onDraftsClick = { showDraftsPicker = true },
                    onRemoveDraftMedia = { viewModel.handleEvent(ComposerEvent.RemoveDraftMedia) },
                    postActions = postActions,
                    videoProgressOf = videoProgressOf,
                    onAddPost = onAddPost,
                    focusRequest = focusRequest,
                    onFocusPostComplete = onFocusPostComplete,
                    onCloseAltEditor = onCloseAltEditor,
                    onSetAltText = onSetAltText,
                    onSetVideoAlt = onSetVideoAlt,
                )
            }
        }

        if (showPicker) {
            // Caller resolves the initial selection — `selectedLangs` if
            // the user has previously committed one, otherwise the device
            // locale so the device's language is preselected on first open
            // (and the picker's chip label stays consistent with what the
            // repo's wtq.12 default would send on a null-state submit).
            //
            // Tags are normalized to their language portion via
            // `Locale.forLanguageTag(it).language` so they match the bare
            // language tags in BLUESKY_LANGUAGE_TAGS. Without this, a
            // device locale like "en-US" or a previously-committed tag
            // like "ja-JP" would never compare equal to the picker's
            // "en" / "ja" rows, leaving them visually unchecked on
            // first open even though they're conceptually selected.
            // `distinct()` collapses any pair like ["ja-JP", "ja-Hira"]
            // that maps to the same bare language.
            val initial =
                (state.selectedLangs ?: persistentListOf(viewModel.deviceLocaleTag))
                    .map { Locale.forLanguageTag(it).language }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .toImmutableList()
            LanguagePicker(
                allTags = BLUESKY_LANGUAGE_TAGS,
                initialSelection = initial,
                deviceLocaleTag = viewModel.deviceLocaleTag,
                onConfirm = { tags ->
                    viewModel.handleEvent(ComposerEvent.LanguageSelectionConfirmed(tags))
                    showPicker = false
                },
                onDismiss = { showPicker = false },
                inContainer = inContainer,
            )
        }

        if (showAudiencePicker) {
            AudiencePicker(
                initialAudience = state.audience,
                onConfirm = { audience, saveAsDefault ->
                    viewModel.handleEvent(ComposerEvent.AudienceSelectionConfirmed(audience, saveAsDefault))
                    showAudiencePicker = false
                },
                onDismiss = { showAudiencePicker = false },
                inContainer = inContainer,
            )
        }

        if (showGifPicker) {
            // KlipyPicker owns its own KlipyPickerViewModel and closes itself on
            // selection (onSelectMedia then onDismiss). We just route the pick into
            // the composer VM and flip the flag.
            KlipyPicker(
                onSelectMedia = { media ->
                    viewModel.handleEvent(ComposerEvent.GifPicked(media))
                    showGifPicker = false
                },
                onDismiss = { showGifPicker = false },
                inContainer = inContainer,
            )
        }

        if (showDraftsPicker && !draftsAsPage) {
            DraftsPicker(
                asPage = false,
                onPick = onDraftPick,
                onDraftDelete = onDraftDelete,
                onDismiss = { showDraftsPicker = false },
            )
        }

        draftAwaitingReplace?.let { picked ->
            val cancel =
                ComposerDialogAction(
                    label = R.string.composer_discard_cancel,
                    onClick = { draftAwaitingReplace = null },
                )
            val discardAndOpen =
                ComposerDialogAction(
                    label = R.string.composer_drafts_replace_discard,
                    destructive = true,
                    onClick = {
                        draftAwaitingReplace = null
                        viewModel.handleEvent(ComposerEvent.DraftPicked(picked))
                    },
                )
            val saveAndOpen =
                ComposerDialogAction(
                    label = R.string.composer_drafts_replace_save,
                    emphasized = true,
                    onClick = {
                        draftAwaitingReplace = null
                        viewModel.handleEvent(ComposerEvent.SaveDraftThenOpen(picked))
                    },
                )
            ComposerDiscardDialog(
                // "Save and open" only when a draft can hold what's here: offering
                // it for a video alone would discard the video under a button
                // that says Save.
                actions = if (canSaveDraft) persistentListOf(cancel, discardAndOpen, saveAndOpen) else persistentListOf(cancel, discardAndOpen),
                onDismiss = { draftAwaitingReplace = null },
                inContainer = inContainer,
                title = R.string.composer_drafts_replace_title,
                // Either way the video goes: say so, as the close dialog does.
                message = R.string.composer_save_draft_video_note.takeIf { state.posts.any { it.video != null } && canSaveDraft },
            )
        }

        postAwaitingRemoval?.let { postId ->
            ComposerDiscardDialog(
                actions =
                    removePostDialogActions(
                        onCancel = { postAwaitingRemoval = null },
                        onConfirm = {
                            postAwaitingRemoval = null
                            viewModel.handleEvent(ComposerEvent.ConfirmRemovePost(postId))
                        },
                    ),
                onDismiss = { postAwaitingRemoval = null },
                inContainer = inContainer,
                title = R.string.composer_remove_post_title,
                message = R.string.composer_remove_post_message,
            )
        }

        if (showDiscardDialog) {
            val cancel =
                ComposerDialogAction(
                    label = R.string.composer_discard_cancel,
                    onClick = { showDiscardDialog = false },
                )
            val discard =
                ComposerDialogAction(
                    label = R.string.composer_discard_confirm,
                    destructive = true,
                    onClick = {
                        showDiscardDialog = false
                        currentOnNavigateBack()
                    },
                )
            if (canSaveDraft) {
                ComposerDiscardDialog(
                    actions =
                        persistentListOf(
                            cancel,
                            discard,
                            ComposerDialogAction(
                                label = R.string.composer_save_draft_action,
                                emphasized = true,
                                onClick = {
                                    showDiscardDialog = false
                                    viewModel.handleEvent(ComposerEvent.SaveDraft)
                                },
                            ),
                        ),
                    onDismiss = { showDiscardDialog = false },
                    inContainer = inContainer,
                    title = R.string.composer_save_draft_title,
                    message = R.string.composer_save_draft_video_note.takeIf { state.posts.any { it.video != null } },
                )
            } else {
                // A reply (a draft has no reply target), or nothing a draft could hold.
                ComposerDiscardDialog(
                    actions = persistentListOf(cancel, discard),
                    onDismiss = { showDiscardDialog = false },
                    inContainer = inContainer,
                )
            }
        }
    }
}

/**
 * Pure rendering function for the composer screen. Takes flat
 * inputs, dispatches via lambdas — no ViewModel, no Hilt, no
 * effects collection. Drives previews + screenshot fixtures.
 *
 * The body is the thread: one [ComposerPostRow] per post, keyed on the
 * post's id, with the reply parent above the first.
 *
 * @param textFieldStateOf The text field of the post with the given id (the
 *   editor exception: text lives there, not on [state]).
 * @param focusRequest The post whose field to focus and bring into view, until
 *   [onFocusPostComplete] says it is done.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ComposerScreenContent(
    state: ComposerState,
    textFieldStateOf: (postId: String) -> TextFieldState,
    snackbarHostState: SnackbarHostState,
    deviceLocaleTag: String,
    onSubmit: () -> Unit,
    onCloseClick: () -> Unit,
    onAddImageClick: () -> Unit,
    onSuggestionClick: (ActorUi) -> Unit,
    onRetryParentLoad: () -> Unit,
    onLanguageChipClick: () -> Unit,
    onAudienceChipClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Whether Post can go ahead. The live screen derives it once (so caret moves
    // don't recompose this); fixtures get it computed from their own state.
    canPost: Boolean = state.canPost { postId -> textFieldStateOf(postId).text },
    onGifChipClick: () -> Unit = {},
    onDraftsClick: () -> Unit = {},
    onRemoveDraftMedia: () -> Unit = {},
    // Optional (defaulted) so static previews / screenshot fixtures need not
    // thread them — they never act on a post. The live screen passes the real
    // VM callbacks. Placed after `modifier` per the Compose param-order rule.
    postActions: ComposerPostActions = ComposerPostActions.None,
    videoProgressOf: (postId: String) -> StateFlow<Float?> = NoVideoProgress,
    onAddPost: () -> Unit = {},
    focusRequest: ComposerFocusRequest? = null,
    onFocusPostComplete: (ComposerFocusRequest) -> Unit = {},
    onCloseAltEditor: () -> Unit = {},
    onSetAltText: (postId: String, index: Int, text: String) -> Unit = { _, _, _ -> },
    onSetVideoAlt: (postId: String, text: String) -> Unit = { _, _ -> },
    // Asked only where the toolbar can float, so that nothing else recomposes when the keyboard opens.
    isKeyboardOnScreen: Boolean = LocalSpatialWorkspace.current != null && WindowInsets.isImeVisible,
) {
    // Alt editor is a layer within the composer's own surface: when a photo is
    // being described, it replaces the composer body (full-screen on phone, or
    // within the composer's dialog card on tablet — inherited, no second route).
    // The posts' text lives on the VM's TextFieldStates, so swapping the
    // subtree out and back loses nothing.
    val altTarget = state.altEditTarget
    val altPost = altTarget?.let { target -> state.posts.firstOrNull { it.id == target.postId } }
    val altVideo = altPost?.video?.takeIf { altTarget.index == ComposerViewModel.VIDEO_ALT_EDIT_TARGET }
    if (altTarget != null && altPost != null) {
        // Single-item mode for the video. The editor is index-addressed over
        // `attachments`, which is EMPTY whenever a video is attached — the two
        // are mutually exclusive — so passing the sentinel straight through
        // would hit the editor's empty-list guard and close immediately,
        // leaving a dead "Add alt" button. Synthesize a one-element list from
        // the video and route the callback to the video instead of an index.
        //
        // The synthesized entry carries the video's own uri, so the editor's
        // thumbnail renders a real poster frame (VideoFrameDecoder).
        val entries =
            altVideo?.let {
                persistentListOf(ComposerAttachment(uri = it.uri, mimeType = VIDEO_ALT_MIME, alt = it.alt))
            } ?: altPost.attachments
        // The alt text goes to the post that opened the editor, whichever is active.
        val altPostId = altPost.id
        AltEditorLayer(
            attachments = entries,
            initialIndex = if (altVideo != null) 0 else altTarget.index,
            fieldLabelRes =
                if (altVideo != null) {
                    R.string.composer_alt_editor_field_label_video
                } else {
                    R.string.composer_alt_editor_field_label
                },
            onSetAlt =
                if (altVideo != null) {
                    { _, text -> onSetVideoAlt(altPostId, text) }
                } else {
                    { index, text -> onSetAltText(altPostId, index, text) }
                },
            onClose = onCloseAltEditor,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    // IME auto-focus on screen entry: the active post's field takes focus with no
    // tap. The spec mandates this — composer-then-tap-to-focus is friction we
    // will not ship. It waits for the field to be enabled: in edit mode, until
    // the post being edited has loaded. After that, focus moves only on the
    // ViewModel's request (focusRequest) or the user's tap.
    var entryFocusPending by remember { mutableStateOf(true) }
    val focusTarget = composerFocusTarget(focusRequest, state.posts, state.activePostId, entryFocusPending)
    val onFocusComplete =
        remember(onFocusPostComplete) {
            { request: ComposerFocusRequest ->
                entryFocusPending = false
                onFocusPostComplete(request)
            }
        }
    val fieldReady = !state.isEditing || state.editLoad is EditLoadStatus.Ready
    val isSubmitting = state.submitStatus.isBusy
    // Android XR Full Space: the toolbar floats below the panel, and the counter goes with it. Not
    // while the on-screen keyboard is there, which would cover both.
    val workspace = LocalSpatialWorkspace.current
    val isToolbarFloating = workspace != null && !isKeyboardOnScreen
    val toolbarClearance = if (isToolbarFloating) FloatedToolbarClearance else ComposerToolbarClearance
    LaunchedEffect(workspace) { workspace?.giveKeysToMainPanel() }
    val activePost = state.activePost
    // The post being typed in; any other post over the limit shows its own count under its text.
    val counter: @Composable (Modifier) -> Unit = { counterModifier ->
        ComposerCharacterCounter(
            graphemeCount = activePost.graphemeCount,
            isOverLimit = activePost.isOverLimit,
            contentDescription = counterContentDescription(activePost.graphemeCount, activePost.isOverLimit),
            modifier = counterModifier,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        // The scrolling body owns the IME (imePadding below), so the scaffold's
        // content insets exclude it. safeDrawing keeps the status bar and any
        // display cutout.
        contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
        topBar = {
            // The saving line lies along the bar's bottom edge, in the gap under
            // its icons: it takes no height of its own, so nothing shifts when
            // it appears, and it can't sit on top of the post.
            Box {
                TopAppBar(
                    title = {
                        if (state.isEditing) {
                            Text(
                                text = stringResource(R.string.composer_edit_title),
                                modifier = Modifier.semantics { heading() },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        // Gate close while a submit is in flight. The screen
                        // is hosted in a Nav3 entry with a per-entry
                        // ViewModelStore: tapping close pops the entry, which
                        // clears the VM and cancels the in-flight
                        // viewModelScope coroutine — silently dropping the
                        // post. Disabling matches how the Post button gates
                        // re-tap during Submitting. Discard-while-submitting
                        // confirmation is wtq.8's scope.
                        IconButton(
                            onClick = onCloseClick,
                            enabled = !isSubmitting,
                        ) {
                            NubecitaIcon(
                                name = NubecitaIconName.Close,
                                filled = true,
                                contentDescription = stringResource(R.string.composer_close_action),
                            )
                        }
                    },
                    actions = {
                        // Drafts sit beside the counter; Post lives in the floating
                        // toolbar. A reply has no drafts: a draft can't hold the
                        // post it replies to.
                        if (state.replyToUri == null && !state.isEditing) {
                            IconButton(onClick = onDraftsClick, enabled = !isSubmitting) {
                                NubecitaIcon(
                                    name = NubecitaIconName.Article,
                                    contentDescription = stringResource(R.string.composer_drafts_action),
                                )
                            }
                        }
                        if (!isToolbarFloating) counter(Modifier.padding(end = 12.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(),
                )
                if (state.submitStatus is ComposerSubmitStatus.SavingDraft) {
                    val savingLabel = stringResource(R.string.composer_saving_draft)
                    LinearWavyProgressIndicator(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .semantics { contentDescription = savingLabel },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { padding ->
        // Canvas paint is owned by the Scaffold's containerColor = surface.
        // The body and the floating toolbar both consume the scaffold padding and
        // ride the IME: the body scrolls (its bottom padding keeps the last card
        // clear of the toolbar), the toolbar sits on top of the keyboard.
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = toolbarClearance)
                        // F6 to the toolbar's window and back returns to the text, not to Close.
                        .then(if (workspace == null) Modifier else Modifier.savedListFocus(LocalKeyboardFocusAnchors.current).focusGroup()),
                verticalArrangement = Arrangement.Top,
                horizontalAlignment = Alignment.Start,
            ) {
                // Reply-mode parent context — renders nothing in
                // new-post mode (replyParentLoad == null), a
                // skeleton while Loading, the parent-post card
                // when Loaded, and an inline retry tile when
                // Failed.
                ComposerReplyParentSection(
                    status = state.replyParentLoad,
                    onRetryClick = onRetryParentLoad,
                )
                ComposerThread(
                    state = state,
                    textFieldStateOf = textFieldStateOf,
                    videoProgressOf = videoProgressOf,
                    deviceLocaleTag = deviceLocaleTag,
                    fieldReady = fieldReady,
                    focusTarget = focusTarget,
                    postActions = postActions,
                    onSuggestionClick = onSuggestionClick,
                    onRemoveDraftMedia = onRemoveDraftMedia,
                    onFocusComplete = onFocusComplete,
                    toolbarClearance = toolbarClearance,
                )
            }
            // An edit adds no media: the embed stays as posted.
            val mediaLocked = state.draftMedia is DraftMedia.OnOtherDevice || state.isEditing
            val toolbar: @Composable (Modifier) -> Unit = { toolbarModifier ->
                ComposerFloatingToolbar(
                    // Every post's text: the same gate the ViewModel applies on submit.
                    canPost = canPost,
                    isSubmitting = isSubmitting,
                    // GIF XOR photos: they share the single embed slot. Photos also
                    // stop at the attachment cap. Both act on the active post.
                    // A draft holding another device's media takes none from this
                    // one until that media is removed (the notice offers it).
                    canAddImage =
                        !isSubmitting &&
                            !mediaLocked &&
                            !activePost.hasGif &&
                            activePost.attachments.size < ComposerViewModel.MAX_ATTACHMENTS,
                    canAddGif = !isSubmitting && !mediaLocked && activePost.attachments.isEmpty(),
                    showAudience = state.replyToUri == null && !state.isEditing,
                    onPostClick = onSubmit,
                    onAddImageClick = onAddImageClick,
                    onGifClick = onGifChipClick,
                    onLanguageClick = onLanguageChipClick,
                    onAudienceClick = onAudienceChipClick,
                    modifier = toolbarModifier,
                    isEdit = state.isEditing,
                    canAddPost = state.canAddPost,
                    // An edit is one post.
                    showAddPost = !state.isEditing,
                    onAddPostClick = onAddPost,
                    postLabel =
                        if (state.isThread) stringResource(R.string.composer_post_thread_action, state.posts.size) else null,
                    containerColor = if (isToolbarFloating) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Unspecified,
                    counter = if (isToolbarFloating) ({ counter(Modifier) }) else null,
                )
            }
            if (!isToolbarFloating) {
                toolbar(Modifier.align(Alignment.BottomCenter).imePadding().padding(bottom = 16.dp))
            }
            if (workspace != null) {
                WorkspaceToolbar(workspace, cornerRadius = FloatedToolbarCornerRadius, visible = isToolbarFloating) { toolbar(Modifier) }
            }
        }
    }
}

/**
 * The thread's posts, one [ComposerPostRow] each, keyed on the post's id so
 * a row keeps its field, focus and remembered state when posts are added,
 * removed or moved.
 *
 * Each row is given only its own post and values that don't change as the
 * user types, so typing in one post recomposes that row alone.
 */
@Composable
private fun ComposerThread(
    state: ComposerState,
    textFieldStateOf: (postId: String) -> TextFieldState,
    videoProgressOf: (postId: String) -> StateFlow<Float?>,
    deviceLocaleTag: String,
    fieldReady: Boolean,
    focusTarget: ComposerFocusRequest?,
    postActions: ComposerPostActions,
    onSuggestionClick: (ActorUi) -> Unit,
    onRemoveDraftMedia: () -> Unit,
    onFocusComplete: (ComposerFocusRequest) -> Unit,
    toolbarClearance: Dp,
) {
    val isSubmitting = state.submitStatus.isBusy
    val postCount = state.posts.size
    // The thread-wide notes under the first post. Read into locals so the slot
    // captures these values, not the whole state, and the first row can skip.
    val selectedLangs = state.selectedLangs
    // An edit can't change who may reply, and a reply's audience is its thread's.
    val audience = state.audience.takeIf { state.replyToUri == null && !state.isEditing }
    val editLoad = state.editLoad
    val draftMedia = state.draftMedia
    val firstPostNotes: @Composable ColumnScope.() -> Unit = {
        ComposerSummaryLine(
            selectedLangs = selectedLangs,
            deviceLocaleTag = deviceLocaleTag,
            audience = audience,
            modifier = Modifier.padding(top = 8.dp),
        )
        ComposerEditNotice(
            status = editLoad,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    // Under the first post's suggestions, where it has always been.
    val firstPostDraftNotice: @Composable ColumnScope.() -> Unit = {
        // A reopened draft whose images aren't all here says so where the
        // images would be. Renders nothing otherwise.
        DraftMediaNotice(
            media = draftMedia,
            onRemove = onRemoveDraftMedia,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    state.posts.forEachIndexed { index, post ->
        key(post.id) {
            val isActive = post.id == state.activePostId
            ComposerPostRow(
                post = post,
                position = index,
                postCount = postCount,
                isActive = isActive,
                textFieldState = remember(textFieldStateOf) { textFieldStateOf(post.id) },
                videoProgress = remember(videoProgressOf) { videoProgressOf(post.id) },
                author = state.author,
                // In edit mode, only once the post is loaded and editable.
                enabled = !isSubmitting && fieldReady,
                showPlaceholder = fieldReady,
                isSubmitting = isSubmitting,
                // The ⋮ menu on a thread's active post, its width kept on the others.
                menuSlot = postMenuSlot(isThread = state.isThread, isEditing = state.isEditing, isActive = isActive),
                // The typeahead follows the active post.
                typeahead = if (isActive) state.typeahead else TypeaheadStatus.Idle,
                focusRequest = focusTarget?.takeIf { it.postId == post.id },
                actions = postActions,
                onSuggestionClick = onSuggestionClick,
                onFocusRequestComplete = onFocusComplete,
                belowText = if (index == 0) firstPostNotes else null,
                belowSuggestions = if (index == 0) firstPostDraftNotice else null,
                toolbarClearance = toolbarClearance,
            )
        }
    }
}

/**
 * The post whose field to focus: the one the ViewModel asked for
 * ([requested]), while it is still in the thread; otherwise, on screen entry
 * ([entryPending]), the active post. A request for a post removed before its
 * row was composed is ignored rather than left to block the entry focus.
 */
internal fun composerFocusTarget(
    requested: ComposerFocusRequest?,
    posts: List<ComposerPostState>,
    activePostId: String,
    entryPending: Boolean,
): ComposerFocusRequest? =
    requested?.takeIf { request -> posts.any { it.id == request.postId } }
        ?: ComposerFocusRequest(activePostId, ComposerFocusRequest.ENTRY).takeIf { entryPending }

/** Room below the last card when no toolbar covers the composer's body. */
private val FloatedToolbarClearance = 16.dp

/** Half the toolbar's height: it is drawn as a pill. */
private val FloatedToolbarCornerRadius = 32.dp

/** No upload progress for any post: previews and screenshot fixtures. */
private val NO_VIDEO_PROGRESS: StateFlow<Float?> = MutableStateFlow<Float?>(null).asStateFlow()
private val NoVideoProgress: (postId: String) -> StateFlow<Float?> = { NO_VIDEO_PROGRESS }

/** MIME for the synthesized single-item alt entry. Never uploaded — the video already has a blob. */
private const val VIDEO_ALT_MIME = "video/mp4"

/** [ComposerScreen]'s own width before its first measure. */
private const val UNMEASURED_WIDTH = -1
