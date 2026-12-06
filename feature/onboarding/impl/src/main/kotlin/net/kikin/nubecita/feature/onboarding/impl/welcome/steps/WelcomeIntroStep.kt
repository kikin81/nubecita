package net.kikin.nubecita.feature.onboarding.impl.welcome.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.feature.onboarding.impl.R

/** Step 1: greets the account and offers to follow @nubecita.app (off by default). */
@Composable
internal fun WelcomeIntroStep(
    name: String,
    nubecitaFollowed: Boolean,
    nubecitaFollowInFlight: Boolean,
    onToggleNubecitaFollow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StepHeader(
            title = stringResource(R.string.new_account_welcome_title, name),
            body = stringResource(R.string.new_account_welcome_body),
        )
        Spacer(Modifier.height(8.dp))
        ListItem(
            modifier =
                Modifier.toggleable(
                    value = nubecitaFollowed,
                    enabled = !nubecitaFollowInFlight,
                    role = Role.Switch,
                    onValueChange = { onToggleNubecitaFollow() },
                ),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            headlineContent = {
                Text(
                    stringResource(
                        if (nubecitaFollowed) R.string.new_account_following_nubecita else R.string.new_account_follow_nubecita,
                    ),
                )
            },
            supportingContent = { Text(stringResource(R.string.new_account_nubecita_supporting)) },
            trailingContent = {
                // The row owns the toggle; the switch is decoration for it.
                Switch(checked = nubecitaFollowed, onCheckedChange = null, enabled = !nubecitaFollowInFlight)
            },
        )
    }
}
