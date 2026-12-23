@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import net.kikin.nubecita.core.common.input.isChromeActivityKey
import net.kikin.nubecita.core.common.input.mediaKeyShortcuts
import net.kikin.nubecita.core.common.input.tabFocusDirection
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.NubecitaAsyncImage
import net.kikin.nubecita.designsystem.spatial.BottomControlsOrbiter
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState
import kotlin.math.roundToInt

/**
 * Stateless body. Branches on `state.loadStatus`:
 *  - [VideoPlayerLoadStatus.Idle] / [VideoPlayerLoadStatus.Resolving]:
 *    centered CircularProgressIndicator over black.
 *  - [VideoPlayerLoadStatus.Ready]: a single `Grid` with two named areas
 *    ([VideoPlayerArea.Player], [VideoPlayerArea.Controller]). Flat
 *    posture maps both to one cell, giving the three Z-layers of the
 *    surface-composition rule: poster image (lowest) → Media3
 *    PlayerSurface (middle) → AnimatedVisibility chrome overlay (top).
 *    Tabletop posture ([isTabletop]) maps them to two half-height rows:
 *    video above the fold, controls below it. The children are the same
 *    composables in both, so folding only relayouts and the surface is
 *    never recreated. See [VideoPlayerGridConfiguration].
 *  - [VideoPlayerLoadStatus.Error]: centered title/body + retry button.
 *
 * Tap-to-toggle chrome is delivered as `VideoPlayerEvent.ToggleChrome`
 * via the outer Box's clickable modifier. The [MutableInteractionSource]
 * uses `indication = null` so there's no ripple on the video surface.
 */
