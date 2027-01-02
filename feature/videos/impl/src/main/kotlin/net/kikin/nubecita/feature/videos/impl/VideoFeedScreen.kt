@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package net.kikin.nubecita.feature.videos.impl

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.state.rememberPresentationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.haptic.rememberPostHaptics
import net.kikin.nubecita.core.common.input.mediaKeyShortcuts
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.ReportSignInPrompt
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.common.screen.KeepScreenOnWhile
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEffect
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsEvent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsSheetContent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsViewModel
import net.kikin.nubecita.core.video.playback.PlaylistPlaybackState
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.adaptive.PostCommentsSheetScaffold
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.designsystem.component.SignInPrompt
import net.kikin.nubecita.designsystem.component.SignInPromptVariant
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.videos.impl.ui.VideoFeedLoading
import net.kikin.nubecita.feature.videos.impl.ui.VideoFeedPage
import net.kikin.nubecita.feature.videos.impl.ui.VideoPageChrome
import net.kikin.nubecita.feature.videos.impl.ui.VideoProgressBar
import net.kikin.nubecita.feature.videos.impl.ui.posterAlphaTarget
import net.kikin.nubecita.feature.videos.impl.ui.rememberVideoFeedInteractions
import net.kikin.nubecita.feature.videos.impl.ui.surfaceTranslationPx
import net.kikin.nubecita.feature.videos.impl.ui.videoFeedSurfaceAspectRatio

