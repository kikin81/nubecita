package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.common.text.rememberCompactCount
import net.kikin.nubecita.designsystem.component.FixtureFocus
import net.kikin.nubecita.designsystem.component.NubecitaOverlayIconButton
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.component.OverMediaFocusRingOutset
import net.kikin.nubecita.designsystem.component.keyboardFocusRing
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.semanticColors
import net.kikin.nubecita.feature.videoplayer.impl.R
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState
import java.util.Locale
import kotlin.math.roundToInt
import net.kikin.nubecita.designsystem.R as DesignSystemR

/**
 * Chrome overlay for the fullscreen player. Tap-to-toggle visibility +
 * 3s auto-hide is managed by [VideoPlayerViewModel]; this composable
 * just renders the controls assuming it's visible.
 *
 * Layout: top row (back button), a centered transport cluster (skip-back
 * 10s · large morphing play/pause · skip-forward 10s), and a bottom column
 * (seek bar with elapsed/total + a row with the time labels, mute, and the
 * optional pop-out affordance).
 *
 * The three bands are named areas of one `Grid`. By default they share a
 * single cell and are pinned to its edges, which is the overlay that sits on
 * top of the video. [VideoPlayerChromeLayout.Stacked] gives them a row each,
 * for the half-height tabletop panel where the centered transport would
 * otherwise collide with the bottom band. Same children in both; see
 * [VideoPlayerChromeGridConfiguration]. Android XR Full Space has controls of
 * its own, made of the same parts: [CinemaControls].
 *
 * [onTheaterModeToggle] shows the Theater Mode button (Android XR only; null
 * elsewhere), labelled by [isTheaterMode].
 */
