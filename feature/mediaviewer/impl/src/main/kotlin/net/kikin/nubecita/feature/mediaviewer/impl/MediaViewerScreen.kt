@file:OptIn(ExperimentalMaterial3Api::class)

package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import net.kikin.nubecita.core.analytics.ReviewTrigger
import net.kikin.nubecita.core.common.input.isChromeActivityKey
import net.kikin.nubecita.core.common.input.tabFocusDirection
import net.kikin.nubecita.core.common.navigation.LocalAnimatedVisibilityScope
import net.kikin.nubecita.core.common.navigation.LocalAppWindowOpener
import net.kikin.nubecita.core.common.navigation.LocalGalleryStateSync
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.SharedImageCorners
import net.kikin.nubecita.core.common.navigation.SharedImageSurfaces
import net.kikin.nubecita.core.common.navigation.postImageMemoryCacheKey
import net.kikin.nubecita.core.common.navigation.sharedImageModifier
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEffect
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEvent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsSheetContent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsViewModel
import net.kikin.nubecita.core.review.requestReviewIfEligible
import net.kikin.nubecita.designsystem.adaptive.PostCommentsSheetScaffold
import net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet
import net.kikin.nubecita.designsystem.component.NubecitaOverlayIconButton
import net.kikin.nubecita.designsystem.component.NubecitaOverlayPill
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.component.PostRepostAction
import net.kikin.nubecita.designsystem.component.PostRepostSheet
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.rememberHasHardwareKeyboard
import net.kikin.nubecita.designsystem.spacing
import net.kikin.nubecita.designsystem.spatial.SpatialRoutePhase
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.spatialRoutePhase
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import kotlin.time.Duration.Companion.seconds

private val CHROME_AUTO_FADE_DELAY = 5.seconds
private const val SWIPE_DOWN_DISMISS_THRESHOLD_DP: Int = 120
private const val MIN_ZOOM_TOLERANCE: Float = 0.02f
private const val INITIAL_FOCUS_ATTEMPTS: Int = 10

