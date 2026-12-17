package net.kikin.nubecita.feature.feed.impl

import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.FeedAction
import net.kikin.nubecita.core.analytics.InteractFeed
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.feature.feed.api.FeedView

/**
 * Pin-state holder for [FeedViewScreen].
 *
 * Observes whether the current [feedUri] is pinned to the tab bar via
 * [PinnedFeedsRepository.observePinnedFeeds] and exposes a toggle
 * that calls [PinnedFeedsRepository.pinFeed] / [PinnedFeedsRepository.unpinFeed].
 * Analytics ([InteractFeed]) are fired on every successful toggle.
 * Failures surface as [FeedPinEffect.ShowError] for the screen to display
 * as a transient snackbar.
 *
 * Uses Hilt's assisted-injection bridge so [feedUri] flows from the
 * [FeedView] entry-provider call site into the constructor without a
 * SavedStateHandle decode step — the same pattern as [PostDetailViewModel].
 */
@HiltViewModel(assistedFactory = FeedPinViewModel.Factory::class)
internal class FeedPinViewModel
    @AssistedInject
    constructor(
        @Assisted private val feedUri: String,
        private val pinnedFeedsRepository: PinnedFeedsRepository,
        private val analytics: AnalyticsClient,
        private val sessionStateProvider: SessionStateProvider,
    ) : MviViewModel<FeedPinState, FeedPinEvent, FeedPinEffect>(FeedPinState()) {
        @AssistedFactory
        interface Factory {
            fun create(feedUri: String): FeedPinViewModel
        }

        init {
            viewModelScope.launch {
                pinnedFeedsRepository
                    .observePinnedFeeds()
                    .map { result -> result.feeds.any { it.uri == feedUri } }
                    .collect { pinned -> setState { copy(isPinned = pinned) } }
            }
        }

        override fun handleEvent(event: FeedPinEvent) {
            when (event) {
                FeedPinEvent.TogglePin -> togglePin()
            }
        }

        // Tracks the in-flight pin/unpin coroutine so rapid consecutive taps
        // are dropped. The repo is idempotent + mutex-serialized, so there is
        // no data-corruption risk — but duplicate in-flight calls would log
        // duplicate InteractFeed analytics events and issue redundant RPCs.
        private var toggleJob: Job? = null

        private fun togglePin() {
            if (toggleJob?.isActive == true) return
            // Pinning needs an account; the reader taps again once signed in.
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(FeedPinEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other))
                return
            }
            val wasPinned = uiState.value.isPinned
            toggleJob =
                viewModelScope.launch {
                    val result =
                        if (wasPinned) {
                            pinnedFeedsRepository.unpinFeed(feedUri)
                        } else {
                            pinnedFeedsRepository.pinFeed(feedUri)
                        }
                    result
                        .onSuccess {
                            analytics.log(
                                InteractFeed(
                                    action = if (wasPinned) FeedAction.Unpin else FeedAction.Pin,
                                    surface = PostSurface.FeedView,
                                ),
                            )
                        }.onFailure {
                            sendEffect(FeedPinEffect.ShowError)
                        }
                }
        }
    }

data class FeedPinState(
    val isPinned: Boolean = false,
) : UiState

sealed interface FeedPinEvent : UiEvent {
    data object TogglePin : FeedPinEvent
}

sealed interface FeedPinEffect : UiEffect {
    /** Non-sticky pin/unpin failure — surface as a transient snackbar. */
    data object ShowError : FeedPinEffect

    /**
     * A guest tapped something that needs an account. The screen hands [action] and
     * [trigger] to the sign-in launcher; nothing was written.
     */
    data class RequireSignIn(
        val action: PendingAction,
        val trigger: SignInTrigger,
    ) : FeedPinEffect
}