@Composable
internal fun VideoPlayerChrome(
    state: VideoPlayerState,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    // The pop-out / enter-PiP affordance (nubecita-q5ge.8). Null hides it — the
    // screen passes a handler only on PiP-capable devices. The handler itself
    // (PiP entry for Pro, paywall for non-Pro) lives in the screen, not the VM
    // (design D5), so it's a plain callback rather than a VideoPlayerEvent.
    onPopOut: (() -> Unit)? = null,
    layout: VideoPlayerChromeLayout = VideoPlayerChromeLayout.Overlay,
    isTheaterMode: Boolean = false,
    onTheaterModeToggle: (() -> Unit)? = null,
) {
    val gridConfig =
        when (layout) {
            VideoPlayerChromeLayout.Overlay -> VideoPlayerChromeGridConfiguration.Overlay
            VideoPlayerChromeLayout.Stacked -> VideoPlayerChromeGridConfiguration.Stacked
        }
    // Stacked means this panel is the flat half below the fold: its top edge is
    // the hinge, not the top of the window, so the status bar inset does not
    // apply to it.
    // Remembered: this composable re-runs on every 250ms position tick, and a
    // fresh `only(...)` wrapper each time would hand windowInsetsPadding a new
    // insets instance to compare on each of them.
    val systemBars = WindowInsets.systemBars
    val insets =
        remember(systemBars, layout) {
            when (layout) {
                VideoPlayerChromeLayout.Overlay -> systemBars
                VideoPlayerChromeLayout.Stacked -> systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
            }
        }
    Grid(
        config = gridConfig,
        modifier = modifier.windowInsetsPadding(insets),
    ) {
        // Top band: back button.
        NubecitaOverlayIconButton(
            icon = NubecitaIconName.Close,
            accessibilityLabel = stringResource(R.string.video_player_back_content_description),
            onClick = { onEvent(VideoPlayerEvent.BackClicked) },
            modifier =
                Modifier
                    .gridItem(areaId = VideoPlayerChromeArea.TopBar, alignment = Alignment.TopStart)
                    .padding(8.dp),
        )

        // Center band: the transport cluster plus a mute/PiP utility row beneath
        // the play/pause. Mute + pop-out are grouped here as *player* controls —
        // kept close to the transport, distinct from the post actions — rather
        // than in the bottom row (nubecita-6rdb.6, design option a).
        TransportCluster(
            modifier = Modifier.gridItem(areaId = VideoPlayerChromeArea.Transport, alignment = Alignment.Center),
            transport = {
                TransportRow(state = state, onEvent = onEvent)
            },
            utility = {
                // Utility row: mute + optional pop-out (PiP), centered under the
                // play/pause. The pop-out shows only on PiP-capable devices
                // (onPopOut != null); otherwise mute sits alone, centered. PiP keeps
                // its device × Pro gating + resolvePopOut routing (design D5) — only
                // the placement moves here.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MuteButton(isMuted = state.isMuted, onClick = { onEvent(VideoPlayerEvent.MuteClicked) })
                    if (onPopOut != null) PopOutButton(onClick = onPopOut)
                    if (onTheaterModeToggle != null) TheaterModeButton(isActive = isTheaterMode, onClick = onTheaterModeToggle)
                }
            },
        )

        // Bottom band: seek bar + transport row.
        Column(
            modifier =
                Modifier
                    .gridItem(areaId = VideoPlayerChromeArea.BottomBar, alignment = Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VideoPlayerSeekBar(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                onSeek = { onEvent(VideoPlayerEvent.SeekTo(it)) },
                modifier = Modifier.fillMaxWidth(),
            )
            // Time labels: elapsed left, total right. Mute + pop-out moved to
            // the utility row under play/pause (nubecita-6rdb.6).
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatPositionMs(state.positionMs),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
                Box(modifier = Modifier.weight(1f))
                Text(
                    text = formatPositionMs(state.durationMs),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            VideoPlayerActionGroup(
                state = state,
                onEvent = onEvent,
            )
        }
    }
}

/** Skip back 10s, a large morphing play / pause, skip forward 10s. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TransportRow(
    state: VideoPlayerState,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    gap: Dp = 24.dp,
) {
    // Remembered so the morph button's `shapes` is a stable instance —
    // IconButtonShapes isn't @Stable, so allocating it inline would defeat
    // skipping and re-run the button on every position tick (120hz target).
    val playPauseShapes =
        remember {
            IconButtonShapes(
                shape = CircleShape,
                pressedShape = RoundedCornerShape(PLAY_PAUSE_PRESSED_CORNER),
            )
        }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NubecitaOverlayIconButton(
            icon = NubecitaIconName.Replay10,
            accessibilityLabel = stringResource(R.string.video_player_skip_back_content_description),
            onClick = { onEvent(VideoPlayerEvent.SkipBack) },
            size = SKIP_BUTTON_SIZE,
            glyphSize = SKIP_ICON_SIZE,
        )
        // The one element that breaks from the surrounding circular shape
        // language: a large filled primary button that morphs round→squircle
        // on press (design panel C). The `shapes` overload animates between
        // `shape` and `pressedShape` from the interaction source.
        // Not an overlay control, so it draws its own keyboard focus ring:
        // inside its edge like the overlay controls' rings, and like theirs in
        // the colour of its own content (onPrimary). The overlay controls' white
        // would vanish on the dark theme's light primary fill.
        FilledIconButton(
            onClick = { onEvent(VideoPlayerEvent.PlayPauseClicked) },
            modifier =
                Modifier
                    .keyboardFocusRing(CircleShape, MaterialTheme.colorScheme.onPrimary, fixtureTarget = FixtureFocus.PlayPause)
                    .size(PLAY_PAUSE_BUTTON_SIZE),
            shapes = playPauseShapes,
        ) {
            // A finished clip offers Replay (nubecita-96l4.2.7): Play would
            // read as "carry on", and there is nothing left to carry on.
            NubecitaIcon(
                name =
                    when {
                        state.hasEnded -> NubecitaIconName.Replay
                        state.isPlaying -> NubecitaIconName.Pause
                        else -> NubecitaIconName.PlayArrow
                    },
                contentDescription =
                    stringResource(
                        when {
                            state.hasEnded -> R.string.video_player_replay_content_description
                            state.isPlaying -> R.string.video_player_pause_content_description
                            else -> R.string.video_player_play_content_description
                        },
                    ),
                opticalSize = PLAY_PAUSE_ICON_SIZE,
            )
        }
        NubecitaOverlayIconButton(
            icon = NubecitaIconName.Forward10,
            accessibilityLabel = stringResource(R.string.video_player_skip_forward_content_description),
            onClick = { onEvent(VideoPlayerEvent.SkipForward) },
            size = SKIP_BUTTON_SIZE,
            glyphSize = SKIP_ICON_SIZE,
        )
    }
}

@Composable
internal fun MuteButton(
    isMuted: Boolean,
    onClick: () -> Unit,
) {
    // Stays a Role.Button with a state-dependent label rather than
    // becoming a Role.Switch like the trending feed's mute cell. The
    // switch form wants a plain noun ("Mute") and these strings are
    // inverse verbs ("Unmute"/"Mute"), so converting would change
    // TalkBack output and need new strings in three locales. That is
    // a deliberate follow-up, not a silent side effect of restyling.
    NubecitaOverlayIconButton(
        icon = if (isMuted) NubecitaIconName.VolumeOff else NubecitaIconName.VolumeUp,
        accessibilityLabel =
            stringResource(
                if (isMuted) {
                    R.string.video_player_unmute_content_description
                } else {
                    R.string.video_player_mute_content_description
                },
            ),
        onClick = onClick,
    )
}

@Composable
internal fun PopOutButton(onClick: () -> Unit) {
    NubecitaOverlayIconButton(
        icon = NubecitaIconName.PictureInPictureAlt,
        accessibilityLabel = stringResource(R.string.video_player_pip_content_description),
        onClick = onClick,
    )
}

@Composable
internal fun TheaterModeButton(
    isActive: Boolean,
    onClick: () -> Unit,
) {
    NubecitaOverlayIconButton(
        icon = if (isActive) NubecitaIconName.CloseFullscreen else NubecitaIconName.Theaters,
        accessibilityLabel =
            stringResource(
                if (isActive) {
                    R.string.video_player_theater_mode_exit_content_description
                } else {
                    R.string.video_player_theater_mode_content_description
                },
            ),
        onClick = onClick,
    )
}

/**
 * The center band: the [transport] row with the [utility] row (mute, pop-out)
 * beneath it, or beside it when the band is too short for both. A folded phone
 * in landscape gives the band about 110dp, less than the 128dp the two rows
 * need, and the utility row was clipped away, taking the only way into
 * picture-in-picture with it (nubecita-96l4.2.3). Decided while measuring, so
 * a rotation or a window resize relayouts the cluster without recomposing it.
 * When neither arrangement fits it keeps the column.
 */
@Composable
private fun TransportCluster(
    transport: @Composable () -> Unit,
    utility: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(transport, utility),
        modifier = modifier,
    ) { (transportMeasurables, utilityMeasurables), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val transportRow = transportMeasurables.map { it.measure(loose) }
        val utilityRow = utilityMeasurables.map { it.measure(loose) }
        val all = transportRow + utilityRow
        val columnGap = TRANSPORT_UTILITY_ROW_GAP.roundToPx()
        val rowGap = TRANSPORT_UTILITY_SIDE_GAP.roundToPx()
        val columnHeight = all.sumOf { it.height } + columnGap * (all.size - 1).coerceAtLeast(0)
        val rowWidth = all.sumOf { it.width } + rowGap * (all.size - 1).coerceAtLeast(0)
        val sideBySide = columnHeight > constraints.maxHeight && rowWidth <= constraints.maxWidth
        // Placed against the final (constrained) size, and with placeRelative,
        // so the row mirrors in a right-to-left locale as the Row it replaced did.
        if (sideBySide) {
            val layoutWidth = constraints.constrainWidth(rowWidth)
            val layoutHeight = constraints.constrainHeight(all.maxOf { it.height })
            layout(layoutWidth, layoutHeight) {
                var x = ((layoutWidth - rowWidth) / 2f).roundToInt().coerceAtLeast(0)
                all.forEach { placeable ->
                    placeable.placeRelative(x, ((layoutHeight - placeable.height) / 2f).roundToInt())
                    x += placeable.width + rowGap
                }
            }
        } else {
            val layoutWidth = constraints.constrainWidth(all.maxOf { it.width })
            layout(layoutWidth, constraints.constrainHeight(columnHeight)) {
                var y = 0
                all.forEach { placeable ->
                    // Rounded like Column's CenterHorizontally, so the column is
                    // pixel-identical to the Column it replaced.
                    placeable.placeRelative(((layoutWidth - placeable.width) / 2f).roundToInt(), y)
                    y += placeable.height + columnGap
                }
            }
        }
    }
}