@Suppress("ktlint:compose:vm-forwarding-check", "ComposeViewModelForwarding")
@Composable
internal fun MediaViewerScreen(
    onDismiss: () -> Unit,
    onOpenInMainShell: (NavKey) -> Unit,
    onNavigate: (NavKey) -> Unit,
    isStillOnBackStack: () -> Boolean,
    viewModel: MediaViewerViewModel,
    modifier: Modifier = Modifier,
    commentsViewModel: PostCommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val commentsState by commentsViewModel.uiState.collectAsStateWithLifecycle()
    val isCommentsOpen = (state.loadStatus as? MediaViewerLoadStatus.Loaded)?.isCommentsOpen == true
    val currentOnNavigate by rememberUpdatedState(onNavigate)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val windowOpener = LocalAppWindowOpener.current
    val currentWindowOpener by rememberUpdatedState(windowOpener)
    val currentOnOpenInMainShell by rememberUpdatedState(onOpenInMainShell)
    val reviewActivity = LocalActivity.current

    val onRetry = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.Retry) } }
    val onDismissRequest = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnDismissRequest) } }
    val onPageChange = remember(viewModel) { { i: Int -> viewModel.handleEvent(MediaViewerEvent.OnPageChanged(i)) } }
    val onTapImage = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnTapImage) } }
    val onAltBadgeClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnAltBadgeClick) } }
    val onAltSheetDismiss = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnAltSheetDismiss) } }
    val onChromeAutoFadeTimeout = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnChromeAutoFadeTimeout) } }
    val onSaveClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnSaveClick) } }
    val onOpenInNewWindowClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnOpenInNewWindowClick) } }
    val onAuthorClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnAuthorClick) } }
    val onCaptionClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnCaptionClick) } }
    val onCommentsClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnCommentsClick) } }
    val onCommentsDismiss = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnCommentsDismiss) } }
    val onRepostClick = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnRepostClick) } }
    val onRepostDismiss = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnRepostDismiss) } }
    val onInteraction = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnChromeInteraction) } }
    val onKeyboardActivity = remember(viewModel) { { viewModel.handleEvent(MediaViewerEvent.OnKeyboardActivity) } }

    LaunchedEffect(Unit) { viewModel.handleEvent(MediaViewerEvent.Load) }

    val snackbarHostState = remember { SnackbarHostState() }
    val postCallbacks = rememberMediaViewerInteractions(viewModel, snackbarHostState, onNavigate)
    val savedMessage by rememberUpdatedState(stringResource(R.string.mediaviewer_save_success))
    val retrievalFailedMessage by rememberUpdatedState(stringResource(R.string.mediaviewer_save_failed_retrieval))
    val storageFailedMessage by rememberUpdatedState(stringResource(R.string.mediaviewer_save_failed_storage))

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                MediaViewerEffect.Dismiss -> currentOnDismiss()
                is MediaViewerEffect.OpenInMainShell -> currentOnOpenInMainShell(effect.route)
                is MediaViewerEffect.MoveToNewWindow -> {
                    currentWindowOpener?.open(effect.route)
                    currentOnDismiss()
                }
                is MediaViewerEffect.ShowSaveOutcome ->
                    launch {
                        snackbarHostState.showSnackbar(
                            when (effect.outcome) {
                                MediaViewerSaveOutcome.Saved -> savedMessage
                                MediaViewerSaveOutcome.RetrievalFailed -> retrievalFailedMessage
                                MediaViewerSaveOutcome.StorageFailed -> storageFailedMessage
                            },
                        )
                    }
            }
        }
    }

    LaunchedEffect(isCommentsOpen) {
        commentsViewModel.handleEvent(
            if (isCommentsOpen) {
                PostCommentsEvent.OpenComments(viewModel.postUri)
            } else {
                PostCommentsEvent.DismissComments
            },
        )
    }

    val signIn by rememberUpdatedState(LocalSignInLauncher.current)
    LaunchedEffect(commentsViewModel) {
        commentsViewModel.effects.collect { effect ->
            when (effect) {
                is PostCommentsEffect.NavigateToComposer -> {
                    if (effect.closeSheet) viewModel.handleEvent(MediaViewerEvent.OnCommentsDismiss)
                    currentOnNavigate(ComposerRoute(replyToUri = effect.parentPostUri))
                }
                is PostCommentsEffect.RequireSignIn -> {
                    viewModel.handleEvent(MediaViewerEvent.OnCommentsDismiss)
                    signIn.request(effect.action, effect.trigger)
                }
                is PostCommentsEffect.ShowError -> launch { snackbarHostState.showSnackbar(effect.message) }
            }
        }
    }

    // Back with a sheet open closes the sheet. Otherwise this handler is off
    // and back goes to NavDisplay, which pops the viewer as a predictive
    // back: the transition, shared image included, follows the gesture. An
    // always-on handler here took the gesture from NavDisplay, so nothing
    // moved until release (nubecita-mdmd.3).
    val loaded = state.loadStatus as? MediaViewerLoadStatus.Loaded
    BackHandler(enabled = loaded != null && (loaded.isAltSheetOpen || loaded.isCommentsOpen)) {
        if (loaded?.isAltSheetOpen == true) {
            viewModel.handleEvent(MediaViewerEvent.OnAltSheetDismiss)
        } else {
            viewModel.handleEvent(MediaViewerEvent.OnDismissRequest)
        }
    }

    // Closing after looking at a post's images is a natural pause for a
    // review prompt; closing an error or a still-loading viewer isn't, and
    // neither is leaving for another route. Asked when the viewer leaves
    // composition having been closed, so every way out (back gesture, close
    // button, swipe down) asks exactly once. Leaving composition alone isn't
    // closing: rotation disposes it, and so does a route pushed on top (the
    // composer, for a reply), after which the viewer comes back. Only a
    // viewer no longer on the back stack was closed. The state is read from
    // the VM, not the composed `state`: leaving for a route sets
    // isLeavingForRoute and navigates in the same turn, and the leaving entry
    // can be disposed (its lifecycle-aware collection already stopped)
    // before it recomposes with that update.
    val currentIsStillOnBackStack by rememberUpdatedState(isStillOnBackStack)
    DisposableEffect(reviewActivity, viewModel) {
        onDispose {
            val status = viewModel.uiState.value.loadStatus
            if (reviewActivity != null &&
                !reviewActivity.isChangingConfigurations &&
                !currentIsStillOnBackStack() &&
                status is MediaViewerLoadStatus.Loaded &&
                !status.isLeavingForRoute
            ) {
                reviewActivity.requestReviewIfEligible(ReviewTrigger.MediaExit)
            }
        }
    }

    val isSpatialUiEnabled = rememberSpatialSessionEnvironment().isSpatialUiEnabled
    val floating = remember(isSpatialUiEnabled) { if (isSpatialUiEnabled) FloatingPhotoState() else null }
    PostCommentsSheetScaffold(
        isCommentsOpen = isCommentsOpen,
        onDismiss = onCommentsDismiss,
        modifier = modifier,
        commentsContent = {
            PostCommentsSheetContent(
                state = commentsState,
                onLikeClick = { comment -> commentsViewModel.handleEvent(PostCommentsEvent.LikeComment(comment.id)) },
                onRetryClick = { commentsViewModel.handleEvent(PostCommentsEvent.RetryLoad) },
                onRefresh = { commentsViewModel.handleEvent(PostCommentsEvent.Refresh) },
                onOpenComposer = { commentsViewModel.handleEvent(PostCommentsEvent.OpenComposer) },
                onAuthorClick = { author ->
                    viewModel.handleEvent(MediaViewerEvent.OnOpenInMainShell(Profile(handle = author.did)))
                },
                onCommentClick = { comment ->
                    viewModel.handleEvent(MediaViewerEvent.OnOpenInMainShell(PostDetailRoute(postUri = comment.id)))
                },
            )
        },
    ) {
        val screen: @Composable () -> Unit = {
            MediaViewerScreenContent(
                state = state,
                onRetry = onRetry,
                onDismissRequest = onDismissRequest,
                onPageChange = onPageChange,
                onTapImage = onTapImage,
                onAltBadgeClick = onAltBadgeClick,
                onAltSheetDismiss = onAltSheetDismiss,
                onChromeAutoFadeTimeout = onChromeAutoFadeTimeout,
                onSaveClick = onSaveClick,
                onOpenInNewWindowClick = if (windowOpener == null) null else onOpenInNewWindowClick,
                postUri = viewModel.postUri,
                contextKey = viewModel.contextKey,
                snackbarHostState = snackbarHostState,
                postCallbacks = postCallbacks,
                onAuthorClick = onAuthorClick,
                onCaptionClick = onCaptionClick,
                onCommentsClick = onCommentsClick,
                onRepostClick = onRepostClick,
                onRepostDismiss = onRepostDismiss,
                onInteraction = onInteraction,
                onKeyboardActivity = onKeyboardActivity,
                floating = floating,
            )
        }
        if (floating == null) screen() else FloatingPhoto(content = screen)
    }
}

