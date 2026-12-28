package net.kikin.nubecita.feature.settings.impl

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.preferences.CompanionPanelPreference
import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.core.preferences.ifAvailable
import net.kikin.nubecita.data.models.FeedKind
import timber.log.Timber
import javax.inject.Inject

/**
 * Backs Settings → Third panel: off, notifications, or one of the pinned feeds. Following is left
 * out, being what the Feed tab opens with. The selection is a pure projection of the stored
 * preference, never local optimistic state.
 */
@HiltViewModel
internal class CompanionPanelSettingsViewModel
    @Inject
    constructor(
        pinnedFeedsRepository: PinnedFeedsRepository,
        private val preference: CompanionPanelPreference,
    ) : MviViewModel<CompanionPanelSettingsState, CompanionPanelSettingsEvent, CompanionPanelSettingsEffect>(CompanionPanelSettingsState()) {
        init {
            combine(pinnedFeedsRepository.observePinnedFeeds(), preference.selection) { pinned, stored ->
                val feeds =
                    pinned.feeds
                        .filter { it.kind != FeedKind.Following }
                        .map { CompanionFeedOption(uri = it.uri, displayName = it.displayName) }
                CompanionPanelSettingsState(
                    selected = stored.ifAvailable(feeds.mapTo(mutableSetOf()) { it.uri }),
                    feeds = feeds.toImmutableList(),
                )
            }.onEach { state -> setState { state } }
                .launchIn(viewModelScope)
        }

        override fun handleEvent(event: CompanionPanelSettingsEvent) {
            when (event) {
                is CompanionPanelSettingsEvent.Selected -> select(event.selection)
            }
        }

        private fun select(selection: CompanionPanelSelection) {
            // The rows report every tap, the selected one's included.
            if (selection == uiState.value.selected) return
            viewModelScope.launch {
                try {
                    preference.setSelection(selection)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "Failed to persist the third-panel choice")
                    sendEffect(CompanionPanelSettingsEffect.ShowSaveError)
                }
            }
        }
    }
