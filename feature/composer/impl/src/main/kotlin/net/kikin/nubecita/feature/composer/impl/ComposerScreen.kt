package net.kikin.nubecita.feature.composer.impl

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.navigation.LocalNavHostWidth
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.feedmapping.gifAspectRatioOrNull
import net.kikin.nubecita.core.image.PickedImage
import net.kikin.nubecita.core.image.rememberImagePicker
import net.kikin.nubecita.core.posting.BLUESKY_LANGUAGE_TAGS
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.avatarFallbackFor
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.composer.impl.internal.AltEditorLayer
import net.kikin.nubecita.feature.composer.impl.internal.AudiencePicker
import net.kikin.nubecita.feature.composer.impl.internal.ComposerAttachmentChip
import net.kikin.nubecita.feature.composer.impl.internal.ComposerCharacterCounter
import net.kikin.nubecita.feature.composer.impl.internal.ComposerCloseAction
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDialogAction
import net.kikin.nubecita.feature.composer.impl.internal.ComposerDiscardDialog
import net.kikin.nubecita.feature.composer.impl.internal.ComposerEditNotice
import net.kikin.nubecita.feature.composer.impl.internal.ComposerFloatingToolbar
import net.kikin.nubecita.feature.composer.impl.internal.ComposerGifCard
import net.kikin.nubecita.feature.composer.impl.internal.ComposerLinkCard
import net.kikin.nubecita.feature.composer.impl.internal.ComposerQuoteSection
import net.kikin.nubecita.feature.composer.impl.internal.ComposerReplyParentSection
import net.kikin.nubecita.feature.composer.impl.internal.ComposerSuggestionList
import net.kikin.nubecita.feature.composer.impl.internal.ComposerSummaryLine
import net.kikin.nubecita.feature.composer.impl.internal.ComposerTextField
import net.kikin.nubecita.feature.composer.impl.internal.ComposerVideoCard
import net.kikin.nubecita.feature.composer.impl.internal.CounterAnnouncement
import net.kikin.nubecita.feature.composer.impl.internal.DraftMediaNotice
import net.kikin.nubecita.feature.composer.impl.internal.DraftsPicker
import net.kikin.nubecita.feature.composer.impl.internal.ImagePasteReceiver
import net.kikin.nubecita.feature.composer.impl.internal.KlipyPicker
import net.kikin.nubecita.feature.composer.impl.internal.LanguagePicker
import net.kikin.nubecita.feature.composer.impl.internal.composerCloseAttempt
import net.kikin.nubecita.feature.composer.impl.internal.composerInContainer
import net.kikin.nubecita.feature.composer.impl.internal.counterAnnouncement
import net.kikin.nubecita.feature.composer.impl.internal.draftsOpenAsPage
import net.kikin.nubecita.feature.composer.impl.internal.editBlockedMessage
import net.kikin.nubecita.feature.composer.impl.internal.hasContentToLose
import net.kikin.nubecita.feature.composer.impl.internal.isUnchangedDraft
import net.kikin.nubecita.feature.composer.impl.state.ComposerEffect
import net.kikin.nubecita.feature.composer.impl.state.ComposerEvent
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerSubmitStatus
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.ParentLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.PasteRejection
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.TypeaheadStatus
import net.kikin.nubecita.feature.composer.impl.state.isBusy
import net.kikin.nubecita.feature.composer.impl.state.isEditing
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import java.util.Locale
import kotlin.math.max

