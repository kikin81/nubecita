package net.kikin.nubecita.designsystem.spatial

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.xr.compose.platform.LocalSession
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName

/**
 * Moves the app between Home Space and Full Space on Android XR. It changes the space only:
 * the room stays as it is, unlike [TheaterMode], which also darkens it. A Theater Mode started
 * after this put the app in Full Space leaves it there.
 */
@Composable
internal fun FullSpaceButton(
    isFullSpace: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier.size(SpatialMinimumTargetSize)) {
        NubecitaIcon(
            name = if (isFullSpace) NubecitaIconName.CloseFullscreen else NubecitaIconName.OpenInFull,
            contentDescription =
                stringResource(
                    if (isFullSpace) R.string.full_space_exit else R.string.full_space_enter,
                ),
        )
    }
}

/** Switches to the other space, or null when there is no XR session (phones, previews). */
@Composable
internal fun rememberFullSpaceToggle(isFullSpace: Boolean): (() -> Unit)? {
    val session = LocalSession.current ?: return null
    return remember(session, isFullSpace) {
        { SessionSpaceControls(session).switchSpace(isFullSpace) }
    }
}

/** Requests the space the app is not in. */
internal fun XrSpaceControls.switchSpace(isFullSpace: Boolean) {
    if (isFullSpace) requestHomeSpace() else requestFullSpace()
}
