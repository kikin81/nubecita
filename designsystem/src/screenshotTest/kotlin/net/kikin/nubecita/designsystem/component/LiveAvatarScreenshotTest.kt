package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewWrapper
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaComponentPreview

/**
 * The live mark on the avatar primitive. The fallback discs stand in for
 * pictures; hue 2 is a red one, the hard case for a red shape, where the gap
 * is what keeps picture and burst apart.
 */
@PreviewTest
@Preview(name = "live-light", showBackground = true)
@Preview(name = "live-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun LiveAvatarScreenshot() {
    // The component wrapper paints `surfaceContainer`, so that is the gap colour here.
    val gap = MaterialTheme.colorScheme.surfaceContainer
    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        NubecitaAvatar(model = null, contentDescription = null, fallback = AvatarFallback(hue = 47, initial = 'M'), live = true, liveGapColor = gap)
        NubecitaAvatar(model = null, contentDescription = null, fallback = AvatarFallback(hue = 2, initial = 'R'), live = true, liveGapColor = gap)
        NubecitaAvatar(model = null, contentDescription = null, live = true, liveGapColor = gap)
        NubecitaAvatar(model = null, contentDescription = null, fallback = AvatarFallback(hue = 207, initial = 'N'))
    }
}

/** A live row and a plain one: the picture and the text start in the same place. */
@PreviewTest
@Preview(name = "live-alignment-light", showBackground = true)
@Preview(name = "live-alignment-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun LiveAvatarAlignmentScreenshot() {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        listOf(false, true, false).forEach { live ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                NubecitaAvatar(
                    model = null,
                    contentDescription = null,
                    fallback = AvatarFallback(hue = 47, initial = 'M'),
                    live = live,
                    liveGapColor = MaterialTheme.colorScheme.surfaceContainer,
                )
                Text(text = if (live) "Live row" else "Plain row", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** On the screen canvas, where post lists are drawn: the default gap colour. */
@PreviewTest
@Preview(name = "live-on-surface-light", showBackground = true)
@Preview(name = "live-on-surface-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@PreviewWrapper(NubecitaComponentPreview::class)
@Composable
private fun LiveAvatarOnSurfaceScreenshot() {
    Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
        NubecitaAvatar(
            model = null,
            contentDescription = null,
            size = 96.dp,
            fallback = AvatarFallback(hue = 47, initial = 'M'),
            initialTextStyle = MaterialTheme.typography.headlineLarge,
            live = true,
        )
    }
}