/**
 * Hilt-aware composer screen. Owns:
 *
 * 1. State collection from [ComposerViewModel.uiState] via
 *    `collectAsStateWithLifecycle()` — pauses collection while the
 *    screen is off-screen so background recompositions don't fire.
 * 2. The single `effects` collector (one [LaunchedEffect]) that
 *    surfaces snackbars + dismissal callbacks — per the MVI
 *    convention every screen has exactly one collector.
 * 3. The `LaunchedEffect(Unit)` that requests text-field focus on
 *    first composition so the IME opens automatically without a
 *    user tap. This is non-negotiable per the spec — composer-then-
 *    tap-to-focus is friction we will not ship.
 * 4. The `FocusRequester` instance, [remember]-d so it survives
 *    recompositions but doesn't leak across navigations.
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
    val state by viewModel.uiState.collectAsStateWithLifecycle()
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
    val editBlockedMessages = EditBlockReason.entries.associateWith { stringResource(editBlockedMessage(it)) }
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
    val onPasteImages =
        remember(viewModel) {
            { uris: List<Uri>, grantHolder: Any? ->
                viewModel.handleEvent(ComposerEvent.PasteImages(uris, grantHolder))
            }
        }
    val onRemoveAttachment =
        remember(viewModel) {
            { index: Int -> viewModel.handleEvent(ComposerEvent.RemoveAttachment(index)) }
        }
    val onMoveAttachment =
        remember(viewModel) {
            { from: Int, to: Int -> viewModel.handleEvent(ComposerEvent.MoveAttachment(from, to)) }
        }
    val onOpenAltEditor =
        remember(viewModel) {
            { index: Int -> viewModel.handleEvent(ComposerEvent.OpenAltEditor(index)) }
        }
    val onCloseAltEditor =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.CloseAltEditor) }
        }
    val onSetAltText =
        remember(viewModel) {
            { index: Int, text: String -> viewModel.handleEvent(ComposerEvent.SetAltText(index, text)) }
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
    val onRetryQuoteLoad =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RetryQuoteLoad) }
        }
    val onRemoveQuote =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RemoveQuote) }
        }
    val onRemoveExternalLink =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RemoveExternalLink) }
        }
    val onRemoveGif =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RemoveGif) }
        }
    val onRemoveVideo =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RemoveVideo) }
        }
    val onRetryVideoUpload =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.RetryVideoUpload) }
        }
    val onEditVideoAlt =
        remember(viewModel) {
            { viewModel.handleEvent(ComposerEvent.OpenVideoAltEditor) }
        }
    val onSetVideoAlt =
        remember(viewModel) {
            { text: String -> viewModel.handleEvent(ComposerEvent.SetVideoAlt(text)) }
        }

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
    // Keyed on what hasContentToLose reads, not on the whole state: the state
    // changes on every keystroke (the grapheme count), and a fresh
    // derivedStateOf each time would defeat the point of having one.
    val hasContent by remember(viewModel.textFieldState, state.activePost.attachments, state.activePost.hasGif, state.activePost.video) {
        derivedStateOf { state.hasContentToLose(viewModel.textFieldState.text.toString()) }
    }
    // Save draft is offered for a new post or quote that holds something a
    // draft can keep. A video isn't kept, so a video on its own isn't enough.
    val canSaveDraft by remember(
        viewModel.textFieldState,
        state.replyToUri,
        state.activePost.attachments,
        state.activePost.hasGif,
        state.activePost.restoredLink,
        state.activePost.externalLink,
        state.activePost.quotePostLoad,
    ) {
        derivedStateOf {
            // Neither a reply nor an edit has a draft: a draft can't hold the post
            // it replies to, or stand in for one that already exists.
            state.replyToUri == null &&
                !state.isEditing &&
                (
                    viewModel.textFieldState.text.isNotBlank() ||
                        state.activePost.attachments.isNotEmpty() ||
                        state.activePost.hasGif ||
                        state.activePost.restoredLink != null ||
                        state.activePost.externalLink != ExternalLinkStatus.Idle ||
                        state.activePost.quotePostLoad is QuoteLoadStatus.Loaded
                )
        }
    }
    val isSubmitting = state.submitStatus.isBusy
    val attemptClose: () -> Unit = {
        when (
            composerCloseAttempt(
                hasContent = hasContent,
                isBusy = isSubmitting,
                isUnchangedDraft = state.isUnchangedDraft(viewModel.textFieldState.text.toString()),
            )
        ) {
            ComposerCloseAction.Swallow -> Unit
            ComposerCloseAction.ShowDiscardDialog -> showDiscardDialog = true
            ComposerCloseAction.NavigateBack -> currentOnNavigateBack()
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
                            is DraftError.Failed -> draftErrorMessage
                        }
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = message) }
                }
                ComposerEffect.VideoReplacedOtherMedia -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(message = videoReplacedMediaMessage) }
                }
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

    val onDraftPick: (SavedDraft) -> Unit = { draft ->
        showDraftsPicker = false
        val text = viewModel.textFieldState.text.toString()
        // Unsaved content would be replaced: ask first. An untouched
        // draft, or an empty composer, has nothing to lose.
        if (hasContent && !state.isUnchangedDraft(text)) {
            draftAwaitingReplace = draft
        } else {
            viewModel.handleEvent(ComposerEvent.DraftPicked(draft))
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
                    textFieldState = viewModel.textFieldState,
                    snackbarHostState = snackbarHostState,
                    deviceLocaleTag = viewModel.deviceLocaleTag,
                    onSubmit = onSubmit,
                    onCloseClick = attemptClose,
                    onAddImageClick = onAddImageClick,
                    onRemoveAttachment = onRemoveAttachment,
                    onPasteImages = onPasteImages,
                    onMoveAttachment = onMoveAttachment,
                    onOpenAltEditor = onOpenAltEditor,
                    onCloseAltEditor = onCloseAltEditor,
                    onSetAltText = onSetAltText,
                    onSuggestionClick = onSuggestionClick,
                    onRetryParentLoad = onRetryParentLoad,
                    onRetryQuoteLoad = onRetryQuoteLoad,
                    onRemoveQuote = onRemoveQuote,
                    onRemoveExternalLink = onRemoveExternalLink,
                    onRemoveGif = onRemoveGif,
                    videoProgress = viewModel.videoProgress,
                    onRemoveVideo = onRemoveVideo,
                    onRetryVideoUpload = onRetryVideoUpload,
                    onEditVideoAlt = onEditVideoAlt,
                    onSetVideoAlt = onSetVideoAlt,
                    onLanguageChipClick = { showPicker = true },
                    onAudienceChipClick = { showAudiencePicker = true },
                    onGifChipClick = { showGifPicker = true },
                    onDraftsClick = { showDraftsPicker = true },
                    onRemoveDraftMedia = { viewModel.handleEvent(ComposerEvent.RemoveDraftMedia) },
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
                message = R.string.composer_save_draft_video_note.takeIf { state.activePost.video != null && canSaveDraft },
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
                    message = R.string.composer_save_draft_video_note.takeIf { state.activePost.video != null },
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
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun ComposerScreenContent(
    state: ComposerState,
    textFieldState: TextFieldState,
    snackbarHostState: SnackbarHostState,
    deviceLocaleTag: String,
    onSubmit: () -> Unit,
    onCloseClick: () -> Unit,
    onAddImageClick: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSuggestionClick: (ActorUi) -> Unit,
    onRetryParentLoad: () -> Unit,
    onRetryQuoteLoad: () -> Unit,
    onRemoveQuote: () -> Unit,
    onLanguageChipClick: () -> Unit,
    onAudienceChipClick: () -> Unit,
    modifier: Modifier = Modifier,
    onGifChipClick: () -> Unit = {},
    onDraftsClick: () -> Unit = {},
    onRemoveDraftMedia: () -> Unit = {},
    // Optional (defaulted) so static previews / screenshot fixtures need not
    // thread them — they never reorder or edit alt. The live screen passes the
    // real VM callbacks. Placed after `modifier` per the Compose param-order rule.
    onMoveAttachment: (Int, Int) -> Unit = { _, _ -> },
    onOpenAltEditor: (Int) -> Unit = {},
    onCloseAltEditor: () -> Unit = {},
    onSetAltText: (Int, String) -> Unit = { _, _ -> },
    onRemoveExternalLink: () -> Unit = {},
    onRemoveGif: () -> Unit = {},
    // remember: a default-parameter expression is evaluated in composition
    // scope, so a bare MutableStateFlow(null) would allocate on every
    // recomposition of this composable.
    videoProgress: StateFlow<Float?> = remember { MutableStateFlow(null) },
    onRemoveVideo: () -> Unit = {},
    onRetryVideoUpload: () -> Unit = {},
    onEditVideoAlt: () -> Unit = {},
    onSetVideoAlt: (String) -> Unit = {},
    onPasteImages: (List<Uri>, Any?) -> Unit = { _, _ -> },
) {
    val imagePasteReceiver = remember(onPasteImages) { ImagePasteReceiver(onPasteImages) }
    // Alt editor is a layer within the composer's own surface: when a photo is
    // being described, it replaces the composer body (full-screen on phone, or
    // within the composer's dialog card on tablet — inherited, no second route).
    // The composer body's text lives on the VM's TextFieldState, so swapping the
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
        AltEditorLayer(
            attachments = entries,
            initialIndex = if (altVideo != null) 0 else altTarget.index,
            fieldLabelRes =
                if (altVideo != null) {
                    R.string.composer_alt_editor_field_label_video
                } else {
                    R.string.composer_alt_editor_field_label
                },
            onSetAlt = if (altVideo != null) { _, text -> onSetVideoAlt(text) } else onSetAltText,
            onClose = onCloseAltEditor,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val focusRequester = remember { FocusRequester() }
    // Mention suggestions render inline under the text; near the bottom of a long
    // draft they'd open below the keyboard, so scroll them into view on appearing.
    val suggestionsRequester = remember { BringIntoViewRequester() }
    val showingSuggestions =
        state.typeahead is TypeaheadStatus.Suggestions || state.typeahead is TypeaheadStatus.NoResults
    LaunchedEffect(showingSuggestions) {
        if (showingSuggestions) suggestionsRequester.bringIntoView()
    }
    val keyboard = LocalSoftwareKeyboardController.current

    // IME auto-focus on first composition. The spec mandates this —
    // no manual tap to start typing. `LaunchedEffect(Unit)` runs
    // once per screen entry; on configuration change Compose's
    // saveable state preserves the focus, so this doesn't fire
    // again unwanted.
    //
    // Edit mode keys on the load instead: the field stays disabled (and can't
    // take focus) until the post being edited has loaded.
    val fieldReady = !state.isEditing || state.editLoad is EditLoadStatus.Ready
    LaunchedEffect(fieldReady) {
        if (fieldReady) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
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
                            enabled = !state.submitStatus.isBusy,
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
                            IconButton(onClick = onDraftsClick, enabled = !state.submitStatus.isBusy) {
                                NubecitaIcon(
                                    name = NubecitaIconName.Article,
                                    contentDescription = stringResource(R.string.composer_drafts_action),
                                )
                            }
                        }
                        ComposerCharacterCounter(
                            graphemeCount = state.activePost.graphemeCount,
                            isOverLimit = state.activePost.isOverLimit,
                            contentDescription = counterContentDescription(state),
                            modifier = Modifier.padding(end = 12.dp),
                        )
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
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = TOOLBAR_CLEARANCE),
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
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    NubecitaAvatar(
                        model = state.author?.avatarUrl,
                        // Decorative: the name line beside it already says who is posting.
                        contentDescription = null,
                        size = AUTHOR_AVATAR_SIZE,
                        fallback =
                            state.author?.let {
                                avatarFallbackFor(did = it.did, handle = it.handle, displayName = it.displayName)
                            },
                    )
                    // Everything after the avatar lines up with the text column.
                    Column(modifier = Modifier.weight(1f)) {
                        state.author?.let { author ->
                            Text(
                                text = author.displayName.ifBlank { author.handle },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ComposerTextField(
                            textFieldState = textFieldState,
                            // In edit mode, only once the post is loaded and editable.
                            enabled = !state.submitStatus.isBusy && fieldReady,
                            // Until then the field stays blank: its "what's on your mind"
                            // prompt would read as a new post while the old one loads.
                            showPlaceholder = fieldReady,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp)
                                    .focusRequester(focusRequester)
                                    // Accepts pasted / keyboard-inserted images as
                                    // attachments; text still pastes as text.
                                    .contentReceiver(imagePasteReceiver)
                                    // Stable tag (surfaced as a bare resource-id via
                                    // testTagsAsResourceId) so the baseline-profile journey
                                    // can focus + type into the composer (nubecita-ioe5).
                                    .testTag("composer_text_field"),
                        )
                        ComposerSummaryLine(
                            selectedLangs = state.selectedLangs,
                            deviceLocaleTag = deviceLocaleTag,
                            // An edit can't change who may reply.
                            audience = state.audience.takeIf { state.replyToUri == null && !state.isEditing },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        ComposerEditNotice(
                            status = state.editLoad,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        // `@`-mention typeahead surface — renders only on
                        // Suggestions / NoResults, hidden in Idle / Querying.
                        // Sits between the text field and the attachment row
                        // so the IME's inset push naturally keeps it visible
                        // above the keyboard without explicit anchoring.
                        //
                        // Hidden entirely while submitting: the VM gates
                        // TypeaheadResultClicked on submitInFlight, so a
                        // tap during submit is a no-op. Rendering the rows
                        // would be a visible control that does nothing —
                        // hide them to match the actual behavior.
                        if (!state.submitStatus.isBusy) {
                            ComposerSuggestionList(
                                typeahead = state.typeahead,
                                onSuggestionClick = onSuggestionClick,
                                modifier = Modifier.bringIntoViewRequester(suggestionsRequester),
                            )
                        }
                        // A reopened draft whose images aren't all here says so
                        // where the images would be. Renders nothing otherwise.
                        DraftMediaNotice(
                            media = state.draftMedia,
                            onRemove = onRemoveDraftMedia,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        // Horizontally-scrolling strip of the picked attachments
                        // (thumbnail, ALT badge, remove; drag to reorder). Adding
                        // photos is the floating toolbar's job.
                        ComposerAttachmentRow(
                            attachments = state.activePost.attachments,
                            isSubmitting = state.submitStatus.isBusy,
                            onRemoveAttachment = onRemoveAttachment,
                            onMoveAttachment = onMoveAttachment,
                            onChipClick = onOpenAltEditor,
                        )
                        // Gallery required-alt hint: explains why Post is disabled when a
                        // >4-image gallery still has an undescribed photo. The chip ALT
                        // badges + the editor filmstrip show which ones.
                        if (state.activePost.isGalleryMissingAlt) {
                            Text(
                                text = stringResource(R.string.composer_alt_required_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        // External link-preview card — renders nothing when Idle. Below the
                        // attachment row (mutually exclusive with images) and above the quote
                        // section (a card may coexist with a quote).
                        ComposerLinkCard(
                            status = state.activePost.externalLink,
                            onRemove = onRemoveExternalLink,
                            modifier = Modifier.padding(top = 8.dp),
                            restoredUri =
                                state.activePost.restoredLink
                                    ?.takeUnless { it.isGif }
                                    ?.uri,
                        )
                        // Picked-GIF preview — mutually exclusive with images + the link card
                        // (the scanner is suppressed while a GIF is set), so at most one of
                        // these two cards renders.
                        state.activePost.pickedGif?.let { gif ->
                            ComposerGifCard(
                                gif = gif,
                                onRemove = onRemoveGif,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        // A GIF saved with a draft: only its URL survives, so it
                        // renders straight from that.
                        state.activePost.restoredLink?.takeIf { it.isGif && state.activePost.pickedGif == null }?.let { gif ->
                            ComposerGifCard(
                                gifUrl = gif.uri,
                                aspectRatio = gifAspectRatioOrNull(gif.uri),
                                alt = null,
                                onRemove = onRemoveGif,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        // Attached video — mutually exclusive with images, GIF and the
                        // link card, so at most one media card renders.
                        state.activePost.video?.let { video ->
                            ComposerVideoCard(
                                video = video,
                                // The flow, not a collected value: the screen must not read
                                // the fraction or it recomposes four times a second.
                                progressFlow = videoProgress,
                                onRemove = onRemoveVideo,
                                onRetry = onRetryVideoUpload,
                                onEditAlt = onEditVideoAlt,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        // Quote-mode section — renders nothing when not quoting
                        // (quotePostLoad == null). Sits at the bottom (below text +
                        // attachments), matching the reader's stacked layout: reply
                        // context on top, your text, then the quoted post.
                        ComposerQuoteSection(
                            status = state.activePost.quotePostLoad,
                            onRetryClick = onRetryQuoteLoad,
                            onRemoveClick = onRemoveQuote,
                        )
                    }
                }
            }
            val isSubmitting = state.submitStatus.isBusy
            // An edit adds no media: the embed stays as posted.
            val mediaLocked = state.draftMedia is DraftMedia.OnOtherDevice || state.isEditing
            ComposerFloatingToolbar(
                canPost = canPost(state, textFieldState),
                isSubmitting = isSubmitting,
                // GIF XOR photos: they share the single embed slot. Photos also
                // stop at the attachment cap.
                // A draft holding another device's media takes none from this
                // one until that media is removed (the notice offers it).
                canAddImage =
                    !isSubmitting &&
                        !mediaLocked &&
                        !state.activePost.hasGif &&
                        state.activePost.attachments.size < ComposerViewModel.MAX_ATTACHMENTS,
                canAddGif = !isSubmitting && !mediaLocked && state.activePost.attachments.isEmpty(),
                showAudience = state.replyToUri == null && !state.isEditing,
                onPostClick = onSubmit,
                onAddImageClick = onAddImageClick,
                onGifClick = onGifChipClick,
                onLanguageClick = onLanguageChipClick,
                onAudienceClick = onAudienceChipClick,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .imePadding()
                        .padding(bottom = 16.dp),
                isEdit = state.isEditing,
            )
        }
    }
}

/** Bottom padding that lets the body's last element scroll clear of the floating toolbar. */
private val TOOLBAR_CLEARANCE = 104.dp

