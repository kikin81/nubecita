package net.kikin.nubecita.feature.profile.impl.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.profile.impl.R
import net.kikin.nubecita.feature.profile.impl.StubbedAction
import net.kikin.nubecita.feature.profile.impl.ViewerRelationship

/**
 * Primary "Verbs" action row for the profile. Sits below the hero
 * in the normal scroll flow (NOT sticky — see
 * `openspec/changes/refactor-profile-expressive-design/design.md`
 * Decision 5).
 *
 * - Own profile: a single tonal "Edit profile" pill (Settings lives
 *   in the top bar).
 * - Other profile: a primary "Follow" / tonal "Following" pill, an
 *   optional tonal "Message" pill (when DM-reachable), and an
 *   overflow [IconButton] anchoring the moderation menu.
 *
 * Plain [Row] + pill [Button]s on purpose: M3 Expressive's
 * [androidx.compose.material3.ButtonGroup] is a segmented-selection
 * primitive and its `toggleableItem` carries selection state — these
 * are one-shot verbs, not toggles.
 */
@Composable
internal fun ProfileVerbsRow(
    ownProfile: Boolean,
    viewerRelationship: ViewerRelationship,
    canMessage: Boolean,
    isMuted: Boolean,
    onEdit: () -> Unit,
    onFollow: () -> Unit,
    onMessage: () -> Unit,
    onReport: () -> Unit,
    onMute: () -> Unit,
    onOverflowAction: (StubbedAction) -> Unit,
    modifier: Modifier = Modifier,
    /** False while the header is only from cache: Edit / Follow can't act on stale data. */
    actionsEnabled: Boolean = true,
    /** Opens this profile in another window of the app. Null where windows aren't offered. */
    onOpenInNewWindow: (() -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ownProfile) {
            FilledTonalButton(
                onClick = onEdit,
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.profile_action_edit))
            }
        } else {
            FollowVerbButton(
                viewerRelationship = viewerRelationship,
                onFollow = onFollow,
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f),
            )
            if (canMessage) {
                FilledTonalButton(
                    onClick = onMessage,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.profile_action_message))
                }
            }
            ProfileOverflowMenuButton(
                isMuted = isMuted,
                onReport = onReport,
                onMute = onMute,
                onOverflowAction = onOverflowAction,
                onOpenInNewWindow = onOpenInNewWindow,
            )
        }
    }
}

@Composable
private fun RowScope.FollowVerbButton(
    viewerRelationship: ViewerRelationship,
    onFollow: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val isFollowing = viewerRelationship is ViewerRelationship.Following
    val enabled = enabled && !viewerRelationship.isPending
    if (isFollowing) {
        FilledTonalButton(
            onClick = onFollow,
            enabled = enabled,
            modifier = modifier,
        ) {
            Text(stringResource(R.string.profile_action_following))
        }
    } else {
        Button(
            onClick = onFollow,
            enabled = enabled,
            modifier = modifier,
        ) {
            Text(stringResource(R.string.profile_action_follow))
        }
    }
}

@Composable
private fun ProfileOverflowMenuButton(
    isMuted: Boolean,
    onReport: () -> Unit,
    onMute: () -> Unit,
    onOverflowAction: (StubbedAction) -> Unit,
    onOpenInNewWindow: (() -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            NubecitaIcon(
                name = NubecitaIconName.MoreVert,
                contentDescription = stringResource(R.string.profile_action_overflow),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (onOpenInNewWindow != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.profile_action_open_in_new_window)) },
                    onClick = {
                        expanded = false
                        onOpenInNewWindow()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_action_block)) },
                onClick = {
                    expanded = false
                    onOverflowAction(StubbedAction.Block)
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isMuted) R.string.profile_action_unmute else R.string.profile_action_mute,
                        ),
                    )
                },
                onClick = {
                    expanded = false
                    onMute()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile_action_report)) },
                onClick = {
                    expanded = false
                    onReport()
                },
            )
        }
    }
}