@Composable
internal fun VideoPlayerContent(
    state: VideoPlayerState,
    player: androidx.media3.common.Player?,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    // In PiP the window is just the video — chrome is suppressed. Defaults keep
    // previews/screenshot fixtures rendering the normal (non-PiP) surface.
    isInPip: Boolean = false,
    onSourceRectChange: (android.graphics.Rect) -> Unit = {},
    // Pop-out / enter-PiP handler for the chrome (nubecita-q5ge.8); null hides
    // the affordance (non-PiP device, previews).
    onPopOut: (() -> Unit)? = null,
    // Tabletop posture, resolved by the stateful screen via mediaQuery. A plain
    // parameter (not a mediaQuery call in here) so previews and screenshot
    // fixtures need no LocalUiMediaScope.
    isTabletop: Boolean = false,
    // The host Scaffold's inner padding (system bars). Applied per grid area
    // rather than around the whole grid: the grid has to span the full window
    // for its 50/50 tabletop split to land on the fold. Padding the grid as a
    // whole shifts the split by half the difference between the top and bottom
    // insets (12dp on a Pixel Fold, where the status bar is taller than the
    // gesture bar).
    contentPadding: PaddingValues = PaddingValues(),
    // Android XR Full Space: the chrome floats in an Orbiter below the panel instead
    // of covering the video. Only the chrome moves; the PlayerSurface stays put, so
    // entering or leaving Full Space never recreates it.
    spatialControls: Boolean = false,
    // Theater Mode button (Android XR only); null hides it.
    isTheaterMode: Boolean = false,
    onTheaterModeToggle: (() -> Unit)? = null,
    // Non-null while a hardware keyboard is attached: the video takes keyboard focus
    // through it (the screen decides when), and the playback keys of mediaKeyAction
    // (Space / K, J / L, the arrows, M, the media keys) drive the player. Null for
    // touch-only devices, previews and screenshot fixtures.
    keyboardFocusRequester: FocusRequester? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val layoutDirection = LocalLayoutDirection.current
    // Flat: both areas share one cell, so both take the full padding and the
    // result is the same as padding the parent. Tabletop: each area keeps only
    // the edges that touch the window. The edge on the fold gets none.
    val playerPadding =
        remember(contentPadding, layoutDirection, isTabletop) {
            if (isTabletop) {
                PaddingValues(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    top = contentPadding.calculateTopPadding(),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                    bottom = 0.dp,
                )
            } else {
                contentPadding
            }
        }
    val controllerPadding =
        remember(contentPadding, layoutDirection, isTabletop) {
            if (isTabletop) {
                PaddingValues(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    top = 0.dp,
                    end = contentPadding.calculateEndPadding(layoutDirection),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            }
        }

    // Hardware keyboard only (keyboardFocusRequester != null): see rememberPlayerKeyboard.
    // A touch-only device composes none of it.
    val isChromeShown =
        state.loadStatus == VideoPlayerLoadStatus.Ready && (state.chromeVisible || isTabletop) && !isInPip
    val keyboard =
        keyboardFocusRequester?.let {
            rememberPlayerKeyboard(
                focusRequester = it,
                isChromeShown = isChromeShown,
                isReady = state.loadStatus == VideoPlayerLoadStatus.Ready,
                onEvent = onEvent,
            )
        }
    val holdsTab = holdsTabToRevealControls(state.loadStatus, state.chromeVisible || isTabletop, isInPip)
    val keyboardRootModifier =
        if (keyboard == null) {
            Modifier
        } else {
            remember(keyboard, isChromeShown, holdsTab, onEvent) {
                Modifier.playerKeyboardShortcuts(keyboard, isChromeShown, holdsTab, onEvent)
            }
        }
    val chromeFocusModifier = keyboard?.chromeFocusModifier ?: Modifier

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(keyboardRootModifier)
                .background(Color.Black)
                // With a keyboard, the tap-to-toggle-controls surface is not a Tab
                // stop: Space there would toggle the controls instead of playback (the
                // video's own focus target takes that role). Without one it is left as
                // it always was: focusable only in keyboard input mode.
                .then(if (keyboard != null) Modifier.focusProperties(CannotFocus) else Modifier)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { onEvent(VideoPlayerEvent.ToggleChrome) },
                ),
    ) {
        when (state.loadStatus) {
            VideoPlayerLoadStatus.Idle, VideoPlayerLoadStatus.Resolving ->
                VideoPlayerLoadingBody(modifier = Modifier.fillMaxSize().padding(contentPadding))
            VideoPlayerLoadStatus.Ready -> {
                // Picked in composition and handed to Grid as a stable lambda.
                // Grid reads it in the measure pass, so a posture change is a
                // relayout of the same two children, not a recomposition that
                // could tear down the PlayerSurface.
                val gridConfig =
                    if (isTabletop) VideoPlayerGridConfiguration.Tabletop else VideoPlayerGridConfiguration.Default
                Grid(
                    config = gridConfig,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Surface composition rule: poster (lowest) → player
                    // (middle) → chrome (top, via Grid declaration order).
                    // The poster + player share an aspect-ratio Box centered
                    // in the Player area so the rendered video matches the
                    // source frame shape. PlayerSurface itself fills its
                    // bounds without an intrinsic aspect-fit. The rest of the
                    // area shows through to the root Box's black bg as
                    // letterbox bars.
                    Box(
                        modifier =
                            Modifier
                                .gridItem(areaId = VideoPlayerArea.Player, alignment = Alignment.Center)
                                .padding(playerPadding)
                                // Flat posture keeps the chain it has always had,
                                // fillMaxSize().aspectRatio(), so every phone and
                                // tablet lays the video out exactly as before. Under
                                // those tight constraints aspectRatio only ever fits
                                // the width, which crops a video in a window wider
                                // than it is (nubecita-b8ke, left alone here on
                                // purpose). The half-height tabletop row is always
                                // wider than the video, so there the fill is dropped:
                                // the cell's loose constraints let aspectRatio fit
                                // inside it on either axis.
                                .then(
                                    if (isTabletop && state.aspectRatio != null) Modifier else Modifier.fillMaxSize(),
                                )
                                // Tag lives on the READY-state surface only (not the
                                // root Box) so the screengrab journey's await fails
                                // loudly on a resolver/playback error instead of
                                // green-lighting the "Something went wrong" screen.
                                .testTag("video_player")
                                .then(
                                    if (state.aspectRatio != null) {
                                        Modifier.aspectRatio(state.aspectRatio)
                                    } else {
                                        Modifier
                                    },
                                )
                                // Report the video's on-screen bounds so the PiP enter
                                // animation morphs from the actual surface, not the whole window.
                                .onGloballyPositioned { onSourceRectChange(it.boundsInWindow().toAndroidRectInt()) },
                    ) {
                        if (state.posterUrl != null) {
                            NubecitaAsyncImage(
                                model = state.posterUrl,
                                contentDescription = state.altText,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        if (player != null) {
                            PlayerSurface(
                                player = player,
                                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // A finished clip shows its cover again (nubecita-96l4.2.7).
                        // Drawn over the surface rather than by removing it: the
                        // SurfaceView stays put (no teardown, no black flash on
                        // Replay), and once a clip has ended ExoPlayer draws
                        // nothing onto a new surface, so after a fold, a PiP
                        // resize or a return from PiP the surface is black. The
                        // poster below already carries the alt text.
                        if (state.hasEnded && state.posterUrl != null) {
                            NubecitaAsyncImage(
                                model = state.posterUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize().background(Color.Black),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    if (!spatialControls) {
                        AnimatedVisibility(
                            // Chrome (back button, seek bar, controls) is always hidden in
                            // PiP: the floating window shows only the video. In tabletop
                            // it is pinned visible instead. It has its own half of the
                            // screen there and covers nothing, so auto-hide would only
                            // leave the flat half empty.
                            visible = (state.chromeVisible || isTabletop) && !isInPip,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier =
                                Modifier
                                    .gridItem(areaId = VideoPlayerArea.Controller)
                                    .fillMaxSize()
                                    .padding(controllerPadding)
                                    .then(chromeFocusModifier)
                                    .testTag("video_player_controller"),
                        ) {
                            VideoPlayerChrome(
                                state = state,
                                onEvent = onEvent,
                                modifier = Modifier.fillMaxSize(),
                                onPopOut = onPopOut,
                                layout = if (isTabletop) VideoPlayerChromeLayout.Stacked else VideoPlayerChromeLayout.Overlay,
                                isTheaterMode = isTheaterMode,
                                onTheaterModeToggle = onTheaterModeToggle,
                            )
                        }
                    }
                }
                if (spatialControls) {
                    // Same auto-hide as the overlay (tap the video to bring it back), but
                    // outside the panel, so the video is never covered.
                    BottomControlsOrbiter {
                        AnimatedVisibility(
                            visible = state.chromeVisible && !isInPip,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = chromeFocusModifier.testTag("video_player_controller"),
                        ) {
                            VideoPlayerChrome(
                                state = state,
                                onEvent = onEvent,
                                modifier = Modifier.background(Color.Black),
                                onPopOut = onPopOut,
                                layout = VideoPlayerChromeLayout.Orbiter,
                                isTheaterMode = isTheaterMode,
                                onTheaterModeToggle = onTheaterModeToggle,
                            )
                        }
                    }
                }
            }
            is VideoPlayerLoadStatus.Error ->
                VideoPlayerErrorBody(
                    error = state.loadStatus.error,
                    onRetry = { onEvent(VideoPlayerEvent.RetryClicked) },
                    modifier = Modifier.fillMaxSize().padding(contentPadding),
                )
        }
    }
}

private fun androidx.compose.ui.geometry.Rect.toAndroidRectInt(): android.graphics.Rect = android.graphics.Rect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())

@androidx.compose.ui.tooling.preview.Preview(
    name = "VideoPlayer — Resolving",
    showBackground = true,
)
@Composable
private fun VideoPlayerContentResolvingPreview() {
    NubecitaTheme(dynamicColor = false) {
        VideoPlayerContent(
            state = VideoPlayerState(loadStatus = VideoPlayerLoadStatus.Resolving),
            player = null,
            onEvent = {},
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(
    name = "VideoPlayer — Ready chrome visible",
    showBackground = true,
)
@Composable
private fun VideoPlayerContentReadyChromeVisiblePreview() {
    NubecitaTheme(dynamicColor = false) {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    isPlaying = true,
                    isMuted = false,
                    positionMs = 5_400L,
                    durationMs = 30_000L,
                    chromeVisible = true,
                ),
            player = null,
            onEvent = {},
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(
    name = "VideoPlayer — Ready chrome hidden",
    showBackground = true,
)
@Composable
private fun VideoPlayerContentReadyChromeHiddenPreview() {
    NubecitaTheme(dynamicColor = false) {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Ready,
                    isPlaying = true,
                    isMuted = true,
                    positionMs = 12_000L,
                    durationMs = 30_000L,
                    chromeVisible = false,
                ),
            player = null,
            onEvent = {},
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(
    name = "VideoPlayer — Error network",
    showBackground = true,
)
@Composable
private fun VideoPlayerContentErrorPreview() {
    NubecitaTheme(dynamicColor = false) {
        VideoPlayerContent(
            state =
                VideoPlayerState(
                    loadStatus = VideoPlayerLoadStatus.Error(error = VideoPlayerError.Network),
                ),
            player = null,
            onEvent = {},
        )
    }
}

/**
 * Keyboard-only state of the player: whether one of the controls holds keyboard
 * focus, and a Tab held back while the controls were hidden.
 */
@Stable
private class PlayerKeyboard(
    val focusRequester: FocusRequester,
) {
    var chromeHasFocus by mutableStateOf(false)
    var pendingTab by mutableStateOf<FocusDirection?>(null)
    val chromeFocusModifier: Modifier = Modifier.onFocusChanged { chromeHasFocus = it.hasFocus }
}

/**
 * Sets up the player's keyboard handling while a hardware keyboard is attached:
 *
 * - The controls stay up while one of them holds keyboard focus (in keyboard input
 *   mode), so it cannot fade out from under the user. The hold is released when focus
 *   leaves the controls, when input switches to touch, and when this leaves
 *   composition (the keyboard was detached): it can never outlive the keyboard and
 *   stop the controls auto-hiding for touch.
 * - A Tab held back while the controls were hidden moves focus into them once they
 *   have composed.
 */
@Composable
private fun rememberPlayerKeyboard(
    focusRequester: FocusRequester,
    isChromeShown: Boolean,
    isReady: Boolean,
    onEvent: (VideoPlayerEvent) -> Unit,
): PlayerKeyboard {
    val keyboard = remember(focusRequester) { PlayerKeyboard(focusRequester) }
    val holdsChrome = keyboard.chromeHasFocus && LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val currentOnEvent by rememberUpdatedState(onEvent)
    DisposableEffect(holdsChrome) {
        currentOnEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = holdsChrome))
        onDispose {
            if (holdsChrome) currentOnEvent(VideoPlayerEvent.ChromeKeyboardFocusChanged(hasFocus = false))
        }
    }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(keyboard, isChromeShown, isReady, keyboard.pendingTab) {
        if (!isChromeShown) {
            // Controls that leave composition while focused report no focus change.
            keyboard.chromeHasFocus = false
            // No controls will come to take a held Tab (error, PiP): drop it.
            if (!isReady) keyboard.pendingTab = null
            return@LaunchedEffect
        }
        val direction = keyboard.pendingTab ?: return@LaunchedEffect
        withFrameNanos { } // composed this frame, attached by the next
        focusManager.moveFocus(direction)
        keyboard.pendingTab = null
    }
    return keyboard
}

private val CannotFocus: FocusProperties.() -> Unit = { canFocus = false }

/**
 * The video's keyboard handling, ahead of everything else in the root's chain:
 *
 * - Preview pass: any key press but Esc (isChromeActivityKey) shows the controls,
 *   as a tap does, without consuming the key. A Tab that reveals hidden controls
 *   ([holdsTab], see holdsTabToRevealControls) is consumed and replayed once they
 *   appear, instead of finding nothing to move to; in every other state Tab goes
 *   through (to the error screen's Retry, for one).
 * - The video's focus target.
 * - Bubbling pass: the playback keys (mediaKeyShortcuts). A key a focused control
 *   did not use (a letter, an arrow) still reaches the player, while Space or
 *   Enter on a focused button presses that button.
 */
private fun Modifier.playerKeyboardShortcuts(
    keyboard: PlayerKeyboard,
    isChromeShown: Boolean,
    holdsTab: Boolean,
    onEvent: (VideoPlayerEvent) -> Unit,
): Modifier =
    onPreviewKeyEvent { event ->
        val isActivity =
            isChromeActivityKey(
                key = event.key,
                type = event.type,
                isRepeat = event.nativeKeyEvent.repeatCount > 0,
                isChromeVisible = isChromeShown,
            )
        if (!isActivity) return@onPreviewKeyEvent false
        onEvent(VideoPlayerEvent.KeyboardActivity)
        val tab = event.tabFocusDirection()
        if (tab != null && holdsTab) {
            keyboard.pendingTab = tab
            true
        } else {
            false
        }
    }.focusRequester(keyboard.focusRequester)
        .focusable()
        .mediaKeyShortcuts { action -> onEvent(VideoPlayerEvent.MediaKey(action)) }