/**
 * Full-screen vertical video feed. A snapping [VerticalPager] whose settled page
 * drives the pooled player via the ViewModel; a single persistent `PlayerSurface`
 * sits behind the pager and re-binds to whichever pooled player is active, so it
 * is never recreated across swipes. Each page renders a poster OVER that surface
 * — an overlay, not an underlay — that fades out once its player has a decoded
 * frame. Overlay chrome (author, caption, action rail, mute) composes into each
 * page above the poster; its interactions are delegated to the shared
 * PostInteractionHandler. Tap gestures and playback progress land in PR3.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoFeedScreen(
    onBack: () -> Unit,
    onWatch: (postUri: String) -> Unit,
    modifier: Modifier = Modifier,
    startPosterUrl: String? = null,
    viewModel: VideoFeedViewModel = hiltViewModel(),
    commentsViewModel: PostCommentsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val commentsState by commentsViewModel.uiState.collectAsStateWithLifecycle()
    val activePlayer by viewModel.activePlayer.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

    val watching =
        (state.status as? VideoFeedStatus.Content)
            ?.items
            ?.getOrNull(state.activeIndex)
            ?.post
            ?.id
    val currentOnWatch by rememberUpdatedState(onWatch)
    LaunchedEffect(watching) { watching?.let { currentOnWatch(it) } }

    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
        )

    val isSheetSettledHidden =
        !state.isCommentsOpen ||
            (sheetState.currentValue == SheetValue.Hidden && !sheetState.isAnimationRunning)

    // Only while genuinely playing. Buffering is excluded on purpose: a stall
    // on a dead network would otherwise hold the screen awake indefinitely,
    // and a real stall is far shorter than any screen timeout.
    KeepScreenOnWhile(playbackState is PlaylistPlaybackState.Playing)

    // Auto-advance to next video when playback ends, suspended while comments sheet is open
    DisposableEffect(activePlayer) {
        val player = activePlayer
        if (player == null) {
            onDispose {}
        } else {
            val listener =
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            viewModel.handleEvent(VideoFeedEvent.AutoAdvance)
                        }
                    }
                }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
    }

    // Drive the pool's decoder handoff off the surface lifecycle (release on background).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> viewModel.onStart()
                    Lifecycle.Event.ON_STOP -> viewModel.onStop()
                    else -> Unit
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    // Non-null only inside MainShell with a hardware keyboard attached.
    val keyboardAnchors = LocalKeyboardFocusAnchors.current
    val haptics = rememberPostHaptics()
    val callbacks = rememberVideoFeedInteractions(viewModel, snackbarHostState)
    // The nav state holder is a CompositionLocal, which a ViewModel cannot reach —
    // hence navigation arrives as an effect and the screen performs the push.
    val navState by rememberUpdatedState(LocalMainShellNavState.current)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is VideoFeedEffect.NavigateTo -> navState.add(effect.target)
            }
        }
    }

    // The feed's state says whose comments are open, and the comments follow it:
    // opened, closed, or moved to the video a swipe settled on (beside the video,
    // at 600dp and wider, the pager still swipes while they are open).
    val commentsPostUri = state.activeCommentsPost?.id.takeIf { state.isCommentsOpen }
    LaunchedEffect(commentsViewModel, commentsPostUri) {
        commentsViewModel.handleEvent(
            if (commentsPostUri != null) {
                PostCommentsEvent.OpenComments(commentsPostUri)
            } else {
                PostCommentsEvent.DismissComments
            },
        )
    }

    val commentsSignIn by rememberUpdatedState(LocalSignInLauncher.current)
    LaunchedEffect(commentsViewModel) {
        commentsViewModel.effects.collect { effect ->
            when (effect) {
                is PostCommentsEffect.NavigateToComposer -> {
                    if (effect.closeSheet) viewModel.handleEvent(VideoFeedEvent.DismissComments)
                    navState.add(ComposerRoute(replyToUri = effect.parentPostUri))
                }

                is PostCommentsEffect.RequireSignIn -> {
                    viewModel.handleEvent(VideoFeedEvent.DismissComments)
                    commentsSignIn.request(effect.action, effect.trigger)
                }

                is PostCommentsEffect.ShowError -> {
                    launch {
                        snackbarHostState.showSnackbar(effect.message)
                    }
                }
            }
        }
    }

    // Predictive back gesture: smoothly dismisses comments sheet when open.
    PredictiveBackHandler(enabled = state.isCommentsOpen) { progress ->
        try {
            progress.collect { /* progress updates */ }
            viewModel.handleEvent(VideoFeedEvent.DismissComments)
        } catch (_: CancellationException) {
            // Back gesture cancelled
        }
    }

    val onDismissComments = { viewModel.handleEvent(VideoFeedEvent.DismissComments) }

    PostCommentsSheetScaffold(
        isCommentsOpen = state.isCommentsOpen,
        onDismiss = onDismissComments,
        sheetState = sheetState,
        commentsContent = {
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
                onAuthorClick = { author ->
                    navState.add(Profile(handle = author.did))
                },
                onCommentClick = { comment ->
                    navState.add(PostDetailRoute(postUri = comment.id))
                },
            )
        },
        content = {
            Scaffold(
                modifier =
                    modifier
                        // Hardware keyboard: the feed is a keyboard focus anchor (MainShell
                        // hands focus back to it), so the playback keys of mediaKeyAction
                        // reach the active clip. Inert on touch-only devices.
                        .keyboardFocusAnchor(enabled = keyboardAnchors != null, anchors = keyboardAnchors)
                        .then(
                            if (keyboardAnchors != null) {
                                Modifier.mediaKeyShortcuts { action -> viewModel.handleEvent(VideoFeedEvent.MediaKey(action)) }
                            } else {
                                Modifier
                            },
                        ),
                containerColor = Color.Black,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                val contentModifier = Modifier.fillMaxSize().padding(innerPadding)
                when (val status = state.status) {
                    VideoFeedStatus.Loading -> VideoFeedLoading(posterUrl = startPosterUrl, modifier = contentModifier)

                    VideoFeedStatus.SignInRequired -> {
                        val signIn = LocalSignInLauncher.current
                        ReportSignInPrompt(SignInTrigger.Videos)
                        // The feed's canvas is black for video; the prompt is ordinary UI, on the surface.
                        Surface(modifier = contentModifier, color = MaterialTheme.colorScheme.surface) {
                            SignInPrompt(
                                variant = SignInPromptVariant.Videos,
                                onSignIn = { signIn.signIn(SignInTrigger.Videos) },
                                onCreateAccount = { signIn.createAccount(SignInTrigger.Videos) },
                            )
                        }
                    }

                    VideoFeedStatus.Error ->
                        Box(contentModifier, contentAlignment = Alignment.Center) {
                            Button(onClick = { viewModel.handleEvent(VideoFeedEvent.Retry) }) {
                                Text(stringResource(R.string.videos_retry))
                            }
                        }

                    is VideoFeedStatus.Content -> {
                        VideoFeedContent(
                            status = status,
                            activeIndex = state.activeIndex,
                            activePlayer = activePlayer,
                            isPaused = state.isPaused,
                            isMuted = state.isMuted,
                            onActiveIndexChange = { settled ->
                                viewModel.handleEvent(VideoFeedEvent.ActiveIndexChanged(settled))
                            },
                            onTogglePlayPause = { viewModel.handleEvent(VideoFeedEvent.TogglePlayPause) },
                            onDoubleTapLike = { post ->
                                if (!post.viewer.isLikedByViewer) haptics.likeOn()
                                viewModel.handleEvent(VideoFeedEvent.DoubleTapLike(post))
                            },
                            onAuthorTap = { post -> viewModel.handleEvent(VideoFeedEvent.AuthorTapped(post)) },
                            onLike = { post ->
                                if (post.viewer.isLikedByViewer) haptics.likeOff() else haptics.likeOn()
                                viewModel.onLike(post)
                            },
                            onRepost = { post ->
                                if (post.viewer.isRepostedByViewer) haptics.repostOff() else haptics.repostOn()
                                viewModel.onRepost(post)
                            },
                            onReply = { post -> viewModel.handleEvent(VideoFeedEvent.ToggleComments(post)) },
                            onShare = { post -> callbacks.onShare(post) },
                            onBookmark = { post ->
                                if (post.viewer.isBookmarked) haptics.bookmarkOff() else haptics.bookmarkOn()
                                callbacks.onBookmark(post)
                            },
                            onOverflowAction = callbacks.onOverflowAction,
                            onMuteToggle = { viewModel.handleEvent(VideoFeedEvent.ToggleMute) },
                            isSheetSettledHidden = isSheetSettledHidden,
                            commentsPostId = commentsPostUri,
                            modifier = contentModifier,
                        )
                    }
                }
            }
        },
    )
}

