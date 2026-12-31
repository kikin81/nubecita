package net.kikin.nubecita.feature.mediaviewer.impl

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.FixtureFocus
import net.kikin.nubecita.designsystem.component.LocalFocusShownInFixture
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.spatial.DefaultSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.LocalSpatialSessionEnvironment
import kotlin.time.Instant

/**
 * Screenshot baselines for `MediaViewerScreen`'s view-mode matrix:
 * `Loading`, three `Error` variants, `Loaded(single)`, `Loaded(multi)`
 * with chrome and the `ALT` badge, and `Loaded` with the alt-text bottom
 * sheet open.
 *
 * Driven through [MediaViewerScreenContent] directly with fixture state
 * inputs so the captures are deterministic across machines: no Hilt
 * graph, no `PostRepository` call, no live network. The pager's
 * `ZoomableAsyncImage` cells render Coil's preview placeholder (preview
 * tooling doesn't hit the network) so the baselines verify chrome
 * geometry + black-canvas hierarchy + sheet positioning, not image
 * content.
 */

@PreviewTest
@Preview(name = "loading-light", showBackground = true)
@Preview(name = "loading-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadingScreenshot() {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state = MediaViewerState(loadStatus = MediaViewerLoadStatus.Loading),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "error-network-light", showBackground = true)
@Preview(name = "error-network-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerErrorNetworkScreenshot() {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state = MediaViewerState(loadStatus = MediaViewerLoadStatus.Error(MediaViewerError.Network)),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "error-not-found-light", showBackground = true)
@Preview(name = "error-not-found-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerErrorNotFoundScreenshot() {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state = MediaViewerState(loadStatus = MediaViewerLoadStatus.Error(MediaViewerError.NotFound)),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "error-no-images-light", showBackground = true)
@Preview(name = "error-no-images-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerErrorNoImagesScreenshot() {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state = MediaViewerState(loadStatus = MediaViewerLoadStatus.Error(MediaViewerError.NoImages)),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "loaded-single-light", showBackground = true)
@Preview(name = "loaded-single-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadedSingleScreenshot() {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = previewPost(),
                            images = persistentListOf(previewImage(0, altText = "the cat sat on the mat")),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "loaded-savable-light", showBackground = true)
@Preview(name = "loaded-savable-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadedSavableScreenshot() {
    // canSave = true, which the other fixtures leave at its false default —
    // without this the save affordance appears in no baseline at all and the
    // screenshots would pin its absence rather than its appearance.
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = previewPost(),
                            images = persistentListOf(previewImage(0, altText = "the cat sat on the mat")),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                            canSave = true,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "loaded-saving-light", showBackground = true)
@Preview(name = "loaded-saving-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadedSavingScreenshot() {
    // Mid-save: the icon is replaced by the brand progress indicator, and the
    // chrome must still be present (the auto-fade is suspended while saving).
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = previewPost(),
                            images = persistentListOf(previewImage(0, altText = "the cat sat on the mat")),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                            canSave = true,
                            isSaving = true,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "loaded-multi-light", showBackground = true)
@Preview(name = "loaded-multi-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadedMultiScreenshot() {
    // Three images with chrome visible: page indicator should read "1 / 3"
    // and the ALT badge should render (current image has alt text).
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = previewPost(),
                            images =
                                persistentListOf(
                                    previewImage(0, altText = "first image alt text"),
                                    previewImage(1, altText = null),
                                    previewImage(2, altText = "third"),
                                ),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "loaded-multi-no-alt-light", showBackground = true)
@Preview(name = "loaded-multi-no-alt-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerLoadedMultiNoAltScreenshot() {
    // Verifies the ALT badge does NOT render when the current image has
    // no alt text (the centered page indicator should stay perfectly
    // centered with the close button on the left).
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = previewPost(),
                            images =
                                persistentListOf(
                                    previewImage(0, altText = null),
                                    previewImage(1, altText = null),
                                ),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

@PreviewTest
@Preview(name = "details-long-caption-light", showBackground = true)
@Preview(name = "details-long-caption-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerDetailsLongCaptionScreenshot() {
    DetailsPreview(previewPost(text = LONG_CAPTION, liked = true))
}

@PreviewTest
@Preview(name = "details-no-caption-light", showBackground = true)
@Preview(name = "details-no-caption-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerDetailsNoCaptionScreenshot() {
    DetailsPreview(previewPost(text = ""))
}

/**
 * The keyboard focus ring on the author row and on the caption (T-Drawable_Focus), the two
 * stops in the details overlay that are not overlay controls. Forced through
 * [LocalFocusShownInFixture]: the screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "details-focus-author-light", showBackground = true)
@Preview(name = "details-focus-author-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerDetailsFocusAuthorScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.MediaViewerAuthor) {
        DetailsPreview(previewPost())
    }
}

@PreviewTest
@Preview(name = "details-focus-caption-light", showBackground = true)
@Preview(name = "details-focus-caption-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MediaViewerDetailsFocusCaptionScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.MediaViewerCaption) {
        DetailsPreview(previewPost())
    }
}

/**
 * Android XR Full Space, where the details float below the photo's panel. Only the light theme: the card
 * is the same in both, and dark over a light theme is what could go wrong.
 */
@PreviewTest
@Preview(name = "details-card-light", widthDp = 600)
@Composable
private fun MediaViewerDetailsCardScreenshot() {
    CompositionLocalProvider(
        LocalSpatialSessionEnvironment provides DefaultSpatialSessionEnvironment(isXr = true, isSpatialUiEnabled = true),
    ) {
        NubecitaCanvasPreviewTheme {
            Box(Modifier.padding(20.dp)) {
                PostDetailsCard(
                    post = previewPost(text = LONG_CAPTION, liked = true),
                    callbacks = PostCallbacks(),
                    onAuthorClick = {},
                    onCaptionClick = {},
                    onCommentsClick = {},
                    onRepostClick = {},
                    onInteraction = {},
                )
            }
        }
    }
}

/** The strip of photos above the card, of which the third of five is open. One theme: it is always dark. */
@PreviewTest
@Preview(name = "photo-strip", widthDp = 440, heightDp = 160)
@Composable
private fun MediaViewerPhotoStripScreenshot() {
    PhotoStripPreview(photoCount = 5, openPhoto = 2)
}

/** With two photos there is one beside the open one, and no empty place. */
@PreviewTest
@Preview(name = "photo-strip-two", widthDp = 440, heightDp = 160)
@Composable
private fun MediaViewerPhotoStripTwoScreenshot() {
    PhotoStripPreview(photoCount = 2, openPhoto = 1)
}

@Composable
private fun PhotoStripPreview(
    photoCount: Int,
    openPhoto: Int,
) {
    NubecitaCanvasPreviewTheme {
        Box(Modifier.background(SeenThroughThePanel).padding(20.dp)) {
            PhotoStrip(
                images = List(photoCount) { previewImage(it, altText = null) }.toImmutableList(),
                pagerState = rememberPagerState(initialPage = openPhoto) { photoCount },
            )
        }
    }
}

/**
 * Android XR Full Space, where the photo floats by itself: the blue is what is seen through the panel.
 * One theme, since nothing here follows it. Not the whole screen: a screenshot draws the details over the
 * photo, which are in a window of their own.
 */
@PreviewTest
@Preview(name = "floating-portrait", widthDp = 984, heightDp = 600)
@Composable
private fun MediaViewerFloatingPortraitScreenshot() {
    FloatingPhotoPreview(aspectRatio = 0.56f)
}

@PreviewTest
@Preview(name = "floating-panorama", widthDp = 984, heightDp = 600)
@Composable
private fun MediaViewerFloatingPanoramaScreenshot() {
    FloatingPhotoPreview(aspectRatio = 2.4f)
}

@PreviewTest
@Preview(name = "floating-loading", widthDp = 984, heightDp = 600)
@Composable
private fun MediaViewerFloatingLoadingScreenshot() {
    FloatingStatusPreview(MediaViewerLoadStatus.Loading)
}

@PreviewTest
@Preview(name = "floating-error", widthDp = 984, heightDp = 600)
@Composable
private fun MediaViewerFloatingErrorScreenshot() {
    FloatingStatusPreview(MediaViewerLoadStatus.Error(MediaViewerError.Network))
}

/** The narrowest window: all the controls at the end, and the page indicator beside them, or below them in a large font. */
@PreviewTest
@Preview(name = "controls-new-window-narrow", widthDp = 320, heightDp = 64)
@Preview(name = "controls-new-window-large-font", fontScale = 2f, widthDp = 320, heightDp = 120)
@Preview(name = "controls-new-window-wide", widthDp = 840, heightDp = 64)
@Composable
private fun MediaViewerControlsNewWindowScreenshot() {
    NubecitaCanvasPreviewTheme {
        Box(Modifier.background(Color.Black)) {
            OverlayChrome(
                currentIndex = 1,
                totalImages = 10,
                hasAltText = true,
                canSave = true,
                isSaving = false,
                onClose = {},
                onAltBadgeClick = {},
                onSaveClick = {},
                closeFocusRequester = remember { FocusRequester() },
                onOpenInNewWindowClick = {},
            )
        }
    }
}

@Composable
private fun FloatingPhotoPreview(aspectRatio: Float) {
    NubecitaCanvasPreviewTheme {
        Box(Modifier.background(SeenThroughThePanel)) {
            PhotoPlaceholder(aspectRatio)
            OverlayChrome(
                currentIndex = 0,
                totalImages = 3,
                hasAltText = true,
                canSave = true,
                isSaving = false,
                onClose = {},
                onAltBadgeClick = {},
                onSaveClick = {},
                closeFocusRequester = remember { FocusRequester() },
                modifier = Modifier.onPhoto(remember { FloatingPhotoState() }, rememberPagerState { 1 }) { aspectRatio },
            )
        }
    }
}

@Composable
private fun FloatingStatusPreview(status: MediaViewerLoadStatus) {
    NubecitaCanvasPreviewTheme {
        Box(Modifier.background(SeenThroughThePanel)) {
            MediaViewerScreenContent(
                state = MediaViewerState(loadStatus = status),
                onRetry = {},
                onDismissRequest = {},
                onPageChange = {},
                onTapImage = {},
                onAltBadgeClick = {},
                onAltSheetDismiss = {},
                onChromeAutoFadeTimeout = {},
                onSaveClick = {},
                floating = remember { FloatingPhotoState() },
            )
        }
    }
}

private val SeenThroughThePanel = Color(0xFF6A86B8)

@Composable
private fun DetailsPreview(post: PostUi) {
    NubecitaCanvasPreviewTheme {
        MediaViewerScreenContent(
            state =
                MediaViewerState(
                    loadStatus =
                        MediaViewerLoadStatus.Loaded(
                            post = post,
                            images = persistentListOf(previewImage(0, altText = null)),
                            currentIndex = 0,
                            isChromeVisible = true,
                            isAltSheetOpen = false,
                        ),
                ),
            onRetry = {},
            onDismissRequest = {},
            onPageChange = {},
            onTapImage = {},
            onAltBadgeClick = {},
            onAltSheetDismiss = {},
            onChromeAutoFadeTimeout = {},
            onSaveClick = {},
        )
    }
}

private const val LONG_CAPTION =
    "A long afternoon at the coast, with the tide out further than anyone remembered and the " +
        "light going gold over the rocks, so we stayed until the last of it had gone and walked " +
        "back along the sand without saying much at all."

private fun previewPost(
    text: String = "when a kid gives you a fake ID",
    liked: Boolean = false,
): PostUi =
    PostUi(
        id = "at://preview",
        cid = "bafyreipreview",
        author =
            AuthorUi(
                did = "did:plc:preview",
                handle = "alice.bsky.social",
                displayName = "Alice Chen",
                avatarUrl = null,
            ),
        createdAt = Instant.parse("2026-04-25T12:00:00Z"),
        text = text,
        facets = persistentListOf(),
        embed = EmbedUi.Images(items = persistentListOf(previewImage(0, altText = null))),
        stats = PostStatsUi(replyCount = 18, repostCount = 752, likeCount = 11000),
        viewer = ViewerStateUi(isLikedByViewer = liked),
        repostedBy = null,
    )

private fun previewImage(
    index: Int,
    altText: String?,
): ImageUi =
    ImageUi(
        fullsizeUrl = "https://example.com/placeholder/$index.jpg",
        thumbUrl = "https://example.com/placeholder/$index.jpg",
        altText = altText,
        aspectRatio = 1.5f,
    )
