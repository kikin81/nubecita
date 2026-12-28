package net.kikin.nubecita.designsystem.spatial

import android.graphics.PixelFormat
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.subspace.SpatialBox
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.draw.scale
import androidx.xr.compose.subspace.layout.ResizePolicy
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.resizable
import androidx.xr.compose.subspace.layout.width

/**
 * The photo viewer in Full Space: [content] in the app's main panel, lifted towards the wearer.
 *
 * The panel is see-through and larger than most photos, so that a photo of any shape floats by itself
 * and has room to be zoomed. [content] draws the photo in the middle and must not draw a background.
 * The wearer can resize the panel by a handle at its corners. It keeps its shape, and the photo grows
 * with it; text and controls stay the size they are.
 *
 * Only for Full Space ([SpatialSessionEnvironment.isSpatialUiEnabled]), and for a full-screen route:
 * nothing else may be using the main panel.
 */
@Composable
@UiComposable
fun SpatialLightbox(
    phase: SpatialRoutePhase,
    modifier: Modifier = Modifier,
    content:
        @Composable @UiComposable
        () -> Unit,
) {
    val session = LocalSession.current
    if (session != null) {
        val dpPerMeter = session.dpPerMeter()
        val metrics = remember(dpPerMeter) { spatialLightboxMetrics(dpPerMeter) }
        var size by rememberSaveable { mutableFloatStateOf(1f) }
        val density = LocalDensity.current
        val resizePolicy =
            remember(density, metrics) {
                ResizePolicy.custom { event ->
                    size = resizedLightbox(with(density) { event.size.width.toDp() }, metrics.panelSize)
                }
            }
        ActivitySubspace {
            SpatialBox(SubspaceModifier.scale(metrics.scale)) {
                // Asked for while opening too: it changes hands without a moment in Home Space's size.
                if (phase != SpatialRoutePhase.Closing) {
                    SpatialMainPanel(
                        SubspaceModifier
                            .offset(z = metrics.lift)
                            .width(metrics.panelSize.width * size)
                            .height(metrics.panelSize.height * size)
                            .resizable(
                                enabled = phase == SpatialRoutePhase.Open,
                                minimumSize = (metrics.panelSize * smallestLightbox(metrics.panelSize)).toVolume(),
                                maximumSize = (metrics.panelSize * LARGEST_LIGHTBOX).toVolume(),
                                maintainAspectRatio = true,
                                resizePolicy = resizePolicy,
                            ),
                    )
                }
            }
        }
    }
    // Without this the see-through part is black while a sheet or dialog is open.
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val format = window?.attributes?.format
        window?.setFormat(PixelFormat.TRANSLUCENT)
        onDispose { format?.let(window::setFormat) }
    }
    // The app's root draws an opaque background in this window. This takes it out again, for this route only.
    Box(modifier = modifier.fillMaxSize().drawBehind { drawRect(Color.Transparent, blendMode = BlendMode.Clear) }) { content() }
}
