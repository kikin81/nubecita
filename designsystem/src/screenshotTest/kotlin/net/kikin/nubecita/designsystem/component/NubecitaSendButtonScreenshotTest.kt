package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview

/**
 * The send button's keyboard focus ring (T-Drawable_Focus), drawn 2dp clear of the 40dp
 * button at the edge of its 48dp touch target. Forced through [LocalFocusShownInFixture]: the
 * screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "send-button-focused-light")
@Preview(name = "send-button-focused-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun NubecitaSendButtonFocusedPreview() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.SendButton) {
        NubecitaSendButton(onClick = {})
    }
}
