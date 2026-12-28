package net.kikin.nubecita.shell

import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import net.kikin.nubecita.feature.feed.api.CompanionFeed
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.notifications.api.CompanionNotifications
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What the third panel of the Full Space workspace shows for each choice in Settings. */
class CompanionPanelRoutesTest {
    private val following = pinned("following", FeedKind.Following, "Following")
    private val cats = pinned("at://feeds/cats", FeedKind.Generator, "Cats")
    private val art = pinned("at://lists/art", FeedKind.List, "Art")

    @Test
    fun `off shows nothing`() {
        assertNull(companionPanelRoute(CompanionPanelSelection.Off, listOf(following, cats)))
    }

    @Test
    fun `a feed is shown with its name and kind`() {
        val feeds = listOf(following, cats, art)

        assertEquals(CompanionFeed(cats.uri, "Cats", isList = false), companionPanelRoute(CompanionPanelSelection.Feed(cats.uri), feeds))
        assertEquals(CompanionFeed(art.uri, "Art", isList = true), companionPanelRoute(CompanionPanelSelection.Feed(art.uri), feeds))
    }

    @Test
    fun `a feed that is not pinned on this account shows nothing`() {
        assertNull(companionPanelRoute(CompanionPanelSelection.Feed(cats.uri), listOf(following)))
    }

    @Test
    fun `notifications are not shown twice on their own tab`() {
        assertEquals(CompanionNotifications, companionPanelRoute(CompanionPanelSelection.Notifications, emptyList()))
        assertFalse(CompanionNotifications.isShownBeside(NotificationsTab))
        assertTrue(CompanionNotifications.isShownBeside(Feed))
        assertTrue(CompanionFeed(cats.uri, "Cats", isList = false).isShownBeside(NotificationsTab))
    }

    private fun pinned(
        uri: String,
        kind: FeedKind,
        name: String,
    ) = PinnedFeedUi(id = uri, uri = uri, kind = kind, displayName = name, avatarUrl = null)
}
