package net.kikin.nubecita.feature.onboarding.impl.welcome.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.feature.onboarding.impl.R
import net.kikin.nubecita.feature.onboarding.impl.welcome.WelcomeFeedUi

/** Step 4: suggested feeds; each pin is written as soon as it is tapped. */
@Composable
internal fun FeedsStep(
    feeds: ImmutableList<WelcomeFeedUi>,
    pinnedUris: ImmutableSet<String>,
    loading: Boolean,
    onToggleFeed: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StepHeader(
            title = stringResource(R.string.new_account_feeds_title),
            body = stringResource(R.string.new_account_feeds_body),
        )
        when {
            loading -> StepLoading()
            feeds.isEmpty() -> StepEmpty(stringResource(R.string.new_account_feeds_empty))
            else ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    feeds.forEach { feed ->
                        FeedRow(feed = feed, pinned = feed.uri in pinnedUris, onToggle = { onToggleFeed(feed.uri) })
                    }
                }
        }
    }
}

@Composable
private fun FeedRow(
    feed: WelcomeFeedUi,
    pinned: Boolean,
    onToggle: () -> Unit,
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        leadingContent = {
            NubecitaAvatar(
                model = feed.avatarUrl,
                contentDescription = null,
                size = 40.dp,
            )
        },
        headlineContent = { Text(feed.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                text = feed.description?.takeIf { it.isNotBlank() } ?: "@${feed.creatorHandle}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            if (pinned) {
                FilledTonalButton(onClick = onToggle) { Text(stringResource(R.string.new_account_feed_pinned)) }
            } else {
                OutlinedButton(onClick = onToggle) { Text(stringResource(R.string.new_account_feed_pin)) }
            }
        },
    )
}
