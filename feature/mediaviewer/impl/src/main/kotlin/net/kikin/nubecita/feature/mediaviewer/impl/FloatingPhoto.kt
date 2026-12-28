package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiComposable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toSize
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.zoomable.Viewport
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.spatial.CoordinateSpace
import net.kikin.nubecita.core.common.navigation.LocalAnimatedVisibilityScope
import net.kikin.nubecita.core.common.navigation.SharedImageCorners
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.spatial.SpatialLightbox
import net.kikin.nubecita.designsystem.spatial.spatialRoutePhase
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * In Android XR Full Space the photo floats by itself. The panel around it is see-through, so nothing
 * may be placed by the panel's edges.
 */

/** Where the open photo is, for the controls that lie on it. */
@Stable
internal class FloatingPhotoState {
    var isAtMinZoom: Boolean by mutableStateOf(true)

    /** Where the open photo is drawn in the panel. */
    var photoBounds: () -> Rect? by mutableStateOf({ null })
}

/** The viewer's layout in Full Space. */
@Composable
@UiComposable
internal fun FloatingPhoto(
    modifier: Modifier = Modifier,
    content:
        @Composable @UiComposable
        () -> Unit,
) {
    SpatialLightbox(
        phase = LocalAnimatedVisibilityScope.current?.transition.spatialRoutePhase(),
        modifier = modifier,
        content = content,
    )
}

/** The largest size of [aspectRatio] in [panel]. */
private fun fittedSize(
    aspectRatio: Float?,
    panel: IntSize,
): IntSize =
    when {
        aspectRatio == null || !aspectRatio.isFinite() || aspectRatio <= 0f -> panel
        panel.width > panel.height * aspectRatio -> IntSize((panel.height * aspectRatio).roundToInt(), panel.height)
        else -> IntSize(panel.width, (panel.width / aspectRatio).roundToInt())
    }

/**
 * Where the viewer's controls go: on the part of the photo that shows, but at least [minWidth] wide. That
 * is [zoomedPhoto] in the [panel], or else the photo as it first shows. The rest of the panel is see-through.
 */
internal fun chromeBounds(
    zoomedPhoto: Rect?,
    aspectRatio: Float?,
    panel: IntSize,
    minWidth: Int,
): IntRect {
    val whole = IntRect(IntOffset.Zero, panel)
    val photo =
        zoomedPhoto?.roundToIntRect()?.intersect(whole)?.takeUnless { it.isEmpty }
            ?: fittedSize(aspectRatio, panel).let { IntRect(IntOffset((panel.width - it.width) / 2, (panel.height - it.height) / 2), it) }
    val width = maxOf(photo.width, minWidth).coerceAtMost(panel.width)
    val left = (photo.center.x - width / 2).coerceIn(0, panel.width - width)
    return IntRect(left, photo.top, left + width, photo.bottom)
}

/** [chromeBounds] while the pager is at [position], between two pages while one is turned. */
internal fun chromeBounds(
    position: Float,
    aspectRatioOf: (page: Int) -> Float?,
    panel: IntSize,
    minWidth: Int,
): IntRect {
    val page = floor(position).toInt()
    val start = chromeBounds(zoomedPhoto = null, aspectRatioOf(page), panel, minWidth)
    if (position == page.toFloat()) return start
    return lerp(start, chromeBounds(zoomedPhoto = null, aspectRatioOf(page + 1), panel, minWidth), position - page)
}

/** Lays the controls out on the photo, wherever a zoom or the turning of a page has it. */
internal fun Modifier.onPhoto(
    floating: FloatingPhotoState,
    pager: PagerState,
    aspectRatioOf: (page: Int) -> Float?,
): Modifier =
    layout { measurable, constraints ->
        val panel = IntSize(constraints.maxWidth, constraints.maxHeight)
        val minWidth = MIN_CHROME_WIDTH.roundToPx()
        val bounds =
            if (floating.isAtMinZoom) {
                chromeBounds(pager.currentPage + pager.currentPageOffsetFraction, aspectRatioOf, panel, minWidth)
            } else {
                chromeBounds(floating.photoBounds(), aspectRatioOf(pager.currentPage), panel, minWidth)
            }
        val placeable = measurable.measure(Constraints.fixed(bounds.width, bounds.height))
        layout(panel.width, panel.height) { placeable.place(bounds.topLeft) }
    }

/**
 * Rounds the corners of the photo and not of its layout, which is larger. [bounds] is where the photo is
 * drawn; a zoomed photo ends where the panel does. Clears what is there, so only for a see-through panel.
 */
internal fun Modifier.roundPhotoCorners(
    radius: Dp,
    bounds: () -> Rect,
): Modifier =
    drawWithContent {
        drawContent()
        val photo = bounds().intersect(size.toRect())
        if (photo.isEmpty) return@drawWithContent
        val corners =
            Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(photo.inflate(1f))
                addRoundRect(RoundRect(photo, CornerRadius(radius.toPx())))
            }
        drawPath(corners, Color.Transparent, blendMode = BlendMode.Clear)
    }

/** What the viewer says while there is no photo, on a card: there is no panel to be seen around it. */
@Composable
internal fun FloatingStatus(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.size(width = 480.dp, height = 270.dp),
                shape = RoundedCornerShape(PostDetailsCardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                content = content,
            )
        }
    }
}

/** Close, the page count, ALT and save side by side. */
private val MIN_CHROME_WIDTH = 360.dp

/** In the photo's place until it is there. Without it the controls would float over nothing. */
@Composable
internal fun PhotoPlaceholder(
    aspectRatio: Float?,
    modifier: Modifier = Modifier,
) {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        val color = MaterialTheme.colorScheme.surfaceContainerHigh
        Spacer(
            modifier.fillMaxSize().drawBehind {
                val photo = fittedSize(aspectRatio, IntSize(size.width.roundToInt(), size.height.roundToInt())).toSize()
                drawRoundRect(
                    color = color,
                    topLeft = Offset((size.width - photo.width) / 2, (size.height - photo.height) / 2),
                    size = photo,
                    cornerRadius = CornerRadius(SharedImageCorners.CARD.toPx()),
                )
            },
        )
    }
}

/** Where the photo is drawn in its layout. */
internal val ZoomableState.photoBounds: Rect
    @OptIn(ExperimentalTelephotoApi::class)
    get() = with(coordinateSystem) { contentBounds.rectIn(CoordinateSpace.Viewport) }
