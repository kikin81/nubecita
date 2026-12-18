package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme

/**
 * Screenshot baselines for [SignInOverlayFrame] over a stand-in feed, at the
 * three widths it is drawn at: full screen on a phone (compact), and a centred
 * card over a scrim on an unfolded foldable (medium) and a tablet (expanded).
 * The sign-in prompt stands in for the login screen, which lives in
 * `:feature:login:impl`.
 */

@PreviewTest
@Preview(name = "sign-in-overlay-phone-light", showBackground = true, widthDp = 412, heightDp = 892)
@Preview(
    name = "sign-in-overlay-phone-dark",
    showBackground = true,
    widthDp = 412,
    heightDp = 892,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInOverlayPhoneScreenshot() {
    SignInOverlayFixture(isDialog = false)
}

@PreviewTest
@Preview(name = "sign-in-overlay-foldable-light", showBackground = true, widthDp = 802, heightDp = 802)
@Preview(
    name = "sign-in-overlay-foldable-dark",
    showBackground = true,
    widthDp = 802,
    heightDp = 802,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInOverlayFoldableScreenshot() {
    SignInOverlayFixture(isDialog = true)
}

@PreviewTest
@Preview(name = "sign-in-overlay-tablet-light", showBackground = true, widthDp = 1280, heightDp = 800)
@Preview(
    name = "sign-in-overlay-tablet-dark",
    showBackground = true,
    widthDp = 1280,
    heightDp = 800,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInOverlayTabletScreenshot() {
    SignInOverlayFixture(isDialog = true)
}

@Composable
private fun SignInOverlayFixture(isDialog: Boolean) {
    NubecitaCanvasPreviewTheme {
        Box {
            StandInFeed()
            SignInOverlayFrame(isDialog = isDialog, onDismiss = {}) {
                SignInPrompt(variant = SignInPromptVariant.Generic, onSignIn = {}, onCreateAccount = {})
            }
        }
    }
}

/** Rows of text standing in for the feed beneath, so the scrim has something to dim. */
@Composable
private fun StandInFeed() {
    Column {
        repeat(FEED_ROWS) { index ->
            Text(
                text = "Post ${index + 1}: a guest was reading this when they tapped like.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            )
            HorizontalDivider()
        }
    }
}

private const val FEED_ROWS = 12