@Composable
internal fun MediaViewerScreenContent(
    state: MediaViewerState,
    onRetry: () -> Unit,
    onDismissRequest: () -> Unit,
    onPageChange: (Int) -> Unit,
    onTapImage: () -> Unit,
    onAltBadgeClick: () -> Unit,
    onAltSheetDismiss: () -> Unit,
    onChromeAutoFadeTimeout: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
    postUri: String = "",
    contextKey: String = "",
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    postCallbacks: PostCallbacks = PostCallbacks(),
    onAuthorClick: () -> Unit = {},
    onCaptionClick: () -> Unit = {},
    onCommentsClick: () -> Unit = {},
    onRepostClick: () -> Unit = {},
    onRepostDismiss: () -> Unit = {},
    onInteraction: () -> Unit = {},
    onKeyboardActivity: () -> Unit = {},
    // Null where a new window isn't offered.
    onOpenInNewWindowClick: (() -> Unit)? = null,
    // Android XR Full Space, where the photo floats by itself and the post details below it.
    floating: FloatingPhotoState? = null,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = if (floating == null) Color.Black else Color.Transparent,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (val status = state.loadStatus) {
                MediaViewerLoadStatus.Loading -> if (floating == null) LoadingState() else FloatingStatus { LoadingState() }
                is MediaViewerLoadStatus.Error -> {
                    val errorState: @Composable () -> Unit = {
                        ErrorState(
                            error = status.error,
                            onRetry = onRetry,
                            onDismiss = onDismissRequest,
                        )
                    }
                    if (floating == null) errorState() else FloatingStatus(content = errorState)
                }
                is MediaViewerLoadStatus.Loaded ->
                    LoadedState(
                        status = status,
                        postUri = postUri,
                        contextKey = contextKey,
                        onPageChange = onPageChange,
                        onTapImage = onTapImage,
                        onAltBadgeClick = onAltBadgeClick,
                        onAltSheetDismiss = onAltSheetDismiss,
                        onChromeAutoFadeTimeout = onChromeAutoFadeTimeout,
                        onDismissRequest = onDismissRequest,
                        onSaveClick = onSaveClick,
                        onOpenInNewWindowClick = onOpenInNewWindowClick,
                        postCallbacks = postCallbacks,
                        onAuthorClick = onAuthorClick,
                        onCaptionClick = onCaptionClick,
                        onCommentsClick = onCommentsClick,
                        onRepostClick = onRepostClick,
                        onRepostDismiss = onRepostDismiss,
                        onInteraction = onInteraction,
                        onKeyboardActivity = onKeyboardActivity,
                        floating = floating,
                    )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            )
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        NubecitaWavyProgressIndicator(color = Color.White)
    }
}

@Composable
private fun ErrorState(
    error: MediaViewerError,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        NubecitaOverlayIconButton(
            icon = NubecitaIconName.Close,
            accessibilityLabel = stringResource(R.string.mediaviewer_close_content_description),
            onClick = onDismiss,
            modifier = Modifier.padding(MaterialTheme.spacing.s2).align(Alignment.TopStart),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = error.localizedMessage(),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(16.dp))
            if (error !is MediaViewerError.NoImages) {
                Button(onClick = onRetry) {
                    Text(stringResource(R.string.mediaviewer_retry))
                }
            }
        }
    }
}

