package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.adaptive.insetsOffHinge

private val MAX_CARD_WIDTH = 640.dp

/** As dark as the adaptive dialog's scrim. */
private const val SCRIM_ALPHA = 0.5f

/** How far the frame shrinks at the end of a back gesture, as the system's back preview does. */
private const val BACK_SCALE = 0.1f

/**
 * The frame the login screen is drawn in when it opens over what a guest is
 * browsing, in the same window as the screen beneath.
 *
 * - [isDialog] false (compact windows): [content] fills the window.
 * - [isDialog] true (600dp and wider): a centred card, at most 640dp wide and
 *   the window's full height, over a scrim. Tapping the scrim calls
 *   [onDismiss].
 *
 * On a half-folded device the card stays off the fold ([hingeInsets]). The insets
 * are consumed, so a screen that also pads for the fold does so only where it
 * fills the window.
 *
 * [appear] (0 to 1) fades the frame in; [backProgress] (0 to 1) shrinks it and
 * fades the scrim while a back gesture is in progress. Both are read only in
 * the draw and layer phases, so animating them never recomposes the frame. The
 * caller owns both animations and the back gesture itself.
 */
@Composable
fun SignInOverlayFrame(
    isDialog: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    appear: () -> Float = { 1f },
    backProgress: () -> Float = { 0f },
    hingeInsets: WindowInsets = insetsOffHinge(),
    content: @Composable () -> Unit,
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (isDialog) {
                        Modifier
                            .drawBehind { drawRect(Color.Black.copy(alpha = SCRIM_ALPHA * appear() * (1f - backProgress()))) }
                            .pointerInput(Unit) { detectTapGestures { currentOnDismiss() } }
                            .windowInsetsPadding(hingeInsets)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier =
                Modifier
                    .then(if (isDialog) Modifier.widthIn(max = MAX_CARD_WIDTH).fillMaxHeight() else Modifier.fillMaxSize())
                    .graphicsLayer {
                        alpha = appear()
                        val scale = 1f - BACK_SCALE * backProgress()
                        scaleX = scale
                        scaleY = scale
                    }
                    // Absorb taps on the card so they don't reach the scrim or the screen beneath.
                    .pointerInput(Unit) { detectTapGestures { } },
        ) {
            content()
        }
    }
}