@Composable
internal fun VideoFeedContent(
    status: VideoFeedStatus.Content,
    activeIndex: Int,
    activePlayer: Player?,
    isPaused: Boolean,
    isMuted: Boolean,
    onActiveIndexChange: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onDoubleTapLike: (PostUi) -> Unit,
    onAuthorTap: (PostUi) -> Unit,
    onLike: (PostUi) -> Unit,
    onRepost: (PostUi) -> Unit,
    onReply: (PostUi) -> Unit,
    onShare: (PostUi) -> Unit,
    onBookmark: (PostUi) -> Unit,
    onOverflowAction: ((PostUi, PostOverflowAction) -> Unit)?,
    onMuteToggle: () -> Unit,
    modifier: Modifier = Modifier,
    isSheetSettledHidden: Boolean = true,
    // The post whose comments are open, if any.
    commentsPostId: String? = null,
    pagerState: PagerState = rememberPagerState(initialPage = activeIndex, pageCount = { status.items.size }),
) {
    val currentOnActiveIndexChange by rememberUpdatedState(onActiveIndexChange)
    LaunchedEffect(pagerState) {
        snapshotFlowSettledPage(pagerState) { settled ->
            currentOnActiveIndexChange(settled)
        }
    }
    // Full-bleed reference for the drag translation below. The surface
    // itself is letterboxed by `.aspectRatio(settledAspectRatio)`, so its
    // own `size.height` inside graphicsLayer is SMALLER than the distance
    // the pager actually scrolls (e.g. a 9:16 video on a taller screen) —
    // using it would scale the translation down and detach the video from
    // the finger mid-drag. This outer Box is unclipped and always matches
    // the pager's true page height, so read from here instead. `by` +
    // mutableIntStateOf is a deferred state read inside graphicsLayer's
    // block, not a composition-scope val, so a swipe still costs zero
    // recompositions.
    var pageHeightPx by remember { mutableIntStateOf(0) }
    Box(modifier.onSizeChanged { pageHeightPx = it.height }) {
        // ONE persistent video surface for the whole feed, sitting behind the
        // pager. Because it is never recreated as the active page changes,
        // promoting a pooled player only re-binds it — there is no async
        // surface-attach race and no black first frame. The pool guarantees
        // exactly one active player, so a single surface is all the feed needs.
        val settledItem = status.items.getOrNull(pagerState.settledPage)
        // rememberPresentationState accepts a nullable player, so it is called
        // unconditionally rather than inside activePlayer?.let — the surface's
        // presentation state must stay observable even in the brief window where
        // the pool has no active player.
        // key(activePlayer) is required: media3 1.10.1's rememberPresentationState
        // is `remember { PresentationState(...) }`, UNKEYED, so without this the
        // SAME instance — and its `coverSurface` value — survives a pool
        // promotion. maybeHideSurface only sets coverSurface = true when the
        // player has no tracks, or has tracks but no selected video track; a
        // prewarmed player already has both, so neither branch fires and
        // coverSurface stays false, carried over from the outgoing clip — the
        // incoming page's poster reads as transparent while the surface still
        // shows the outgoing clip's last frame. key(activePlayer) forces a fresh
        // instance on every promotion, which starts at coverSurface = true and
        // only clears on EVENT_RENDERED_FIRST_FRAME from the newly attached
        // surface — exactly the crossfade signal.
        val presentationState = key(activePlayer) { rememberPresentationState(activePlayer) }
        // Size the SURFACE from the active player's DECODED size when known, falling
        // back to the settled item's declared ratio before the first frame. The
        // TextureView fills its box (no letterbox), so it must match the real video
        // or the clip stretches — and the declared ratio is unreliable: the optional
        // app.bsky.embed.video aspectRatio is fabricated to 16:9 by the mapper when a
        // record omits it, which stretched aspectRatio-less portrait clips
        // (nubecita-mfac). The decoded size is the ACTIVE player's, so it belongs to
        // whatever clip the surface is showing — no cross-page lag (the poster keeps
        // its per-page declared ratio, so a swipe still can't squish it — nubecita-opqt).
        val decodedSize = presentationState.videoSizeDp
        val settledAspectRatio =
            videoFeedSurfaceAspectRatio(
                decodedWidthDp = decodedSize?.width,
                decodedHeightDp = decodedSize?.height,
                declaredAspectRatio = settledItem?.aspectRatio,
            )

        activePlayer?.let { player ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                PlayerSurface(
                    player = player,
                    surfaceType = FEED_SURFACE_TYPE,
                    modifier =
                        Modifier
                            .aspectRatio(settledAspectRatio)
                            // Deferred read: a swipe re-runs only this layer
                            // block, never composition or layout. That is what
                            // holds the gesture at 120hz.
                            .graphicsLayer {
                                translationY =
                                    surfaceTranslationPx(
                                        currentPage = pagerState.currentPage,
                                        currentPageOffsetFraction = pagerState.currentPageOffsetFraction,
                                        settledPage = pagerState.settledPage,
                                        pageHeightPx = pageHeightPx.toFloat(),
                                    )
                            },
                )
            }
        }
        // The pager is a transparent gesture + snapping layer on top. Its pages
        // carry the poster (and, from PR2, the chrome), so the surface behind
        // shows through wherever the poster has faded out. A stable per-item key
        // keeps page state aligned as the feed paginates (appends).
        VerticalPager(
            state = pagerState,
            userScrollEnabled = isSheetSettledHidden,
            modifier = Modifier.fillMaxSize().testTag(VideoFeedTestTags.PAGER),
            key = { index -> status.items[index].post.id },
        ) { page ->
            val item = status.items[page]
            val isSettled = page == pagerState.settledPage
            val targetAlpha =
                posterAlphaTarget(
                    isSettledPage = isSettled,
                    coverSurface = presentationState.coverSurface,
                )
            // Keep this a State, not a `by`-unwrapped Float: unwrapping at
            // composition scope would invalidate this page's composition (and its
            // image subtree) on every animation frame. VideoFeedPage reads the
            // value inside its graphicsLayer block instead, so a running crossfade
            // costs zero recomposition.
            val posterAlphaState =
                animateFloatAsState(
                    targetValue = targetAlpha,
                    // MotionScheme, not a raw tween: defaultEffectsSpec()
                    // collapses to a short linear tween under reduce-motion — a
                    // hand-rolled tween() would silently ignore that preference.
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "VideoFeedPoster-alpha",
                )
            // Caption expansion is per-page Compose state, not VM state: it is a
            // presentation detail with no bearing on playback, and keying it on the
            // post id keeps it correct as the pager recycles pages.
            var captionExpanded by rememberSaveable(item.post.id) { mutableStateOf(false) }
            VideoFeedPage(
                posterUrl = item.posterUrl,
                // Every page's poster uses its own declared ratio through the same
                // guarded helper as the surface — for the settled page this equals
                // settledAspectRatio, so poster and surface always match, and a
                // non-positive declared ratio can never reach Modifier.aspectRatio.
                aspectRatio = videoFeedSurfaceAspectRatio(item.aspectRatio),
                posterAlpha = { posterAlphaState.value },
                // Resets the page's heart-burst state when this page is
                // rebound to a different post (same key the caption uses).
                pageKey = item.post.id,
                // isPaused is screen-level, so gate on isSettled or every
                // composed neighbour would render the glyph too.
                isPaused = isPaused && isSettled,
                onTogglePlayPause = onTogglePlayPause,
                onDoubleTapLike = { onDoubleTapLike(item.post) },
            ) {
                VideoPageChrome(
                    post = item.post,
                    isMuted = isMuted,
                    captionExpanded = captionExpanded,
                    onCaptionToggle = { captionExpanded = !captionExpanded },
                    onAuthorTap = { onAuthorTap(item.post) },
                    // Delegation-forwarded: the handler owns the optimistic write.
                    onLike = { onLike(item.post) },
                    onRepost = { onRepost(item.post) },
                    // Routed through the helper's callbacks so its composer-navigation
                    // and share-sheet effects fire.
                    onReply = { onReply(item.post) },
                    onShare = { onShare(item.post) },
                    onBookmark = { onBookmark(item.post) },
                    onOverflowAction = { action -> onOverflowAction?.invoke(item.post, action) },
                    onMuteToggle = onMuteToggle,
                    commentsOpen = item.post.id == commentsPostId,
                )
            }
        }
        // Read-only playback progress at the foot of the feed. One
        // screen-level instance over the pager, reading the active
        // player + isPaused — its withFrameNanos loop advances only
        // the draw phase (see VideoProgressBar).
        //
        // No navigationBarsPadding: the Scaffold already insets this
        // content Box by innerPadding (which includes the nav-bar
        // inset), so adding it again double-counts and shoves the bar
        // up into the caption/author block. An 8dp lift off the
        // already-safe content bottom sits it just below the caption.
        VideoProgressBar(
            player = activePlayer,
            isPlaying = !isPaused,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
        )
    }
}

private suspend fun snapshotFlowSettledPage(
    pagerState: androidx.compose.foundation.pager.PagerState,
    onSettled: (Int) -> Unit,
) {
    androidx.compose.runtime
        .snapshotFlow { pagerState.settledPage }
        .distinctUntilChanged()
        .collect(onSettled)
}

/**
 * Surface backing for the feed's video.
 *
 * `TextureView` composites through the view hierarchy, so it translates and
 * alpha-blends exactly in step with the pager — a `SurfaceView`'s position is
 * owned by the window compositor and can visibly lag the app frame during a
 * drag. The cost is real: full-screen video goes through the GPU every frame
 * instead of a hardware overlay, which is a battery cost on the surface users
 * linger on longest. Deliberately isolated here so a battery pass can flip it
 * back to SURFACE_TYPE_SURFACE_VIEW as a one-line change — but flipping back is
 * not cost-free: it trades the slide-tracking behavior above away, since the
 * window compositor (not this composable) would then own the surface's
 * position during a drag. See design D1.
 */
private const val FEED_SURFACE_TYPE = SURFACE_TYPE_TEXTURE_VIEW
