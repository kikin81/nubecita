package net.kikin.nubecita.feature.chats.impl.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme

/** Every set of rows, so that the rounded corners stay on the last one. */
@PreviewTest
@Preview(name = "reaction-menu-light")
@Preview(name = "reaction-menu-dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReactionMenuScreenshot() {
    NubecitaCanvasPreviewTheme {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ReactionMenuContent(onPick = {}, onMore = {}, onReply = {}, onCopy = {}, onOpenInNewWindow = {})
            ReactionMenuContent(onPick = {}, onMore = {}, onReply = {}, onCopy = null, onOpenInNewWindow = {})
            ReactionMenuContent(onPick = {}, onMore = {}, onReply = {}, onCopy = null, onOpenInNewWindow = null)
        }
    }
}
