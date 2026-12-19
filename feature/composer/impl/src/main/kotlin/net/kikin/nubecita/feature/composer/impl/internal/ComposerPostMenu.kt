package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.composer.impl.R

/**
 * The ⋮ menu on a thread's active post: Move up, Move down, Delete post.
 * Moving is off at the ends of the thread (the ViewModel refuses it there too).
 *
 * Deleting goes through the ViewModel, which asks first when the post holds
 * anything.
 */
@Composable
internal fun ComposerPostMenu(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    enabled: Boolean,
    onMove: (up: Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Closed, not just hidden, while disabled: otherwise it would pop open again
    // by itself when a submit that failed ends.
    LaunchedEffect(enabled) {
        if (!enabled) expanded = false
    }
    Box(modifier = modifier) {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            NubecitaIcon(
                name = NubecitaIconName.MoreVert,
                contentDescription = stringResource(R.string.composer_post_menu_action),
            )
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            ComposerPostMenuItems(
                canMoveUp = canMoveUp,
                canMoveDown = canMoveDown,
                onMove = { up ->
                    expanded = false
                    onMove(up)
                },
                onDelete = {
                    expanded = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * The menu's items. Split out so a screenshot fixture can draw the open menu:
 * Layoutlib can't host the [DropdownMenu]'s popup.
 */
@Composable
internal fun ComposerPostMenuItems(
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (up: Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.composer_post_move_up)) },
            onClick = { onMove(true) },
            enabled = canMoveUp,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.composer_post_move_down)) },
            onClick = { onMove(false) },
            enabled = canMoveDown,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.composer_post_delete)) },
            onClick = onDelete,
        )
    }
}
