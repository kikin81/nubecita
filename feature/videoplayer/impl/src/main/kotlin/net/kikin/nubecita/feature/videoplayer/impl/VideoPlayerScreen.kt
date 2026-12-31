package net.kikin.nubecita.feature.videoplayer.impl

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.ReviewTrigger
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalPipController
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.rememberIsInPipMode
import net.kikin.nubecita.core.common.screen.KeepScreenOnWhile
import net.kikin.nubecita.core.postinteractions.sharing.launchPostShare
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEffect
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEvent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsSheetContent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsViewModel
import net.kikin.nubecita.core.review.requestReviewIfEligible
import net.kikin.nubecita.designsystem.adaptive.PostCommentsSheetScaffold
import net.kikin.nubecita.designsystem.adaptive.isTabletopPosture
import net.kikin.nubecita.designsystem.input.rememberHasHardwareKeyboard
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.rememberTheaterMode
import net.kikin.nubecita.designsystem.spatial.spatialRoutePhase
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.videoplayer.impl.ui.CinemaPlayer
import net.kikin.nubecita.feature.videoplayer.impl.ui.VideoPlayerContent

/**
 * Stateful entry for the fullscreen video player.
 *
 * Hoists [VideoPlayerViewModel] and routes:
 *  - `VideoPlayerEvent` from the chrome composables back to the VM.
 *  - `VideoPlayerEffect.NavigateBack` to a `goBack()` on the OUTER
 *    NavDisplay (`MainNavigation` in `:app`). The route is
 *    `@OuterShell`-qualified per `VideoPlayerNavigationModule`, so
 *    dismissing the player pops the outer back stack back to `Main`,
 *    preserving the inner MainShell tab the user was on.
 *  - In Android XR Full Space, [CinemaPlayer] in place of [VideoPlayerContent].
 *  - Comments sheet presentation via [PostCommentsSheetScaffold],
 *    wiring cross-shell composer navigation on the outer shell navigator.
 *
 * The [viewModel] argument is required (no `hiltViewModel()` default)
 * because [VideoPlayerViewModel] is assisted-injected with the
 * `VideoPlayerRoute` NavKey — only the entry-provider call site has the
 * route in scope to feed the Factory's `creationCallback`.
 *
 * [entryTransition] is the entry's enter / exit transition from `NavDisplay`
 * (`LocalNavAnimatedContentScope`), passed in by the entry provider rather than
 * read here: that local has a throwing default and no way to ask whether it is
 * provided, so a host outside `NavDisplay` (a preview, a test) passes nothing and
 * the screen counts as already entered.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoPlayerScreen(
    viewModel: VideoPlayerViewModel,
    modifier: Modifier = Modifier,
    commentsViewModel: PostCommentsViewModel = hiltViewModel(),
    entryTransition: Transition<EnterExitState>? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val commentsState by commentsViewModel.uiState.collectAsStateWithLifecycle()
    val sharedPlayer by viewModel.sharedVideoPlayer.player.collectAsStateWithLifecycle()
    val player = sharedPlayer.takeIf { state.hasPlayer }

    // This route runs in PlaybackMode.Fullscreen — the user is watching, not
    // scrolling past a muted preview, so the screen is held while playing.
    // Feed previews deliberately get no such treatment.
    KeepScreenOnWhile(state.isPlaying)
    val navigator = LocalAppNavigator.current
    val currentNavigator by rememberUpdatedState(navigator)
    val reviewActivity = LocalActivity.current
    val snackbarHostState = remember { SnackbarHostState() }

    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
        )

    // PiP wiring (design D5): the screen — not the VM — drives the Activity PiP
    // bridge. Republish params whenever play state / aspect / PiP enablement /
    // measured video bounds change so aspect ratio, action, and source rect
    // are up-to-date for explicit PiP entry.
    val pipBridge = LocalPipController.current
    val isInPip by rememberIsInPipMode()
    val pipEnabled by pipBridge.isEnabled.collectAsStateWithLifecycle()
    var sourceRect by remember { mutableStateOf<android.graphics.Rect?>(null) }

    // Foldable tabletop posture (nubecita-z5ok): video on the upright half,
    // controls on the flat half. Resolved here in composition and passed down
    // as a flag. The PiP window is never laid out as tabletop, whatever the
    // device posture underneath it.
    val isTabletop = isTabletopPosture() && !isInPip

    // Android XR: in Full Space the player is a layout of several panels, the cinema
    // (nubecita-l8ls.8). Theater Mode (Full Space, passthrough faded out) is offered on
    // any XR device. Both are no-ops elsewhere: spatial UI is never enabled and there is
    // no session, so the button stays hidden.
    val isCinema = rememberSpatialSessionEnvironment().isSpatialUiEnabled && !isInPip
    val theaterMode = rememberTheaterMode()
    LaunchedEffect(isCinema) {
        // The video's place in the window, which it is not in now.
        if (isCinema) sourceRect = null
        viewModel.handleEvent(VideoPlayerEvent.CinemaShown(isCinema))
    }
    val isReady = state.loadStatus == VideoPlayerLoadStatus.Ready
    LaunchedEffect(isCinema, isReady, state.postUri) {
        if (isCinema && isReady) commentsViewModel.handleEvent(PostCommentsEvent.OpenComments(state.postUri))
    }

    // Hardware keyboard: the playback keys (MediaKeys.kt) work while the video holds
    // keyboard focus. One LocalConfiguration read for the whole player, not per item.
    val hasHardwareKeyboard = rememberHasHardwareKeyboard()
    val keyboardFocus = remember { FocusRequester() }
    var screenHasKeyboardFocus by remember { mutableStateOf(false) }
    // The video takes focus once the screen has finished entering, and takes it back
    // whenever nothing on the screen holds it (a focused control faded out with the
    // controls, a comment left the side pane). Compose sends keys only along the path
    // from the focused element, so without this no key reaches the player: on the outer
    // shell there is no MainShell anchor to fall back on. Not while entering: the
    // MainShell underneath is still composed then, and it pulls focus back into itself.
    // Keyboard only: a touch-only device reads no transition and tracks no focus.
    // The cinema looks after its own keys: it is several windows.
    if (hasHardwareKeyboard && !isCinema) {
        // No transition (a host outside NavDisplay): nothing is entering, so it has entered.
        val hasEntered =
            entryTransition == null ||
                (
                    entryTransition.currentState == EnterExitState.Visible &&
                        entryTransition.targetState == EnterExitState.Visible
                )
        if (hasEntered && !isInPip) {
            LaunchedEffect(keyboardFocus) {
                snapshotFlow { screenHasKeyboardFocus }.collectLatest { hasFocus ->
                    if (!hasFocus) keyboardFocus.requestFocusSoon()
                }
            }
        }
    }
    val screenFocusModifier =
        if (hasHardwareKeyboard) {
            remember { Modifier.onFocusChanged { screenHasKeyboardFocus = it.hasFocus } }
        } else {
            Modifier
        }

    // Instant PiP snap-to-hidden: bypass exit animation so PiP capture window does not snap a collapsing sheet.
    LaunchedEffect(isInPip) {
        if (isInPip) {
            if (state.isCommentsOpen) {
                viewModel.handleEvent(VideoPlayerEvent.DismissComments)
                commentsViewModel.handleEvent(PostCommentsEvent.DismissComments)
            }
            sheetState.hide()
        }
    }

    // Predictive back gesture: smoothly dismisses sheet when open.
    PredictiveBackHandler(enabled = state.isCommentsOpen && !isInPip) { progress ->
        try {
            progress.collect { /* progress updates */ }
            viewModel.handleEvent(VideoPlayerEvent.DismissComments)
            commentsViewModel.handleEvent(PostCommentsEvent.DismissComments)
        } catch (_: CancellationException) {
            // Back gesture cancelled
        }
    }

    LaunchedEffect(state.isCommentsOpen) {
        if (state.isCommentsOpen) {
            commentsViewModel.handleEvent(PostCommentsEvent.OpenComments(state.postUri))
        }
    }

    // hasEnded is a key so the PiP window's action turns into Replay when the
    // clip finishes: the bridge reads the ended state when it builds it.
    LaunchedEffect(state.isPlaying, state.hasEnded, state.aspectRatio, pipEnabled, sourceRect) {
        pipBridge.updateParams(
            aspectRatio = state.aspectRatio,
            isPlaying = state.isPlaying,
            sourceRectHint = sourceRect,
        )
    }

    val signIn by rememberUpdatedState(LocalSignInLauncher.current)
    val currentContext by rememberUpdatedState(LocalContext.current)
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                VideoPlayerEffect.NavigateBack -> {
                    // Leaving the fullscreen player is a natural pause.
                    reviewActivity?.requestReviewIfEligible(ReviewTrigger.MediaExit)
                    currentNavigator.goBack()
                }

                is VideoPlayerEffect.SharePost -> currentContext.launchPostShare(effect.intent)

                is VideoPlayerEffect.RequireSignIn -> signIn.request(effect.action, effect.trigger)
            }
        }
    }

    LaunchedEffect(commentsViewModel) {
        commentsViewModel.effects.collect { effect ->
            when (effect) {
                is PostCommentsEffect.NavigateToComposer -> {
                    if (effect.closeSheet) {
                        viewModel.handleEvent(VideoPlayerEvent.DismissComments)
                        commentsViewModel.handleEvent(PostCommentsEvent.DismissComments)
                    }
                    currentNavigator.goTo(ComposerRoute(replyToUri = effect.parentPostUri))
                }

                is PostCommentsEffect.RequireSignIn -> {
                    viewModel.handleEvent(VideoPlayerEvent.DismissComments)
                    commentsViewModel.handleEvent(PostCommentsEvent.DismissComments)
                    signIn.request(effect.action, effect.trigger)
                }

                is PostCommentsEffect.ShowError -> {
                    launch {
                        snackbarHostState.showSnackbar(effect.message)
                    }
                }
            }
        }
    }

    // Explicit pop-out affordance. Shown only where the device
    // supports PiP AND the user has not disabled it in Settings.
    // Tapping directly enters PiP.
    val onPopOut: (() -> Unit)? =
        if (pipBridge.isPipSupported && pipEnabled) {
            {
                viewModel.onPipReach(entered = true)
                pipBridge.enterPip()
            }
        } else {
            null
        }

    val onDismissComments = {
        viewModel.handleEvent(VideoPlayerEvent.DismissComments)
        commentsViewModel.handleEvent(PostCommentsEvent.DismissComments)
    }

    val onOpenAuthor: (String) -> Unit = { did -> currentNavigator.closeAndOpenInMainShell(Profile(handle = did)) }
    val onOpenPost: (String) -> Unit = { uri -> currentNavigator.closeAndOpenInMainShell(PostDetailRoute(postUri = uri)) }
    val comments: @Composable () -> Unit = {
        PostCommentsSheetContent(
            state = commentsState,
            onLikeClick = { comment ->
                commentsViewModel.handleEvent(PostCommentsEvent.LikeComment(comment.id))
            },
            onRetryClick = {
                commentsViewModel.handleEvent(PostCommentsEvent.RetryLoad)
            },
            onRefresh = {
                commentsViewModel.handleEvent(PostCommentsEvent.Refresh)
            },
            onOpenComposer = {
                commentsViewModel.handleEvent(PostCommentsEvent.OpenComposer)
            },
            onAuthorClick = { author -> onOpenAuthor(author.did) },
            onCommentClick = { comment -> onOpenPost(comment.id) },
            // Another video in the cinema has other comments, read from the top.
            lazyListState = key(state.postUri) { rememberLazyListState() },
        )
    }

    if (isCinema) {
        CinemaPlayer(
            state = state,
            player = player,
            phase = entryTransition.spatialRoutePhase(),
            hasHardwareKeyboard = hasHardwareKeyboard,
            onEvent = viewModel::handleEvent,
            onAuthorClick = { state.author?.let { onOpenAuthor(it.did) } },
            onPostClick = { onOpenPost(state.postUri) },
            isTheaterMode = theaterMode?.isActive == true,
            // Full Space is all that is left of Theater Mode on see-through glasses, and this is it.
            onTheaterModeToggle = theaterMode?.takeIf { it.isActive || it.darkensRoom }?.let { it::toggle },
            snackbarHostState = snackbarHostState,
            comments = comments,
            modifier = modifier,
        )
        return
    }

    PostCommentsSheetScaffold(
        modifier = modifier.then(screenFocusModifier),
        isCommentsOpen = state.isCommentsOpen && !isInPip,
        onDismiss = onDismissComments,
        sheetState = sheetState,
        commentsContent = comments,
        content = {
            Scaffold(
                containerColor = Color.Black,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                VideoPlayerContent(
                    state = state,
                    player = player,
                    onEvent = viewModel::handleEvent,
                    isInPip = isInPip,
                    onSourceRectChange = { sourceRect = it },
                    onPopOut = onPopOut,
                    isTabletop = isTabletop,
                    contentPadding = innerPadding,
                    isTheaterMode = theaterMode?.isActive == true,
                    onTheaterModeToggle = theaterMode?.let { it::toggle },
                    keyboardFocusRequester = if (hasHardwareKeyboard) keyboardFocus else null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
    )
}

/**
 * Requests focus, retrying on the next frames while the target is not attached
 * yet (the player's root is laid out after the effect that asks first starts).
 */
private suspend fun FocusRequester.requestFocusSoon() {
    repeat(FOCUS_ATTEMPTS) {
        if (requestFocus()) return
        withFrameNanos { }
    }
}

private const val FOCUS_ATTEMPTS: Int = 10
