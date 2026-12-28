package net.kikin.nubecita.designsystem.spatial

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.compose.subspace.SpatialBox
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.draw.scale
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.width
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.IntSize2d
import androidx.xr.scenecore.ExperimentalSurfaceEntityPixelDimensionsApi
import androidx.xr.scenecore.SurfaceEntity
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap

/**
 * A photo that looks out from behind the open one.
 *
 * @property aspectRatio width / height, `null` while it is not known.
 */
@Immutable
data class LightboxNeighbour(
    val url: String,
    val aspectRatio: Float?,
)

/**
 * The photo viewer in Full Space: [content] in the app's main panel, lifted towards the wearer, with the
 * photos before and after it behind it on either side.
 *
 * The panel is see-through and larger than most photos, so that a photo of any shape floats by itself
 * and has room to be zoomed. [content] draws the photo in the middle and must not draw a background.
 *
 * Only for Full Space ([SpatialSessionEnvironment.isSpatialUiEnabled]), and for a full-screen route:
 * nothing else may be using the main panel.
 *
 * @param photoAspectRatio width / height of the open photo, `null` while it is not known.
 * @param left the neighbour on the left, `null` for none. In a right-to-left layout that is the next one.
 * @param neighbourAlpha how visible the neighbours are, 0 to 1, read outside composition. They can only
 *   be selected while they are in full view.
 */
@Composable
@UiComposable
fun SpatialLightbox(
    phase: SpatialRoutePhase,
    photoAspectRatio: Float?,
    left: LightboxNeighbour?,
    right: LightboxNeighbour?,
    neighbourAlpha: () -> Float,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier,
    content:
        @Composable @UiComposable
        () -> Unit,
) {
    val session = LocalSession.current
    if (session != null) {
        val dpPerMeter = session.dpPerMeter()
        val metrics = remember(dpPerMeter) { spatialLightboxMetrics(dpPerMeter) }
        ActivitySubspace {
            SpatialBox(SubspaceModifier.scale(metrics.scale)) {
                // Asked for while opening too: it changes hands without a moment in Home Space's size.
                if (phase != SpatialRoutePhase.Closing) {
                    SpatialMainPanel(
                        SubspaceModifier
                            .width(metrics.panelSize.width)
                            .height(metrics.panelSize.height)
                            .offset(z = metrics.lift),
                    )
                }
                if (phase == SpatialRoutePhase.Open) {
                    if (left != null) {
                        val placement = lightboxNeighbour(metrics.panelSize, photoAspectRatio, left.aspectRatio, metrics.peek)
                        NeighbourPhoto(session, left, placement.copy(x = -placement.x), neighbourAlpha, onLeftClick)
                    }
                    if (right != null) {
                        val placement = lightboxNeighbour(metrics.panelSize, photoAspectRatio, right.aspectRatio, metrics.peek)
                        NeighbourPhoto(session, right, placement, neighbourAlpha, onRightClick)
                    }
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

/**
 * A picture in space and not a panel: a panel is a window, which would take the hardware keys when it is
 * selected. It is not announced either. Screen readers and keys turn the page in the viewer itself.
 */
@Composable
@SubspaceComposable
private fun NeighbourPhoto(
    session: Session,
    photo: LightboxNeighbour,
    placement: CinemaPlacement,
    alpha: () -> Float,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val currentAlpha by rememberUpdatedState(alpha)
    val currentOnClick by rememberUpdatedState(onClick)
    val picture =
        remember(session) {
            SurfaceEntity.create(session, stereoMode = SurfaceEntity.StereoMode.MONO).apply {
                edgeFeatheringParams = SurfaceEntity.EdgeFeatheringParams.RectangleFeather(EDGE_FEATHER, EDGE_FEATHER)
                setAlpha(0f)
            }
        }
    // Until its own picture is drawn the surface shows another one's.
    var drawnUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(picture, photo.url) {
        val bitmap = loadBitmap(context, photo.url) ?: return@LaunchedEffect
        picture.showPicture(bitmap)
        drawnUrl = photo.url
    }
    val currentUrl by rememberUpdatedState(photo.url)
    LaunchedEffect(picture) {
        snapshotFlow { if (drawnUrl == currentUrl) currentAlpha() else 0f }.collect {
            picture.setAlpha(it)
            // At 0 alone, the picture stayed in view until something else was drawn.
            picture.setEnabled(it > 0f)
        }
    }
    ClickEffect(session, picture) { if (drawnUrl == photo.url && currentAlpha() == 1f) currentOnClick() }

    val dpPerMeter = session.dpPerMeter()
    DisposableEffect(picture, placement.size, dpPerMeter) {
        picture.shape = SurfaceEntity.Shape.Quad(FloatSize2d(placement.size.width.value / dpPerMeter, placement.size.height.value / dpPerMeter))
        onDispose { }
    }
    SceneCoreEntity(factory = { picture }, modifier = SubspaceModifier.placed(placement))
}

private suspend fun loadBitmap(
    context: Context,
    url: String,
): Bitmap? {
    val request =
        ImageRequest
            .Builder(context)
            .data(url)
            .size(NEIGHBOUR_PIXELS)
            // A canvas from lockCanvas can't draw a hardware bitmap.
            .allowHardware(false)
            .build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

/** Draws [bitmap] over the whole surface, a little darker than the open photo. */
@OptIn(ExperimentalSurfaceEntityPixelDimensionsApi::class)
private fun SurfaceEntity.showPicture(bitmap: Bitmap) {
    setSurfacePixelDimensions(IntSize2d(bitmap.width, bitmap.height))
    val surface = getSurface()
    val canvas = surface.lockCanvas(null)
    canvas.drawBitmap(bitmap, 0f, 0f, null)
    canvas.drawColor(NEIGHBOUR_SCRIM)
    surface.unlockCanvasAndPost(canvas)
}

/** Of the width and of the height, on each side. */
private const val EDGE_FEATHER = 0.04f
private const val NEIGHBOUR_PIXELS = 1_024
private const val NEIGHBOUR_SCRIM = 0x59000000
