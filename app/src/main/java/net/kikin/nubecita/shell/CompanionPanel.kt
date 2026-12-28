package net.kikin.nubecita.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import kotlinx.coroutines.flow.combine
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.preferences.CompanionPanelPreference
import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import net.kikin.nubecita.feature.feed.api.CompanionFeed
import net.kikin.nubecita.feature.notifications.api.CompanionNotifications
import net.kikin.nubecita.feature.notifications.api.NotificationsTab

/**
 * The third panel of the Full Space workspace, or `null` when there is none: it is off, the feed it
 * shows is no longer pinned, or [isAvailable] is false.
 *
 * It has no back stack, but the same decorators as the entries that are on one: its ViewModel and
 * scroll position survive a trip to the media viewer, and are cleared when the panel is turned off.
 * They also survive the tab it is hidden beside, see [isShownBeside].
 */
@Composable
internal fun rememberCompanionPanel(
    isAvailable: Boolean,
    activeTabKey: NavKey,
    preference: CompanionPanelPreference,
    pinnedFeedsRepository: PinnedFeedsRepository,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
): NavEntry<NavKey>? {
    if (!isAvailable) return null
    val routes =
        remember(preference, pinnedFeedsRepository) {
            combine(preference.selection, pinnedFeedsRepository.observePinnedFeeds()) { selection, pinned ->
                companionPanelRoute(selection, pinned.feeds)
            }
        }
    val route by routes.collectAsStateWithLifecycle(initialValue = null)
    val undecorated = remember(route, entryProvider) { listOfNotNull(route?.let(entryProvider)) }
    val entries =
        rememberDecoratedNavEntries(
            entries = undecorated,
            entryDecorators =
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
        )
    return entries.firstOrNull()?.takeIf { route?.isShownBeside(activeTabKey) == true }
}

/** What to show for [selection], or `null` for nothing. */
internal fun companionPanelRoute(
    selection: CompanionPanelSelection,
    pinnedFeeds: List<PinnedFeedUi>,
): NavKey? =
    when (selection) {
        CompanionPanelSelection.Off -> null
        CompanionPanelSelection.Notifications -> CompanionNotifications
        is CompanionPanelSelection.Feed ->
            pinnedFeeds.firstOrNull { it.uri == selection.uri }?.let {
                CompanionFeed(feedUri = it.uri, displayName = it.displayName, isList = it.kind == FeedKind.List)
            }
    }

/** False beside the tab that shows the same thing. */
internal fun NavKey.isShownBeside(tab: NavKey): Boolean = !(this == CompanionNotifications && tab == NotificationsTab)
