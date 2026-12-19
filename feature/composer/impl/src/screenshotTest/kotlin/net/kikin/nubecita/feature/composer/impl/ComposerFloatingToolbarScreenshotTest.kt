package net.kikin.nubecita.feature.composer.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.feature.composer.impl.internal.ComposerFloatingToolbar

/**
 * The composer's bottom toolbar, anchored bottom-centre as ComposerScreen places
 * it (nubecita-3aa1.7). At 280dp — a split-screen or freeform window — the whole
 * toolbar must sit inside the window with Post fully visible: the tools scroll
 * inside the bar instead. The 360dp fixture is a phone and must look as it always
 * has. The toolbar's only visible label is "GIF", the same in es-419 and pt-BR.
 *
 * Every fixture carries the add-post button at the end of the pill, after a
 * divider, as the composer shows it outside edit mode.
 */
@Composable
private fun ToolbarInWindow(
    canPost: Boolean = true,
    canAddPost: Boolean = true,
) {
    NubecitaCanvasPreviewTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            ComposerFloatingToolbar(
                canPost = canPost,
                isSubmitting = false,
                canAddImage = true,
                canAddGif = true,
                showAudience = true,
                onPostClick = {},
                onAddImageClick = {},
                onGifClick = {},
                onLanguageClick = {},
                onAudienceClick = {},
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                canAddPost = canAddPost,
                showAddPost = true,
            )
        }
    }
}

@PreviewTest
@Preview(name = "composer-toolbar-narrow-280dp", showBackground = true, widthDp = 280, heightDp = 120)
@Composable
private fun ComposerToolbarNarrowScreenshot() {
    ToolbarInWindow()
}

@PreviewTest
@Preview(name = "composer-toolbar-phone-360dp", showBackground = true, widthDp = 360, heightDp = 120)
@Composable
private fun ComposerToolbarPhoneScreenshot() {
    ToolbarInWindow()
}

// The narrowest window in es-419: the extra button must not push Post out.
@PreviewTest
@Preview(name = "composer-toolbar-narrow-280dp-es419", showBackground = true, widthDp = 280, heightDp = 120, locale = "b+es+419")
@Composable
private fun ComposerToolbarNarrowLocalizedScreenshot() {
    ToolbarInWindow()
}

// At the thread's post limit (or while submitting) the add-post button is disabled;
// with nothing to post, so is Post.
@PreviewTest
@Preview(name = "composer-toolbar-add-post-disabled", showBackground = true, widthDp = 360, heightDp = 120)
@Composable
private fun ComposerToolbarAddPostDisabledScreenshot() {
    ToolbarInWindow(canPost = false, canAddPost = false)
}