private val TRANSPORT_UTILITY_ROW_GAP = 8.dp
private val TRANSPORT_UTILITY_SIDE_GAP = 24.dp

// Centered transport cluster sizing. The play/pause is intentionally larger
// than the skip buttons so it reads as the primary control; the pressed corner
// drives the round→squircle morph.
// Matches SharedVideoPlayer.POSITION_POLLING_INTERVAL_MS (250ms). Kept as a
// local literal rather than wiring a :core:video constant through the UI layer —
// the seek-bar smoothing only needs to *match* the poll cadence, not depend on it.
private const val POSITION_TICK_MS = 250

// Fraction-of-track delta above which a position change is treated as a seek /
// skip / loop wrap (snap the playhead) rather than a playback tick (glide). A
// 250ms tick advances by 0.25s/duration — far below 8% for any clip longer than
// ~3s — so normal playback always glides while deliberate jumps snap. The
// failure mode is graceful: a mis-classified delta just snaps instead of
// gliding (or vice-versa), never sticks.
private const val SEEK_SNAP_THRESHOLD = 0.08f

private val SKIP_BUTTON_SIZE = 52.dp
private val SKIP_ICON_SIZE = 28.dp
private val PLAY_PAUSE_BUTTON_SIZE = 72.dp
private val PLAY_PAUSE_ICON_SIZE = 36.dp
private val PLAY_PAUSE_PRESSED_CORNER = 27.dp

