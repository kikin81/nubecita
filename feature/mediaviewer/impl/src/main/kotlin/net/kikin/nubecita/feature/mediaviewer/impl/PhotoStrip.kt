package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.launch
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.thumbOrFullsize
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.NubecitaAsyncImage
import net.kikin.nubecita.designsystem.component.OverMediaFocusRingOutset
import net.kikin.nubecita.designsystem.component.keyboardFocusRing
import net.kikin.nubecita.designsystem.semanticColors
import kotlin.time.Duration.Companion.milliseconds

/**
 * The post's photos in a row, the open one large, for Android XR Full Space. The strip and the photo
 * follow each other: selecting or scrolling here turns the page, and turning the page scrolls here.
 */
@Composable
internal fun PhotoStrip(
    images: ImmutableList<ImageUi>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        Surface(
            modifier = modifier.width(photoStripWidth(images.size)),
            shape = RoundedCornerShape(PostDetailsCardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            val content = Modifier.padding(STRIP_PADDING).height(STRIP_HEIGHT)
            if (images.size > 2) PhotoCarousel(images, pagerState, content) else PhotoPair(images, pagerState, content)
        }
    }
}

@Composable
private fun PhotoCarousel(
    images: ImmutableList<ImageUi>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    val strip = rememberCarouselState(initialItem = pagerState.currentPage) { images.size }
    var isFollowing by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState, strip) {
        // One move at a time: animateScrollToItem doesn't make up for the distance an interrupted one left.
        // In a coroutine of its own, because a hand on the strip cancels it.
        var followed = -1
        snapshotFlow { pagerState.targetPage }.collect { target ->
            // When a finger lets go short of the middle, the target is the photo being left until the fling
            // has begun. The strip would go back to that one and then come again.
            // The wait makes the strip that much later when the photo does slide back. If the fling begins
            // later still, the strip only makes the extra move.
            if (target == pagerState.currentPage && target != followed) delay(FLING_START)
            val page = pagerState.targetPage
            if (page == followed) return@collect
            followed = page
            isFollowing = true
            launch {
                strip.animateScrollToItem(page)
                // It is there already, but can still count from the photo it came from, and would then
                // go too far the next time.
                strip.scrollToItem(page)
            }.join()
            isFollowing = false
        }
    }
    LaunchedEffect(pagerState, strip) {
        // Each false after the first true is the wearer letting go of the strip.
        snapshotFlow { strip.isScrollInProgress && !isFollowing }
            .dropWhile { !it }
            .collectLatest { isScrolledByWearer ->
                if (isScrolledByWearer || isFollowing) return@collectLatest
                val page = strip.currentItem
                // A short drag can end between two photos, and Material then leaves it there.
                isFollowing = true
                try {
                    strip.scrollToItem(page)
                } finally {
                    isFollowing = false
                }
                pagerState.animateScrollToPage(page)
            }
    }

    HorizontalCenteredHeroCarousel(
        state = strip,
        preferredItemWidth = OPEN_PHOTO_WIDTH,
        minSmallItemWidth = OTHER_PHOTO_WIDTH,
        maxSmallItemWidth = OTHER_PHOTO_WIDTH,
        itemSpacing = PHOTO_GAP,
        modifier = modifier,
    ) { page ->
        val border = openPhotoBorder(page == pagerState.targetPage)
        StripPhoto(
            page = page,
            images = images,
            pagerState = pagerState,
            modifier = Modifier.maskClip(PhotoShape).then(if (border != null) Modifier.maskBorder(border, PhotoShape) else Modifier),
        )
    }
}

/**
 * Two photos, which leave nothing to scroll. Not a carousel: with two items Material's doesn't know which one
 * it has scrolled to, and then stays where it is when told to go back.
 */
@Composable
private fun PhotoPair(
    images: ImmutableList<ImageUi>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(PHOTO_GAP)) {
        images.indices.forEach { page ->
            val isOpen = page == pagerState.targetPage
            val width by animateDpAsState(
                targetValue = if (isOpen) OPEN_PHOTO_WIDTH else OTHER_PHOTO_WIDTH,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "photo_width",
            )
            val border = openPhotoBorder(isOpen)
            StripPhoto(
                page = page,
                images = images,
                pagerState = pagerState,
                modifier =
                    Modifier
                        .width(width)
                        .clip(PhotoShape)
                        .then(if (border != null) Modifier.border(border, PhotoShape) else Modifier),
            )
        }
    }
}

@Composable
private fun openPhotoBorder(isOpen: Boolean): BorderStroke? = if (isOpen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null

@Composable
private fun StripPhoto(
    page: Int,
    images: ImmutableList<ImageUi>,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val image = images[page]
    val isOpen = page == pagerState.targetPage
    Box(
        modifier =
            modifier
                .fillMaxHeight()
                // Inside the open photo's border, with a dark line of its own: the photo can be white.
                .keyboardFocusRing(PhotoShape, MaterialTheme.semanticColors.onVideoOverlay, outset = OverMediaFocusRingOutset)
                .keyboardFocusRing(PhotoShape, MaterialTheme.semanticColors.videoOverlayScrim, outset = OverMediaFocusRingOutset * 2)
                .semantics { selected = isOpen }
                .clickable(role = Role.Button) { scope.launch { pagerState.animateScrollToPage(page) } },
        contentAlignment = Alignment.Center,
    ) {
        NubecitaAsyncImage(
            model = image.thumbOrFullsize(),
            contentDescription =
                image.altText?.ifBlank { null } ?: stringResource(R.string.mediaviewer_page_indicator, page + 1, images.size),
            // As large as when open, so that a photo changes how much of it is in view, and not its scale.
            modifier = Modifier.requiredWidth(OPEN_PHOTO_WIDTH).fillMaxHeight(),
            contentScale = ContentScale.Crop,
        )
    }
}

/**
 * As wide as the open photo and one on either side, or with two photos the other one. Exactly, because the
 * carousel makes more of the photos large if there is room to spare.
 */
internal fun photoStripWidth(photoCount: Int): Dp {
    val others = (photoCount - 1).coerceIn(0, 2)
    return OPEN_PHOTO_WIDTH + (OTHER_PHOTO_WIDTH + PHOTO_GAP) * others + STRIP_PADDING * 2
}

private val OPEN_PHOTO_WIDTH = 176.dp
private val OTHER_PHOTO_WIDTH = 96.dp
private val STRIP_HEIGHT = 96.dp
private val PHOTO_GAP = 4.dp
private val STRIP_PADDING = 8.dp
private val PhotoShape = RoundedCornerShape(20.dp)
private val FLING_START = 50.milliseconds
