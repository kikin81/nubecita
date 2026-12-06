package net.kikin.nubecita.feature.onboarding.impl.welcome.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.component.avatarFallbackFor
import net.kikin.nubecita.feature.onboarding.impl.R
import net.kikin.nubecita.feature.onboarding.impl.welcome.WelcomeAccountUi

/** Step 3: suggested accounts, every one preselected; unchecking opts out. */
@Composable
internal fun FollowStep(
    accounts: ImmutableList<WelcomeAccountUi>,
    selectedDids: ImmutableSet<String>,
    loading: Boolean,
    enabled: Boolean,
    onToggleAccount: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StepHeader(
            title = stringResource(R.string.new_account_follow_title),
            body = stringResource(R.string.new_account_follow_body),
        )
        when {
            loading -> StepLoading()
            accounts.isEmpty() -> StepEmpty(stringResource(R.string.new_account_follow_empty))
            else ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    accounts.forEach { account ->
                        AccountRow(
                            account = account,
                            selected = account.did in selectedDids,
                            enabled = enabled,
                            onToggle = { onToggleAccount(account.did) },
                        )
                    }
                }
        }
    }
}

@Composable
private fun AccountRow(
    account: WelcomeAccountUi,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    ListItem(
        modifier = Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        leadingContent = {
            NubecitaAvatar(
                model = account.avatarUrl,
                contentDescription = null,
                size = 40.dp,
                fallback = avatarFallbackFor(account.did, account.handle, account.displayName),
            )
        },
        headlineContent = { Text(account.displayName ?: account.handle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                text = account.description?.takeIf { it.isNotBlank() } ?: "@${account.handle}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = { Checkbox(checked = selected, onCheckedChange = null, enabled = enabled) },
    )
}

@Composable
internal fun StepLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
        NubecitaWavyProgressIndicator()
    }
}

@Composable
internal fun StepEmpty(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(vertical = 16.dp),
    )
}