/**
 * Wavy seek bar (design D3): a Material 3 `Slider` whose track slot is a
 * [LinearWavyProgressIndicator] — the played portion renders as a wave, the
 * remaining portion as a flat track. The slider keeps the thumb, gesture, and
 * accessibility; only the track painting changes, so the drag-to-commit
 * semantics are unchanged.
 *
 * Drag-only commit: `onValueChange` fires many times per gesture (every touch
 * frame), but `seekTo` on Media3 can be expensive for HLS-backed playback
 * (segment fetch, decoder flush). Track the drag fraction locally and only
 * fire [onSeek] on `onValueChangeFinished` so a single scrub gesture produces a
 * single seek. The wave amplitude eases to 0 while scrubbing so the playhead
 * reads cleanly, then eases back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun VideoPlayerSeekBar(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draggingFraction: Float? by remember { mutableStateOf(null) }
    val seekContentDescription = stringResource(R.string.video_player_seek_content_description)
    val positionFraction =
        if (durationMs > 0L) {
            // Position can outrun duration near EOS or while the player's
            // duration probe lags the position polling tick — Slider crashes
            // if value escapes valueRange, so clamp defensively.
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    // Flatten the wave (amplitude → 0) while the user scrubs or if the video is paused/ended, then ease it back.
    // At the very end it stays flat even if playing: a finished clip plays for a moment to draw its last frame.
    val waveAmplitude by animateFloatAsState(
        targetValue = if (draggingFraction != null || !isPlaying || positionFraction == 1f) 0f else 1f,
        label = "seekBarAmplitude",
    )
    // Smooth the playhead between the 250ms position-polling ticks
    // (SharedVideoPlayer.POSITION_POLLING_INTERVAL_MS) — without this the handle
    // steps a quarter-second at a time. Drive it from an Animatable so we can be
    // selective: GLIDE small forward deltas (a normal playback tick) with a
    // linear tween matched to the poll interval, but SNAP large jumps (a scrub
    // seek, a skip, or a loop wrap). Snapping the large jumps is what keeps a
    // seek from rubber-banding — gliding toward a not-yet-settled polled position
    // would slide the handle backward to the pre-seek spot first. The snap path
    // also covers the paused/ended case (position isn't advancing). The displayed
    // value is the finger while scrubbing (1:1), else the animated position.
    val animatedPosition = remember { Animatable(positionFraction) }
    LaunchedEffect(positionFraction, isPlaying) {
        val isPlaybackTick = isPlaying && kotlin.math.abs(positionFraction - animatedPosition.value) < SEEK_SNAP_THRESHOLD
        if (isPlaybackTick) {
            animatedPosition.animateTo(
                targetValue = positionFraction,
                animationSpec = tween(durationMillis = POSITION_TICK_MS, easing = LinearEasing),
            )
        } else {
            animatedPosition.snapTo(positionFraction)
        }
    }
    // Material3 1.5.0-alpha28 deprecated the stateless value-based Slider in favor
    // of this SliderState-based overload. We keep the same controlled-value
    // pattern (draggingFraction while scrubbing, else the animated position) by
    // syncing state.value imperatively every recomposition — mirroring the
    // bridging pattern material3's own (now-deprecated) float overload used
    // internally.
    val state =
        remember {
            SliderState(value = draggingFraction ?: animatedPosition.value, trackRange = 0f..1f)
        }
    state.value = draggingFraction ?: animatedPosition.value
    Slider(
        state = state,
        onValueChange = { fraction ->
            if (durationMs > 0L) {
                draggingFraction = fraction.coerceIn(0f, 1f)
            }
        },
        onValueChangeFinished = {
            val committed = draggingFraction
            draggingFraction = null
            if (durationMs > 0L && committed != null) {
                onSeek((committed * durationMs).toLong())
            }
        },
        colors = SliderDefaults.colors(thumbColor = Color.White),
        track = { sliderState ->
            // Read the animated amplitude as a *value* here (subscribing this
            // slot to the animation) and close over that Float — NOT the
            // `by`-delegated State. The determinate LinearWavyProgressIndicator
            // bakes amplitude into a cached wave Path and only rebuilds it when
            // the amplitude *lambda identity* changes (its node.update does
            // `node.amplitude !== amplitude`); it never re-polls a stable
            // lambda. A lambda closing over the State delegate keeps one
            // identity forever, so when the wave flattens on pause/end *while
            // progress is also frozen* (no polling ticks), the cache is never
            // invalidated and the wave keeps moving until an unrelated
            // recomposition (chrome hide/show) builds a fresh node. Capturing
            // the Float makes the lambda identity track the value, so the cache
            // re-bakes as the amplitude animates. (nubecita-xr9z)
            val amplitude = waveAmplitude
            LinearWavyProgressIndicator(
                progress = { sliderState.value },
                modifier = Modifier.fillMaxWidth(),
                // Played wave = primary, matching M3 Expressive's default
                // indicator color and the design (the play button is primary
                // too). The thumb stays white so the playhead reads against the
                // wave; the remaining track is a light line over the scrim.
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.3f),
                amplitude = { amplitude },
            )
        },
        // Material's slider marks focus only with a faint state layer on the thumb, which
        // a keyboard user can't find over video. The ring goes in `modifier`, which the
        // slider applies outside its own focusable, so it hears that focus; white like the
        // overlay controls' rings, drawn inside the bar so the time labels stay clear.
        modifier =
            modifier
                .keyboardFocusRing(CircleShape, MaterialTheme.semanticColors.onVideoOverlay, fixtureTarget = FixtureFocus.SeekBar)
                .semantics { contentDescription = seekContentDescription },
    )
}

/**
 * `m:ss` for clips under an hour, `h:mm:ss` for longer.
 * Mirrors `feature/feed/impl/.../PostCardVideoEmbed.formatDuration`:
 * the format string runs through [Locale.ROOT] so digit shaping stays
 * ASCII (locales like `ar-SA` would otherwise render Eastern Arabic
 * numerals and divergence between devices/CI would break screenshot
 * tests). Operates on milliseconds (the chrome's native unit) instead
 * of seconds.
 */
