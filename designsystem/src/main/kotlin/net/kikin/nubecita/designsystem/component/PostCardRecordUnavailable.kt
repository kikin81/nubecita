package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R

/**
 * The chip shown where an embedded record cannot be.
 *
 * Every [reason] but one means a post the reader cannot see, and shares the copy
 * "Quoted post unavailable": people rarely need to know whether it was deleted,
 * blocked or detached. [EmbedUi.RecordUnavailable.Reason.UnsupportedType] is
 * different: the record is there, this version just does not know its kind, so
 * the chip says that instead of claiming that something is gone.
 *
 * Visual treatment mirrors [PostCardUnsupportedEmbed] —
 * `surfaceContainerLow` background (recessed-inset role inside a post
 * card, per the surface-role contract), `onSurfaceVariant` text — so
 * the user reads "this region is intentionally a small note, not the
 * primary post content" through the same visual cue as the
 * unsupported-embed chip. NOT error-styled.
 */
@Composable
public fun PostCardRecordUnavailable(
    reason: EmbedUi.RecordUnavailable.Reason,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(reason.copyRes()),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            modifier
                .clip(CHIP_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@StringRes
private fun EmbedUi.RecordUnavailable.Reason.copyRes(): Int =
    when (this) {
        EmbedUi.RecordUnavailable.Reason.NotFound,
        EmbedUi.RecordUnavailable.Reason.Blocked,
        EmbedUi.RecordUnavailable.Reason.Detached,
        EmbedUi.RecordUnavailable.Reason.SignedInOnly,
        EmbedUi.RecordUnavailable.Reason.Unknown,
        -> R.string.postcard_quoted_post_unavailable
        EmbedUi.RecordUnavailable.Reason.UnsupportedType -> R.string.postcard_record_unsupported
    }

private val CHIP_SHAPE = RoundedCornerShape(8.dp)

@Preview(name = "RecordUnavailable — light", showBackground = true)
@Preview(
    name = "RecordUnavailable — dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PostCardRecordUnavailablePreview() {
    NubecitaTheme {
        PostCardRecordUnavailable(reason = EmbedUi.RecordUnavailable.Reason.NotFound)
    }
}

@Preview(name = "RecordUnavailable — unknown record type", showBackground = true)
@Composable
private fun PostCardRecordUnsupportedTypePreview() {
    NubecitaTheme {
        PostCardRecordUnavailable(reason = EmbedUi.RecordUnavailable.Reason.UnsupportedType)
    }
}