/**
 * Horizontally-scrolling `LazyRow` of [ComposerAttachmentChip]s for the
 * picked attachments, beneath the composer's text. Adding photos is the
 * floating toolbar's job.
 *
 * The LazyRow uses each attachment's URI string as its stable key so
 * Compose can survive list reorderings without re-laying-out the
 * surviving chips. The remove-button on each chip is gated off
 * during submission — once the upload pipeline starts reading the list,
 * mutations would race the parallel `awaitAll()` in the repository.
 */
@Composable
private fun ComposerAttachmentRow(
    attachments: ImmutableList<ComposerAttachment>,
    isSubmitting: Boolean,
    onRemoveAttachment: (Int) -> Unit,
    onMoveAttachment: (Int, Int) -> Unit,
    onChipClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val attachmentCount = attachments.size
    // LazyRow item indices map 1:1 to attachment indices, so onMove can forward
    // them as-is.
    val listState = rememberLazyListState()
    val reorderableState =
        rememberReorderableLazyListState(listState) { from, to ->
            onMoveAttachment(from.index, to.index)
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (attachmentCount > 0) {
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = attachments,
                    // URI strings are unique within a single composer
                    // session — the picker doesn't return the same URI
                    // twice and the reducer doesn't dedup beyond that.
                    key = { _, item -> item.uri.toString() },
                ) { index, attachment ->
                    ReorderableItem(reorderableState, key = attachment.uri.toString()) { _ ->
                        ComposerAttachmentChip(
                            attachment = attachment,
                            enabled = !isSubmitting,
                            // Inline lambda capture is fine here — the
                            // LazyRow item subcomposition is bounded and
                            // `onRemoveAttachment` is already stable
                            // (hoisted via `remember(viewModel)` upstream).
                            onRemoveClick = { onRemoveAttachment(index) },
                            // Tap the chip to describe it (alt editor); long-press
                            // starts a drag-to-reorder; the X tap removes. Tap is
                            // gated off while submitting, matching remove/drag.
                            onClick = if (isSubmitting) null else ({ onChipClick(index) }),
                            // Disabled while submitting (the upload pipeline
                            // reads the list — mutations would race awaitAll).
                            modifier = Modifier.longPressDraggableHandle(enabled = !isSubmitting),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Submit allowed iff: there's content, not over-limit, not in flight,
 * not already succeeded. Reply-mode parent-loaded gate is enforced
 * by the VM's `canSubmit`; this UI gate is a strict subset so the
 * button stays disabled in those cases too.
 *
 * Reads the live text from [textFieldState] rather than mirroring
 * it onto state — see ComposerViewModel's text-ownership exception
 * Kdoc.
 */
internal fun canPost(
    state: ComposerState,
    textFieldState: TextFieldState,
): Boolean {
    if (state.isEditing) {
        val post = (state.editLoad as? EditLoadStatus.Ready)?.post ?: return false
        // A post with media, a link card or a quote may have no text — mirrors
        // the VM's save gate.
        return (textFieldState.text.isNotBlank() || post.hasEmbed) &&
            !state.activePost.isOverLimit &&
            !state.submitStatus.isBusy &&
            state.submitStatus !is ComposerSubmitStatus.Success
    }
    val post = state.activePost
    // A loaded quote counts as content — an empty-text quote post is valid
    // (the embed is the content), mirroring the VM's canSubmit.
    if (!post.hasContent(textFieldState.text)) return false
    // A draft whose images are on another device can't be posted from here —
    // mirrors the VM gate.
    if (state.draftMedia is DraftMedia.OnOtherDevice) return false
    // An attached video must finish uploading first. A post must never be
    // created that silently drops it — if the user attached one, either it
    // ships or the post does not. Failed stays disabled too, so the retry
    // affordance is the only way forward.
    post.video?.let { if (!it.isReady) return false }
    if (post.isOverLimit) return false
    // Gallery (>4 images) requires alt on every photo — mirrors the VM gate.
    if (post.isGalleryMissingAlt) return false
    // Reply-mode requires the parent to be Loaded — without the
    // parent's CID we can't construct the reply ref. The VM's
    // `canSubmit` enforces the same gate; mirroring it here keeps
    // the button disabled instead of just silently rejecting the
    // tap.
    if (state.replyToUri != null && state.replyParentLoad !is ParentLoadStatus.Loaded) return false
    // Quote-mode requires the quote Loaded and quotable — same gate as the VM.
    if (post.quotePostUri != null && post.quotePostLoad !is QuoteLoadStatus.Loaded) return false
    val quoteLoad = post.quotePostLoad
    if (quoteLoad is QuoteLoadStatus.Loaded && !quoteLoad.post.canViewerQuote) return false
    return when (state.submitStatus) {
        ComposerSubmitStatus.Idle -> true
        is ComposerSubmitStatus.Error -> true
        ComposerSubmitStatus.Submitting -> false
        ComposerSubmitStatus.SavingDraft -> false
        ComposerSubmitStatus.Success -> false
    }
}

@Composable
private fun counterContentDescription(state: ComposerState): String {
    val limit = ComposerViewModel.MAX_GRAPHEMES
    val post = state.activePost
    return when (counterAnnouncement(post.graphemeCount, limit, post.isOverLimit)) {
        CounterAnnouncement.OverGraphemes -> stringResource(R.string.composer_chars_over_limit, post.graphemeCount - limit)
        CounterAnnouncement.TextTooLong -> stringResource(R.string.composer_text_too_long)
        CounterAnnouncement.Remaining -> {
            val remaining = max(0, limit - post.graphemeCount)
            // `pluralStringResource` selects the right grammatical form per
            // locale's CLDR rules ("1 character remaining" vs "N characters
            // remaining"). The first int is the quantity used for selection;
            // the second is the formatted argument substituted into `%1$d`.
            pluralStringResource(R.plurals.composer_chars_remaining, remaining, remaining)
        }
    }
}

/** MIME for the synthesized single-item alt entry. Never uploaded — the video already has a blob. */
private const val VIDEO_ALT_MIME = "video/mp4"

/** [ComposerScreen]'s own width before its first measure. */
private const val UNMEASURED_WIDTH = -1

/** Posting-identity avatar beside the text field. */
private val AUTHOR_AVATAR_SIZE = 40.dp