internal fun formatPositionMs(positionMs: Long): String {
    val totalSec = (positionMs / 1_000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.ROOT, "%d:%02d", m, s)
    }
}

@Composable
internal fun VideoPlayerLoadingBody(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Black,
) {
    val loadingContentDescription = stringResource(R.string.video_player_loading_content_description)
    Box(
        modifier =
            modifier
                .background(containerColor)
                .semantics { contentDescription = loadingContentDescription },
        contentAlignment = Alignment.Center,
    ) {
        NubecitaWavyProgressIndicator(color = Color.White)
    }
}

@Composable
internal fun VideoPlayerErrorBody(
    error: VideoPlayerError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Black,
) {
    val (titleRes, bodyRes) =
        when (error) {
            VideoPlayerError.Network ->
                R.string.video_player_error_network_title to R.string.video_player_error_network_body
            VideoPlayerError.Decode ->
                R.string.video_player_error_decode_title to R.string.video_player_error_decode_body
            is VideoPlayerError.Unknown ->
                R.string.video_player_error_unknown_title to R.string.video_player_error_unknown_body
        }
    Column(
        modifier =
            modifier
                .background(containerColor)
                .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(titleRes),
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(bodyRes),
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onRetry) {
            Text(stringResource(R.string.video_player_error_retry))
        }
    }
}

