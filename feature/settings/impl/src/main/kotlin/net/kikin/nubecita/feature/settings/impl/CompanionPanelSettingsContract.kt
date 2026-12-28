package net.kikin.nubecita.feature.settings.impl

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.preferences.CompanionPanelSelection

/** One pinned feed the third panel can show. */
internal data class CompanionFeedOption(
    val uri: String,
    val displayName: String,
)

/** State for Settings → Third panel. [selected] is never a feed that is missing from [feeds]. */
internal data class CompanionPanelSettingsState(
    val selected: CompanionPanelSelection = CompanionPanelSelection.Off,
    val feeds: ImmutableList<CompanionFeedOption> = persistentListOf(),
) : UiState

internal sealed interface CompanionPanelSettingsEvent : UiEvent {
    data class Selected(
        val selection: CompanionPanelSelection,
    ) : CompanionPanelSettingsEvent
}

internal sealed interface CompanionPanelSettingsEffect : UiEffect {
    /** A preference write failed; the screen surfaces it as a snackbar. */
    data object ShowSaveError : CompanionPanelSettingsEffect
}
