package net.kikin.nubecita.feature.onboarding.impl.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.suggestions.InterestTags
import net.kikin.nubecita.designsystem.component.NubecitaPrimaryButton
import net.kikin.nubecita.designsystem.sizing
import net.kikin.nubecita.feature.onboarding.impl.R
import net.kikin.nubecita.feature.onboarding.impl.welcome.steps.FeedsStep
import net.kikin.nubecita.feature.onboarding.impl.welcome.steps.FollowStep
import net.kikin.nubecita.feature.onboarding.impl.welcome.steps.InterestsStep
import net.kikin.nubecita.feature.onboarding.impl.welcome.steps.WelcomeIntroStep

/** The new-account welcome, wired to its ViewModel. [onClose] leaves the flow. */
@Composable
internal fun NewAccountWelcomeScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NewAccountWelcomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources by rememberUpdatedState(LocalResources.current)
    val currentOnClose by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                NewAccountWelcomeEffect.Close -> currentOnClose()
                // Shown in a child coroutine: showSnackbar suspends until dismissed,
                // and a Close arriving meanwhile must not wait behind it.
                is NewAccountWelcomeEffect.ShowFollowPartialFailure -> {
                    val message =
                        resources.getQuantityString(R.plurals.new_account_follow_partial_failure, effect.failed, effect.failed)
                    launch { snackbarHostState.showSnackbar(message) }
                }
                NewAccountWelcomeEffect.ShowError -> {
                    val message = resources.getString(R.string.new_account_error)
                    launch { snackbarHostState.showSnackbar(message) }
                }
            }
        }
    }
    NewAccountWelcomeContent(
        state = state,
        onEvent = viewModel::handleEvent,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )
}

/** Stateless body of the welcome: the current step plus Skip and the step's primary action. */
@Composable
internal fun NewAccountWelcomeContent(
    state: NewAccountWelcomeState,
    onEvent: (NewAccountWelcomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = { WelcomeActions(state = state, onEvent = onEvent) },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(
                targetState = state.step,
                transitionSpec = { fadeIn(fadeSpec) togetherWith fadeOut(fadeSpec) },
                label = "welcomeStep",
                modifier = Modifier.widthIn(max = MaterialTheme.sizing.readableWidth).fillMaxWidth(),
            ) { step ->
                val stepModifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 24.dp)
                when (step) {
                    WelcomeStep.Welcome ->
                        WelcomeIntroStep(
                            name = state.displayName ?: "@${state.handle}",
                            nubecitaFollowed = state.nubecitaFollowed,
                            nubecitaFollowInFlight = state.nubecitaFollowInFlight,
                            onToggleNubecitaFollow = { onEvent(NewAccountWelcomeEvent.ToggleNubecitaFollow) },
                            modifier = stepModifier,
                        )
                    WelcomeStep.Interests ->
                        InterestsStep(
                            tags = InterestTags.ALL,
                            selectedTags = state.selectedTags,
                            onToggleTag = { onEvent(NewAccountWelcomeEvent.ToggleTag(it)) },
                            modifier = stepModifier,
                        )
                    WelcomeStep.Follow ->
                        FollowStep(
                            accounts = state.accounts,
                            selectedDids = state.selectedAccountDids,
                            loading = state.accountsLoading,
                            enabled = !state.followInFlight,
                            onToggleAccount = { onEvent(NewAccountWelcomeEvent.ToggleAccount(it)) },
                            modifier = stepModifier,
                        )
                    WelcomeStep.Feeds ->
                        FeedsStep(
                            feeds = state.feeds,
                            pinnedUris = state.pinnedFeedUris,
                            loading = state.feedsLoading,
                            onToggleFeed = { onEvent(NewAccountWelcomeEvent.ToggleFeed(it)) },
                            modifier = stepModifier,
                        )
                }
            }
        }
    }
}

@Composable
private fun WelcomeActions(
    state: NewAccountWelcomeState,
    onEvent: (NewAccountWelcomeEvent) -> Unit,
) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizing.readableWidth)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Feeds ends the flow with Done, so Skip would close it the same way.
            if (state.step != WelcomeStep.Feeds) {
                TextButton(onClick = { onEvent(NewAccountWelcomeEvent.Skip) }, enabled = !state.followInFlight) {
                    Text(stringResource(R.string.new_account_skip))
                }
            }
            when (state.step) {
                WelcomeStep.Welcome, WelcomeStep.Interests ->
                    NubecitaPrimaryButton(
                        onClick = { onEvent(NewAccountWelcomeEvent.Next) },
                        text = stringResource(R.string.new_account_next),
                    )
                WelcomeStep.Follow -> {
                    val selected = state.accounts.count { it.did in state.selectedAccountDids }
                    NubecitaPrimaryButton(
                        onClick = { onEvent(NewAccountWelcomeEvent.FollowSelected) },
                        text =
                            if (selected > 0) {
                                pluralStringResource(R.plurals.new_account_follow_selected, selected, selected)
                            } else {
                                stringResource(R.string.new_account_follow_continue)
                            },
                        enabled = !state.accountsLoading,
                        isLoading = state.followInFlight,
                    )
                }
                WelcomeStep.Feeds ->
                    NubecitaPrimaryButton(
                        onClick = { onEvent(NewAccountWelcomeEvent.Done) },
                        text = stringResource(R.string.new_account_done),
                    )
            }
        }
    }
}
