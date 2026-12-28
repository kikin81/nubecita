package net.kikin.nubecita.core.preferences

import kotlinx.coroutines.flow.Flow

/** What the third panel of the Android XR workspace shows. */
sealed interface CompanionPanelSelection {
    data object Off : CompanionPanelSelection

    data object Notifications : CompanionPanelSelection

    /** One of the reader's pinned feeds, by the URI it is pinned under. */
    data class Feed(
        val uri: String,
    ) : CompanionPanelSelection
}

/**
 * This choice, or [CompanionPanelSelection.Off] for a feed that is not in [pinnedFeedUris]: it was
 * unpinned, or belongs to another account on this device.
 */
fun CompanionPanelSelection.ifAvailable(pinnedFeedUris: Set<String>): CompanionPanelSelection = if (this is CompanionPanelSelection.Feed && uri !in pinnedFeedUris) CompanionPanelSelection.Off else this

/**
 * The third panel of the Android XR workspace (Settings → Third panel). Off until the reader picks
 * something: two panels were preferred for long browsing, and another panel costs battery.
 *
 * Its own small preference, like [WatchFeedsPreference], so the many [UserPreferencesRepository]
 * fakes don't each grow a headset-only member.
 */
interface CompanionPanelPreference {
    val selection: Flow<CompanionPanelSelection>

    suspend fun setSelection(selection: CompanionPanelSelection)
}
