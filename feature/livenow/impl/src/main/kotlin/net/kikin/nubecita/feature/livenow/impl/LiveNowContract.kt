package net.kikin.nubecita.feature.livenow.impl

import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.data.models.VerifiedBadge

/**
 * What the live card shows. Everything but [watchFailed] is copied from the
 * route and never changes.
 *
 * @property canReport false when the status has no CID to report it by.
 * @property watchFailed true after "Watch now" could open nothing, until it
 *   works. Shown in the card, next to the button, instead of a snackbar: the
 *   card is a sheet over the screen, and a snackbar would show under it.
 */
internal data class LiveNowState(
    val displayName: String,
    val handle: String,
    val did: String,
    val avatarUrl: String?,
    val verifiedBadge: VerifiedBadge,
    val title: String,
    val domain: String,
    val link: String,
    val thumbUrl: String?,
    val canReport: Boolean,
    val watchFailed: Boolean = false,
) : UiState

internal sealed interface LiveNowEvent : UiEvent {
    /**
     * "Watch now" was tapped and the launch ended as [result]. The screen
     * launches, since that needs its `Context`; the ViewModel hears how it went.
     */
    data class WatchFinished(
        val result: WatchResult,
    ) : LiveNowEvent

    data object OpenProfileTapped : LiveNowEvent

    data object ReportTapped : LiveNowEvent
}

internal sealed interface LiveNowEffect : UiEffect {
    /** Close the card, then open [target] if there is one. */
    data class CloseThen(
        val target: NavKey?,
    ) : LiveNowEffect
}