@Composable
private fun LoadedState(
    status: MediaViewerLoadStatus.Loaded,
    postUri: String,
    contextKey: String,
    onPageChange: (Int) -> Unit,
    onTapImage: () -> Unit,
    onAltBadgeClick: () -> Unit,
    onAltSheetDismiss: () -> Unit,
    onChromeAutoFadeTimeout: () -> Unit,
    onDismissRequest: () -> Unit,
    onSaveClick: () -> Unit,
    onOpenInNewWindowClick: (() -> Unit)?,
    postCallbacks: PostCallbacks,
    onAuthorClick: () -> Unit,
    onCaptionClick: () -> Unit,
    onCommentsClick: () -> Unit,
    onRepostClick: () -> Unit,
    onRepostDismiss: () -> Unit,
    onInteraction: () -> Unit,
    onKeyboardActivity: () -> Unit,
    floating: FloatingPhotoState?,
    modifier: Modifier = Modifier,
) {
    val pagerState =
        rememberPagerState(
            initialPage = status.currentIndex,
            pageCount = { status.images.size },
        )
    val currentOnPageChange by rememberUpdatedState(onPageChange)
    val currentOnChromeAutoFadeTimeout by rememberUpdatedState(onChromeAutoFadeTimeout)
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val gallerySync = LocalGalleryStateSync.current
    val currentStatus by rememberUpdatedState(status)
    val currentOnKeyboardActivity by rememberUpdatedState(onKeyboardActivity)

    // Hardware keyboard support. Every handler below reacts to key events only,
    // so touch input never reaches them.
    val hasHardwareKeyboard = rememberHasHardwareKeyboard()
    val inputModeManager = LocalInputModeManager.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val keyboardFocus = remember { MediaViewerKeyboardFocus() }
    var isFocusInTopChrome by remember { mutableStateOf(false) }
    var isFocusInDetails by remember { mutableStateOf(false) }
    // A control the keyboard is on must not fade out from under it. Touch
    // input switches the input mode back and the normal fade resumes.
    val keyboardHoldsChrome =
        (isFocusInTopChrome || isFocusInDetails) && inputModeManager.inputMode == InputMode.Keyboard

    var activePageZoomFraction by remember { mutableFloatStateOf(0f) }
    val isAtMinZoom = activePageZoomFraction <= MIN_ZOOM_TOLERANCE

    if (floating != null) {
        SideEffect { floating.isAtMinZoom = isAtMinZoom }
    }
    // Dimming would show the see-through sides of the panel as grey bars.
    val sheetScrim = if (floating == null) BottomSheetDefaults.ScrimColor else Color.Transparent

    val swipeDownThresholdPx = with(LocalDensity.current) { SWIPE_DOWN_DISMISS_THRESHOLD_DP.dp.toPx() }
    var dismissDragOffset by remember { mutableFloatStateOf(0f) }
    val dismissDraggableState =
        rememberDraggableState { delta ->
            dismissDragOffset = (dismissDragOffset + delta).coerceAtLeast(0f)
        }

    LaunchedEffect(pagerState, postUri) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                if (postUri.isNotBlank()) {
                    gallerySync.setActiveIndex(postUri, page)
                }
                currentOnPageChange(page)
            }
    }

    LaunchedEffect(
        status.isChromeVisible,
        status.currentIndex,
        status.isSaving,
        status.isCommentsOpen,
        status.isRepostSheetOpen,
        status.chromeInteractions,
        keyboardHoldsChrome,
    ) {
        if (status.isChromeVisible &&
            !status.isSaving &&
            !status.isCommentsOpen &&
            !status.isRepostSheetOpen &&
            !keyboardHoldsChrome
        ) {
            kotlinx.coroutines.delay(CHROME_AUTO_FADE_DELAY)
            currentOnChromeAutoFadeTimeout()
        }
    }

    // A Tab that revealed the faded controls also moves focus, once they are
    // composed: forward to Close, back to the last post action. Any run takes
    // the pending move, so it cannot linger until a later (touch) reveal.
    LaunchedEffect(status.isChromeVisible) {
        if (!status.isChromeVisible) {
            // The controls left composition without reporting a focus change,
            // so the hold flags would otherwise stay set.
            isFocusInTopChrome = false
            isFocusInDetails = false
        }
        val direction = keyboardFocus.pendingMove ?: return@LaunchedEffect
        keyboardFocus.pendingMove = null
        if (status.isChromeVisible) keyboardFocus.focusChrome(direction)
    }

    val transition = LocalAnimatedVisibilityScope.current?.transition
    val detailsWindow =
        if (floating != null) {
            // No keys on the way out: it would take the focus back from the composer opening in its place.
            rememberDetailsWindow(hasKeys = hasHardwareKeyboard && transition.spatialRoutePhase() != SpatialRoutePhase.Closing)
        } else {
            null
        }
    val detailsPlacement =
        postDetailsPlacement(
            floatsBelow = floating != null,
            isTransitionRunning =
                floating != null && transition != null && isSharedTransitionRunning(transition.currentState, transition.targetState),
        )

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(detailsWindow?.photoKeys ?: Modifier)
                // The keyboard's tap: any key but Esc / Back shows the controls
                // and restarts their fade, and is otherwise left alone, so Esc
                // still closes the viewer in one press. Only a Tab that finds
                // the controls hidden is held back until they are on screen.
                .onPreviewKeyEvent { event ->
                    val wasHidden = !currentStatus.isChromeVisible
                    val isActivity =
                        isChromeActivityKey(
                            key = event.key,
                            type = event.type,
                            isRepeat = event.nativeKeyEvent.repeatCount > 0,
                            isChromeVisible = !wasHidden,
                        )
                    if (!isActivity) return@onPreviewKeyEvent false
                    currentOnKeyboardActivity()
                    val tabDirection = event.tabFocusDirection()
                    if (wasHidden && tabDirection != null) {
                        keyboardFocus.pendingMove = tabDirection
                        true
                    } else {
                        // Visible controls: a move left over from an earlier
                        // hidden-chrome Tab no longer applies.
                        keyboardFocus.pendingMove = null
                        false
                    }
                }.draggable(
                    orientation = Orientation.Vertical,
                    state = dismissDraggableState,
                    enabled = isAtMinZoom,
                    onDragStarted = { dismissDragOffset = 0f },
                    onDragStopped = {
                        if (dismissDragOffset >= swipeDownThresholdPx) {
                            currentOnDismissRequest()
                        }
                        dismissDragOffset = 0f
                    },
                ).then(detailsWindow?.photoFocusParking ?: Modifier),
    ) {
        val chromeEnter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec())
        val chromeExit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
        // Focus order follows composition order: Close and the other top
        // controls, then the post details, then the image. zIndex restores the
        // original draw (and hit-test) order: pager, then details, then the
        // top controls, so the details' gradient never dims Close / ALT / save.
        AnimatedVisibility(
            visible = status.isChromeVisible,
            enter = chromeEnter,
            exit = chromeExit,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .zIndex(2f)
                    .then(
                        if (floating == null) {
                            Modifier
                        } else {
                            Modifier.onPhoto(floating, pagerState) { status.images.getOrNull(it)?.aspectRatio }
                        },
                    ).onFocusChanged { isFocusInTopChrome = it.hasFocus },
        ) {
            OverlayChrome(
                currentIndex = status.currentIndex,
                totalImages = status.images.size,
                hasAltText = !status.images[status.currentIndex].altText.isNullOrBlank(),
                canSave = status.canSave,
                isSaving = status.isSaving,
                onClose = onDismissRequest,
                onAltBadgeClick = onAltBadgeClick,
                onSaveClick = onSaveClick,
                onOpenInNewWindowClick = onOpenInNewWindowClick,
                closeFocusRequester = keyboardFocus.close,
            )
        }

        AnimatedVisibility(
            visible = status.isChromeVisible && detailsPlacement == PostDetailsPlacement.OverPhoto,
            enter = chromeEnter,
            exit = chromeExit,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .zIndex(1f)
                    .onFocusChanged { isFocusInDetails = it.hasFocus },
        ) {
            PostDetailsOverlay(
                post = status.post,
                callbacks = postCallbacks,
                onAuthorClick = onAuthorClick,
                onCaptionClick = onCaptionClick,
                onCommentsClick = onCommentsClick,
                onRepostClick = onRepostClick,
                onInteraction = onInteraction,
                lastControlFocusRequester = keyboardFocus.lastControl,
            )
        }

        if (detailsWindow != null && detailsPlacement == PostDetailsPlacement.BelowPanel) {
            // Always there: it covers nothing, and what the wearer is about to select must not fade.
            detailsWindow.Below {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s2),
                ) {
                    if (status.images.size > 1) PhotoStrip(status.images, pagerState)
                    PostDetailsCard(
                        post = status.post,
                        callbacks = postCallbacks,
                        onAuthorClick = onAuthorClick,
                        onCaptionClick = onCaptionClick,
                        onCommentsClick = onCommentsClick,
                        onRepostClick = onRepostClick,
                        onInteraction = onInteraction,
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = isAtMinZoom,
        ) { page ->
            val image = status.images[page]
            val zoomableState = rememberZoomableImageState(rememberZoomableState())
            val isActivePage = page == pagerState.currentPage

            LaunchedEffect(isActivePage, zoomableState, floating) {
                if (isActivePage) {
                    floating?.photoBounds = { zoomableState.zoomableState.photoBounds }
                    snapshotFlow { zoomableState.zoomableState.zoomFraction ?: 0f }
                        .collect { activePageZoomFraction = it }
                }
            }

            val context = LocalContext.current
            // The placeholder is the card's already-decoded thumbnail, keyed
            // exactly as the card wrote it, so the first frame is the image
            // rather than black. crossfade(false) because the thumbnail and the
            // fullsize are the same picture — a crossfade reads as a flicker.
            val imageRequest =
                remember(image.fullsizeUrl, page, postUri, contextKey) {
                    ImageRequest
                        .Builder(context)
                        .data(image.fullsizeUrl)
                        .apply {
                            if (postUri.isNotBlank() && contextKey != SharedImageSurfaces.NONE) {
                                placeholderMemoryCacheKey(
                                    postImageMemoryCacheKey(contextKey, postUri, page),
                                )
                                crossfade(false)
                            }
                        }.build()
                }

            // Only the page the user is actually on takes part in the
            // transition — every composed page registering at once would
            // animate the off-screen neighbours too. Gating `enabled` rather
            // than the whole call keeps the registration stable across swipes.
            val sharedModifier =
                sharedImageModifier(
                    postUri = postUri,
                    index = page,
                    enabled = isActivePage && !status.isLeavingForRoute,
                    surface = contextKey,
                    // Inverted relative to the card: the viewer rests square
                    // and rounds off toward the card's radius as it shrinks.
                    cornerRadius = if (floating == null) SharedImageCorners.VIEWER else SharedImageCorners.CARD,
                    peerCornerRadius = SharedImageCorners.CARD,
                )

            // While the shared transition runs, lay the image out at the
            // rect `ContentScale.Fit` draws into, not the whole screen. Only
            // the arriving side of a shared element draws, so on the way back
            // it is the card's cropped image drawn into the viewer's bounds:
            // full-screen bounds showed it full-bleed for a frame before it
            // shrank (nubecita-mdmd.2). At rest the image takes the whole
            // screen again so zoom and pan gestures do. A Fit image draws the
            // same pixels in either box, so the switch is invisible. With no
            // declared aspect ratio there is no fitted rect to use; those keep
            // the full-screen layout.
            val transitionScope = LocalAnimatedVisibilityScope.current
            val fittedRatio =
                image.aspectRatio?.takeIf {
                    // A malformed 0-sized wire dimension yields 0 or NaN (which
                    // Modifier.aspectRatio rejects with a crash) or Infinity
                    // (a zero-height image); fall back to fillMaxSize.
                    it.isFinite() &&
                        it > 0f &&
                        transitionScope != null &&
                        isSharedTransitionRunning(
                            current = transitionScope.transition.currentState,
                            target = transitionScope.transition.targetState,
                        )
                }
            val pageFocusRequester = remember { FocusRequester() }
            DisposableEffect(page, pageFocusRequester) {
                keyboardFocus.pages[page] = pageFocusRequester
                onDispose { keyboardFocus.pages.remove(page, pageFocusRequester) }
            }
            // With a keyboard attached, the image on screen takes focus when
            // the viewer opens, so the first key reaches the handlers here.
            // Not before the shared-image transition ends: focus taken during
            // it is lost when the image leaves the transition overlay.
            val isTransitionRunning =
                transitionScope != null &&
                    isSharedTransitionRunning(
                        current = transitionScope.transition.currentState,
                        target = transitionScope.transition.targetState,
                    )
            if (hasHardwareKeyboard && page == status.currentIndex && !isTransitionRunning) {
                LaunchedEffect(pageFocusRequester) {
                    // The image's focus target is composed during layout, after
                    // this effect first runs, so try again on the next frames.
                    var attempts = INITIAL_FOCUS_ATTEMPTS
                    while (keyboardFocus.needsInitialFocus && attempts-- > 0) {
                        if (pageFocusRequester.requestFocus()) {
                            keyboardFocus.needsInitialFocus = false
                        } else {
                            withFrameNanos { }
                        }
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .focusRequester(pageFocusRequester)
                        .then(detailsWindow?.pageFocusAnchor { page == pagerState.currentPage } ?: Modifier)
                        .onPreviewKeyEvent { event ->
                            // Tab leaves the image for the controls: forward to
                            // Close, back to the last post action. Left to the
                            // focus system, Tab would walk into the off-screen
                            // pages, which the pager composes on demand.
                            val tabDirection = event.tabFocusDirection()
                            if (tabDirection != null) {
                                return@onPreviewKeyEvent keyboardFocus.focusChrome(tabDirection)
                            }
                            // Left / Right turn the page at minimum zoom; zoomed,
                            // they stay with telephoto for panning.
                            val target =
                                arrowKeyPage(
                                    key = event.key,
                                    type = event.type,
                                    isModifierPressed =
                                        event.isShiftPressed || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
                                    isAtMinZoom = (zoomableState.zoomableState.zoomFraction ?: 0f) <= MIN_ZOOM_TOLERANCE,
                                    isRtl = isRtl,
                                    currentPage = pagerState.targetPage,
                                    pageCount = pagerState.pageCount,
                                ) ?: return@onPreviewKeyEvent false
                            scope.launch {
                                pagerState.animateScrollToPage(target)
                                keyboardFocus.pages[target]?.requestFocus()
                            }
                            true
                        },
                contentAlignment = Alignment.Center,
            ) {
                // Ctrl + mouse wheel zooms around the pointer. Telephoto's own
                // wheel shortcut wants Alt; Ctrl is what desktop users reach
                // for. Consumed, so the pager never sees it. A plain wheel and
                // every touch gesture pass straight through.
                val zoomSteps = remember(zoomableState) { Channel<ZoomStep>(Channel.UNLIMITED) }
                LaunchedEffect(zoomSteps) {
                    applyZoomSteps(zoomSteps) { factor, centroid ->
                        zoomableState.zoomableState.zoomBy(
                            zoomFactor = factor,
                            centroid = centroid,
                            animationSpec = SnapSpec(),
                        )
                    }
                }
                val wheelZoom =
                    Modifier.pointerInput(zoomSteps) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type != PointerEventType.Scroll) continue
                                val changes = event.changes.filterNot { it.isConsumed }
                                val pointer = changes.firstOrNull() ?: continue
                                val factor =
                                    scrollZoomFactor(
                                        scrollDeltaY = changes.sumOf { it.scrollDelta.y.toDouble() }.toFloat(),
                                        isCtrlPressed = event.keyboardModifiers.isCtrlPressed,
                                    ) ?: continue
                                changes.forEach { it.consume() }
                                zoomSteps.trySend(ZoomStep(factor, pointer.position))
                            }
                        }
                    }
                val photoCorners =
                    if (floating == null) {
                        Modifier
                    } else {
                        Modifier.roundPhotoCorners(SharedImageCorners.CARD) { zoomableState.zoomableState.photoBounds }
                    }
                if (floating != null && !zoomableState.isImageDisplayed && !zoomableState.isPlaceholderDisplayed) {
                    PhotoPlaceholder(image.aspectRatio)
                }
                ZoomableAsyncImage(
                    model = imageRequest,
                    contentDescription = image.altText,
                    state = zoomableState,
                    modifier =
                        if (fittedRatio != null) {
                            Modifier.aspectRatio(fittedRatio).then(sharedModifier)
                        } else {
                            Modifier
                                .fillMaxSize()
                                .then(sharedModifier)
                                .then(photoCorners)
                                .then(wheelZoom)
                        },
                    contentScale = ContentScale.Fit,
                    onClick = { onTapImage() },
                )
            }
        }

        // Outside the fading block, or the auto-fade would take it down mid-choice.
        if (status.isRepostSheetOpen) {
            PostRepostSheet(
                isReposted = status.post.viewer.isRepostedByViewer,
                scrimColor = sheetScrim,
                onDismiss = onRepostDismiss,
                onAction = { action ->
                    when (action) {
                        PostRepostAction.Repost -> postCallbacks.onRepost(status.post)
                        PostRepostAction.Quote -> postCallbacks.onQuote?.invoke(status.post)
                    }
                },
            )
        }

        if (status.isAltSheetOpen) {
            val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
            NubecitaModalBottomSheet(
                onDismissRequest = onAltSheetDismiss,
                sheetState = sheetState,
                scrimColor = sheetScrim,
            ) {
                Text(
                    text = status.images[status.currentIndex].altText.orEmpty(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                            .verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/**
 * Plain holder for the viewer's keyboard focus bookkeeping. Nothing here is
 * snapshot state: it is read and written only from key handlers and effects,
 * so it never recomposes anything.
 */
private class MediaViewerKeyboardFocus {
    /** Each composed page's requester, so a keyboard page turn can focus the page it lands on. */
    val pages = HashMap<Int, FocusRequester>()

    /** Where a Tab that revealed the hidden controls moves focus once they are composed. */
    var pendingMove: FocusDirection? = null

    var needsInitialFocus = true

    /** The first control in Tab order (Close) and the last one (the post's share action). */
    val close = FocusRequester()
    val lastControl = FocusRequester()

    /** Moves focus from the image into the controls; false if [direction] is not Tab's. */
    fun focusChrome(direction: FocusDirection): Boolean =
        when (direction) {
            FocusDirection.Next -> close.requestFocus()
            // In Full Space the post has a window of its own and there is no last control here. Left to
            // Compose, Shift+Tab would then go to the previous photo.
            FocusDirection.Previous -> lastControl.requestFocus() || close.requestFocus()
            else -> false
        }
}

@Composable
internal fun OverlayChrome(
    currentIndex: Int,
    totalImages: Int,
    hasAltText: Boolean,
    canSave: Boolean,
    isSaving: Boolean,
    onClose: () -> Unit,
    onAltBadgeClick: () -> Unit,
    onSaveClick: () -> Unit,
    closeFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    // Null where a new window isn't offered.
    onOpenInNewWindowClick: (() -> Unit)? = null,
) {
    val gap = MaterialTheme.spacing.s2
    val close: @Composable () -> Unit = {
        NubecitaOverlayIconButton(
            icon = NubecitaIconName.Close,
            accessibilityLabel = stringResource(R.string.mediaviewer_close_content_description),
            onClick = onClose,
            modifier = Modifier.focusRequester(closeFocusRequester),
        )
    }
    val pageIndicator: @Composable () -> Unit = {
        if (totalImages > 1) {
            NubecitaOverlayPill(
                text = stringResource(R.string.mediaviewer_page_indicator, currentIndex + 1, totalImages),
                modifier = Modifier.padding(top = gap),
            )
        }
    }
    val controls: @Composable () -> Unit = {
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasAltText) {
                NubecitaOverlayPill(
                    text = stringResource(R.string.mediaviewer_alt_badge_label),
                    onClick = onAltBadgeClick,
                    accessibilityLabel = stringResource(R.string.mediaviewer_alt_badge_content_description),
                )
            }
            if (onOpenInNewWindowClick != null) {
                NubecitaOverlayIconButton(
                    icon = NubecitaIconName.OpenInNew,
                    accessibilityLabel = stringResource(R.string.mediaviewer_open_in_new_window),
                    onClick = onOpenInNewWindowClick,
                )
            }
            if (canSave) {
                NubecitaOverlayIconButton(
                    icon = NubecitaIconName.Download,
                    accessibilityLabel = stringResource(R.string.mediaviewer_save_content_description),
                    onClick = onSaveClick,
                    busy = isSaving,
                )
            }
        }
    }
    Layout(
        contents = listOf(close, pageIndicator, controls),
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(gap),
    ) { (closeMeasurables, indicatorMeasurables, controlsMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val closeButton = closeMeasurables.map { it.measure(loose) }
        val indicator = indicatorMeasurables.map { it.measure(loose) }
        val atEnd = controlsMeasurables.map { it.measure(loose) }
        val width = constraints.maxWidth
        val buttonsHeight = (closeButton + atEnd).maxOf { it.height }
        val indicatorPlace =
            indicator.firstOrNull()?.let {
                val x = pageIndicatorX(width, closeButton.maxOf { it.width }, it.width, atEnd.maxOf { it.width }, gap.roundToPx())
                if (x == null) IntOffset((width - it.width) / 2, buttonsHeight) else IntOffset(x, 0)
            } ?: IntOffset.Zero
        val height = maxOf(buttonsHeight, indicatorPlace.y + (indicator.firstOrNull()?.height ?: 0))
        layout(width, constraints.constrainHeight(height)) {
            closeButton.forEach { it.placeRelative(0, 0) }
            indicator.forEach { it.placeRelative(indicatorPlace) }
            atEnd.forEach { it.placeRelative(width - it.width, 0) }
        }
    }
}

@Composable
private fun MediaViewerError.localizedMessage(): String =
    when (this) {
        MediaViewerError.Network -> stringResource(R.string.mediaviewer_error_network)
        MediaViewerError.Unauthenticated -> stringResource(R.string.mediaviewer_error_unauthenticated)
        MediaViewerError.NotFound -> stringResource(R.string.mediaviewer_error_not_found)
        MediaViewerError.NoImages -> stringResource(R.string.mediaviewer_error_no_images)
        is MediaViewerError.Unknown -> stringResource(R.string.mediaviewer_error_unknown)
    }

/**
 * The left edge of the page indicator in the row of buttons: the middle, or as far left of it as
 * the controls at the end need. Null when it doesn't fit there, as with a large font in a narrow
 * window.
 */
internal fun pageIndicatorX(
    width: Int,
    close: Int,
    indicator: Int,
    end: Int,
    gap: Int,
): Int? = minOf((width - indicator + 1) / 2, width - end - gap - indicator).takeIf { it >= close + gap }

/**
 * Whether the viewer's enter/exit transition is in progress: anything but
 * settled on screen. Pure so the rule is testable without a composition.
 */
internal fun isSharedTransitionRunning(
    current: EnterExitState,
    target: EnterExitState,
): Boolean = current != EnterExitState.Visible || target != EnterExitState.Visible
