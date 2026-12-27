package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.designsystem.NubecitaTheme

/**
 * Screenshot baselines for [PostCardRecordUnavailable]: the copy shared by every
 * [EmbedUi.RecordUnavailable.Reason] that means a post the reader cannot see, and
 * the copy of the one that does not.
 */

@PreviewTest
@Preview(name = "light", showBackground = true)
@Preview(name = "dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardRecordUnavailableScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        PostCardRecordUnavailable(reason = EmbedUi.RecordUnavailable.Reason.NotFound)
    }
}

@PreviewTest
@Preview(name = "unsupported-type-light", showBackground = true)
@Preview(name = "unsupported-type-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostCardRecordUnsupportedTypeScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        PostCardRecordUnavailable(reason = EmbedUi.RecordUnavailable.Reason.UnsupportedType)
    }
}
