package net.kikin.nubecita.feature.settings.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.designsystem.component.NubecitaListGroup
import net.kikin.nubecita.designsystem.component.NubecitaListItem
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme

/**
 * Settings → Third panel: hoists [CompanionPanelSettingsViewModel] and shows a failed save as a
 * snackbar. The suppression matches [WatchSettingsScreen].
 */
@Suppress("ktlint:compose:vm-forwarding-check", "ComposeViewModelForwarding")
@Composable
internal fun CompanionPanelSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CompanionPanelSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val onEvent = remember(viewModel) { viewModel::handleEvent }
    val snackbarHostState = remember { SnackbarHostState() }
    val currentSaveError by rememberUpdatedState(stringResource(R.string.companion_panel_save_error))

    LaunchedEffect(viewModel) {
        // Each snackbar in its own child job, so replacing one doesn't cancel the collector.
        val effectScope = this
        viewModel.effects.collect { effect ->
            when (effect) {
                CompanionPanelSettingsEffect.ShowSaveError ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(currentSaveError)
                    }
            }
        }
    }

    CompanionPanelSettingsContent(
        state = state,
        onEvent = onEvent,
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )
}

/** Stateless body, so previews and screenshot tests need no Hilt graph. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompanionPanelSettingsContent(
    state: CompanionPanelSettingsState,
    onEvent: (CompanionPanelSettingsEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val options = rememberOptions(state.feeds)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.companion_panel_title), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        NubecitaIcon(
                            name = NubecitaIconName.ArrowBack,
                            contentDescription = stringResource(R.string.companion_panel_back_content_desc),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .padding(innerPadding)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.companion_panel_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            NubecitaListGroup(items = options, singleSelect = true) { option, shapes ->
                val selected = option.selection == state.selected
                NubecitaListItem(
                    shapes = shapes,
                    headlineContent = { Text(option.label) },
                    selected = selected,
                    // Every tap, the selected row's included; the ViewModel drops the no-op write.
                    onSelect = { onEvent(CompanionPanelSettingsEvent.Selected(option.selection)) },
                    leadingContent = {
                        // Display-only: the row owns the gesture and the state.
                        RadioButton(selected = selected, onClick = null)
                    },
                )
            }
        }
    }
}

private data class CompanionPanelOption(
    val selection: CompanionPanelSelection,
    val label: String,
)

@Composable
private fun rememberOptions(feeds: ImmutableList<CompanionFeedOption>): ImmutableList<CompanionPanelOption> {
    val off = stringResource(R.string.companion_panel_off)
    val notifications = stringResource(R.string.companion_panel_notifications)
    return remember(feeds, off, notifications) {
        buildList {
            add(CompanionPanelOption(CompanionPanelSelection.Off, off))
            add(CompanionPanelOption(CompanionPanelSelection.Notifications, notifications))
            feeds.forEach { add(CompanionPanelOption(CompanionPanelSelection.Feed(it.uri), it.displayName)) }
        }.toImmutableList()
    }
}

@Preview(name = "Third panel: a feed", heightDp = 700)
@Composable
private fun CompanionPanelSettingsPreview() {
    NubecitaCanvasPreviewTheme {
        CompanionPanelSettingsContent(
            state =
                CompanionPanelSettingsState(
                    selected = CompanionPanelSelection.Feed("at://discover"),
                    feeds = persistentListOf(CompanionFeedOption("at://discover", "Discover"), CompanionFeedOption("at://cats", "Cats")),
                ),
            onEvent = {},
            onBack = {},
        )
    }
}
