package net.kikin.nubecita.feature.composer.impl.internal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.feature.composer.impl.R
import net.kikin.nubecita.feature.composer.impl.state.EditLoadStatus

/** Why an edit can't happen, in the user's terms. */
@StringRes
internal fun editBlockedMessage(reason: EditBlockReason): Int =
    when (reason) {
        EditBlockReason.WindowClosed -> R.string.composer_edit_window_closed
        EditBlockReason.AlreadyEdited -> R.string.composer_edit_already_edited
        EditBlockReason.AccountTooNew -> R.string.composer_edit_account_too_new
        EditBlockReason.NotFound, EditBlockReason.NotOwnPost -> R.string.composer_edit_unavailable
    }

/**
 * Edit mode's line under the text field: a spinner while the post loads,
 * what an edit leaves alone once it has, or why this post can't be edited.
 * Renders nothing outside edit mode.
 */
@Composable
internal fun ComposerEditNotice(
    status: EditLoadStatus?,
    modifier: Modifier = Modifier,
) {
    when (status) {
        null -> Unit
        EditLoadStatus.Loading -> {
            // Labelled so TalkBack says what is loading, as the composer's saving line does.
            val loadingLabel = stringResource(R.string.composer_edit_loading)
            Box(modifier = modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                NubecitaWavyProgressIndicator(modifier = Modifier.semantics { contentDescription = loadingLabel })
            }
        }
        is EditLoadStatus.Ready ->
            if (status.post.hasEmbed) {
                Text(
                    text = stringResource(R.string.composer_edit_media_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = modifier,
                )
            }
        is EditLoadStatus.Unavailable ->
            Text(
                text = stringResource(editBlockedMessage(status.reason)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = modifier,
            )
    }
}
