package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.feature.composer.impl.R

/**
 * Says where a reopened draft's images are when they can't be shown here:
 * saved on another device (with a way to give them up), or saved on this one
 * and since gone. Renders nothing when every image is here.
 *
 * The action sits on its own line under the text: beside it, the longer
 * Spanish and Portuguese sentences leave it no room.
 */
@Composable
internal fun DraftMediaNotice(
    media: DraftMedia,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines: List<String>
    val removeLabel: String?
    when (media) {
        DraftMedia.None -> return
        is DraftMedia.OnThisDevice -> {
            if (media.missingCount == 0) return
            lines = listOf(pluralStringResource(R.plurals.composer_draft_media_gone, media.missingCount, media.missingCount))
            // Nothing to decide: the missing images simply aren't saved again.
            removeLabel = null
        }
        is DraftMedia.OnOtherDevice -> {
            val device = media.deviceName ?: stringResource(R.string.composer_drafts_meta_other_device)
            lines =
                buildList {
                    if (media.imageCount > 0) {
                        add(pluralStringResource(R.plurals.composer_draft_media_elsewhere, media.imageCount, media.imageCount, device))
                    }
                    if (media.videoCount > 0) add(stringResource(R.string.composer_draft_video_elsewhere, device))
                }
            val total = media.imageCount + media.videoCount
            removeLabel =
                stringResource(
                    if (total == 1) R.string.composer_draft_media_remove_one else R.string.composer_draft_media_remove_many,
                )
        }
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = if (removeLabel == null) 12.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            if (removeLabel != null) {
                TextButton(onClick = onRemove, modifier = Modifier.align(Alignment.End)) {
                    Text(text = removeLabel)
                }
            }
        }
    }
}
