package net.kikin.nubecita.feature.livenow.impl

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.feature.livenow.api.LiveNow

/**
 * The live card: [LiveNowContent] wired to its ViewModel, to the device (for
 * "Watch now") and to the shell's back stack (for the two ways out).
 */
@Composable
internal fun LiveNowScreen(
    route: LiveNow,
    modifier: Modifier = Modifier,
    viewModel: LiveNowViewModel =
        hiltViewModel<LiveNowViewModel, LiveNowViewModel.Factory>(
            creationCallback = { factory -> factory.create(route) },
        ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navState = LocalMainShellNavState.current
    val context = LocalContext.current
    val opener = remember(context) { ContextStreamOpener(context) }

    LaunchedEffect(viewModel, navState) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LiveNowEffect.CloseThen -> {
                    // The card goes first, so Back from the profile or the report
                    // returns to the screen the card was over, not to the card. A
                    // guest's Report push becomes a sign-in request in the shell's
                    // push guard; nothing more is needed here.
                    navState.removeLast()
                    effect.target?.let(navState::add)
                }
            }
        }
    }

    LiveNowContent(
        state = state,
        onWatch = {
            viewModel.handleEvent(
                LiveNowEvent.WatchFinished(launchStream(state.link, Build.VERSION.SDK_INT, opener)),
            )
        },
        onOpenProfile = { viewModel.handleEvent(LiveNowEvent.OpenProfileTapped) },
        onReport = { viewModel.handleEvent(LiveNowEvent.ReportTapped) },
        modifier = modifier,
    )
}