@Composable
internal fun VideoPlayerActionGroup(
    state: VideoPlayerState,
    onEvent: (VideoPlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
    // Off where the comments are on screen anyway.
    hasCommentsAction: Boolean = true,
    hasBookmarkAndShareActions: Boolean = false,
) {
    val stats = state.stats
    val viewer = state.viewer
    val isLiked = viewer?.isLikedByViewer == true
    val isReposted = viewer?.isRepostedByViewer == true

    Row(
        modifier =
            modifier
                .clip(CircleShape)
                .background(MaterialTheme.semanticColors.videoOverlayScrim, CircleShape)
                .border(1.dp, MaterialTheme.semanticColors.onVideoOverlay.copy(alpha = 0.16f), CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoPlayerActionItem(
            icon = NubecitaIconName.Favorite,
            count = stats?.likeCount?.toLong(),
            active = isLiked,
            activeColor = MaterialTheme.semanticColors.likeAccentOnVideo,
            accessibilityLabel = stringResource(R.string.video_player_action_like),
            onClick = { onEvent(VideoPlayerEvent.LikeClicked) },
            testTag = "video_player_like_button",
            fixtureFocus = FixtureFocus.VideoPlayerLike,
        )

        Box(
            modifier =
                Modifier
                    .size(width = 1.dp, height = 20.dp)
                    .background(MaterialTheme.semanticColors.onVideoOverlay.copy(alpha = 0.16f)),
        )

        VideoPlayerActionItem(
            icon = NubecitaIconName.Repeat,
            count = stats?.repostCount?.toLong(),
            active = isReposted,
            activeColor = MaterialTheme.semanticColors.repostAccentOnVideo,
            accessibilityLabel = stringResource(R.string.video_player_action_repost),
            onClick = { onEvent(VideoPlayerEvent.RepostClicked) },
            testTag = "video_player_repost_button",
        )

        if (hasCommentsAction) {
            Box(
                modifier =
                    Modifier
                        .size(width = 1.dp, height = 20.dp)
                        .background(MaterialTheme.semanticColors.onVideoOverlay.copy(alpha = 0.16f)),
            )

            VideoPlayerActionItem(
                icon = NubecitaIconName.ChatBubble,
                count = stats?.replyCount?.toLong(),
                active = state.isCommentsOpen,
                activeColor = MaterialTheme.colorScheme.primary,
                accessibilityLabel = stringResource(R.string.video_player_action_comments),
                onClick = { onEvent(VideoPlayerEvent.CommentsClicked) },
                testTag = "video_player_comment_button",
            )
        }

        if (hasBookmarkAndShareActions) {
            VideoPlayerActionItem(
                icon = NubecitaIconName.Bookmark,
                active = viewer?.isBookmarked == true,
                activeColor = MaterialTheme.colorScheme.primary,
                accessibilityLabel = stringResource(DesignSystemR.string.postcard_action_bookmark),
                onClick = { onEvent(VideoPlayerEvent.BookmarkClicked) },
                testTag = "video_player_bookmark_button",
            )
            VideoPlayerActionItem(
                icon = NubecitaIconName.IosShare,
                accessibilityLabel = stringResource(DesignSystemR.string.postcard_action_share),
                onClick = { onEvent(VideoPlayerEvent.ShareClicked) },
                testTag = "video_player_share_button",
            )
        }
    }
}

@Composable
private fun VideoPlayerActionItem(
    icon: NubecitaIconName,
    accessibilityLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Long? = null,
    active: Boolean = false,
    activeColor: Color? = null,
    testTag: String? = null,
    fixtureFocus: FixtureFocus? = null,
) {
    val contentColor = MaterialTheme.semanticColors.onVideoOverlay
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                // The ripple's focus layer is a faint fill on the dark scrim. Inside the
                // item, not outset: the pill clips its children to its own shape.
                .keyboardFocusRing(CircleShape, contentColor, outset = OverMediaFocusRingOutset, fixtureTarget = fixtureFocus)
                .clickable(
                    role = Role.Button,
                    onClickLabel = accessibilityLabel,
                    onClick = onClick,
                ).then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        NubecitaIcon(
            name = icon,
            contentDescription = null,
            filled = active,
            tint = if (active) activeColor ?: contentColor else contentColor,
            opticalSize = 18.dp,
        )
        if (count != null && count > 0L) {
            Text(
                text = rememberCompactCount(count),
                style = MaterialTheme.typography.labelMedium,
                color = if (active) activeColor ?: contentColor else contentColor,
            )
        }
    }
}

/** Where [VideoPlayerChrome] is drawn, which picks its grid configuration and insets. */
internal enum class VideoPlayerChromeLayout {
    /** Over the video, auto-hiding. Phones, tablets, XR Home Space. */
    Overlay,

    /** The flat lower half of a foldable in tabletop posture. */
    Stacked,
}
