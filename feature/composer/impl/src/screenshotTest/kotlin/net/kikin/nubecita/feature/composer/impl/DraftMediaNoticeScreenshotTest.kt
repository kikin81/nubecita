package net.kikin.nubecita.feature.composer.impl

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.feature.composer.impl.internal.DraftMediaNotice

/**
 * Baselines for the notice a reopened draft shows when its images aren't all
 * on this device. Every state the notice can be in is stacked in one fixture,
 * on the screen canvas it sits on in the composer.
 *
 * The Spanish and Portuguese fixtures are there for the longest sentences and
 * the action under them: the text has to wrap without pushing the button out.
 */
@Composable
private fun NoticeStates() {
    NubecitaCanvasPreviewTheme {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DraftMediaNotice(media = DraftMedia.OnOtherDevice(imageCount = 1, videoCount = 0, deviceName = "Google Pixel 8"), onRemove = {})
            DraftMediaNotice(media = DraftMedia.OnOtherDevice(imageCount = 3, videoCount = 0, deviceName = "Samsung Galaxy Z Fold7"), onRemove = {})
            DraftMediaNotice(media = DraftMedia.OnOtherDevice(imageCount = 0, videoCount = 1, deviceName = "Google Pixel 8"), onRemove = {})
            DraftMediaNotice(media = DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 1, deviceName = null), onRemove = {})
            DraftMediaNotice(media = DraftMedia.OnThisDevice(imageCount = 2, missingCount = 1), onRemove = {})
            DraftMediaNotice(media = DraftMedia.OnThisDevice(imageCount = 0, missingCount = 3), onRemove = {})
            // These two render nothing; the column must not gain a gap for them.
            DraftMediaNotice(media = DraftMedia.OnThisDevice(imageCount = 3, missingCount = 0), onRemove = {})
            DraftMediaNotice(media = DraftMedia.None, onRemove = {})
        }
    }
}

@PreviewTest
@Preview(name = "draft-media-notice-light", showBackground = true, widthDp = 360, heightDp = 640)
@Preview(name = "draft-media-notice-dark", showBackground = true, widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "draft-media-notice-es", showBackground = true, widthDp = 360, heightDp = 640, locale = "b+es+419")
@Preview(name = "draft-media-notice-pt", showBackground = true, widthDp = 360, heightDp = 640, locale = "pt-rBR")
@Composable
private fun DraftMediaNoticeScreenshot() {
    NoticeStates()
}
