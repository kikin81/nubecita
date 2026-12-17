package net.kikin.nubecita.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName

/**
 * The quiet pencil after a post's timestamp that says its author edited it.
 *
 * Sized to the bodySmall timestamp beside it and tinted `onSurfaceVariant`
 * like it, so it reads as part of the metadata rather than as an action.
 * TalkBack announces it as "Edited". Callers emit it only for an edited
 * post, so unedited cards keep their layout exactly.
 */
@Composable
internal fun EditedMarker(modifier: Modifier = Modifier) {
    NubecitaIcon(
        name = NubecitaIconName.Edit,
        contentDescription = stringResource(R.string.postcard_edited),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        opticalSize = EditedMarkerSize,
        modifier = modifier,
    )
}

private val EditedMarkerSize = 14.dp
