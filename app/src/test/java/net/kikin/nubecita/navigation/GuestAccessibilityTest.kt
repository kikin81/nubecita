package net.kikin.nubecita.navigation

import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.Main
import net.kikin.nubecita.Splash
import net.kikin.nubecita.core.common.navigation.isGuestAccessible
import net.kikin.nubecita.feature.bookmarks.api.Bookmarks
import net.kikin.nubecita.feature.chats.api.AddGroupMembers
import net.kikin.nubecita.feature.chats.api.Chat
import net.kikin.nubecita.feature.chats.api.ChatSettings
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.chats.api.GroupDetails
import net.kikin.nubecita.feature.chats.api.GroupJoinPreview
import net.kikin.nubecita.feature.chats.api.GroupJoinRequests
import net.kikin.nubecita.feature.chats.api.ManageJoinLink
import net.kikin.nubecita.feature.chats.api.NewChat
import net.kikin.nubecita.feature.chats.api.NewGroup
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.feed.api.CompanionFeed
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.feed.api.FeedView
import net.kikin.nubecita.feature.feeds.api.Feeds
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.moderation.api.Block
import net.kikin.nubecita.feature.moderation.api.BlockedAccounts
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.moderation.api.ReportSubject
import net.kikin.nubecita.feature.moderation.api.SafetyAndReporting
import net.kikin.nubecita.feature.notifications.api.CompanionNotifications
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.onboarding.api.NewAccountWelcome
import net.kikin.nubecita.feature.onboarding.api.Onboarding
import net.kikin.nubecita.feature.paywall.api.PaywallRoute
import net.kikin.nubecita.feature.paywall.api.PaywallSuccessRoute
import net.kikin.nubecita.feature.postdetail.api.PostDeepLinkKey
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.EditProfile
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.profile.api.ProfileConnections
import net.kikin.nubecita.feature.profile.api.ProfileConnectionsTab
import net.kikin.nubecita.feature.search.api.Hashtag
import net.kikin.nubecita.feature.search.api.Search
import net.kikin.nubecita.feature.settings.api.About
import net.kikin.nubecita.feature.settings.api.AboutLicenses
import net.kikin.nubecita.feature.settings.api.Appearance
import net.kikin.nubecita.feature.settings.api.CompanionPanelSettings
import net.kikin.nubecita.feature.settings.api.ContentFilters
import net.kikin.nubecita.feature.settings.api.FeedPreferences
import net.kikin.nubecita.feature.settings.api.MediaAndAnimations
import net.kikin.nubecita.feature.settings.api.Moderation
import net.kikin.nubecita.feature.settings.api.Settings
import net.kikin.nubecita.feature.settings.api.Translation
import net.kikin.nubecita.feature.settings.api.WatchSettings
import net.kikin.nubecita.feature.starterpack.api.StarterPack
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute
import net.kikin.nubecita.feature.videos.api.VideoFeed
import net.kikin.nubecita.testing.navKeyClassNamesOnClasspath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins which routes a guest may open, and fails when a route exists that this
 * table doesn't classify. Routes are private by default (a key opts in with
 * `GuestAccessible`), so a forgotten route fails closed at runtime; this test
 * makes the decision explicit for every route.
 */
class GuestAccessibilityTest {
    /** One sample instance per route → whether a guest may open it. */
    private val expected: Map<NavKey, Boolean> =
        mapOf(
            // Outer shell.
            Splash to true,
            Main() to true,
            Main(session = 2) to true,
            Login to true,
            Onboarding to true,
            // Public reading.
            Feed to true,
            FeedView(feedUri = "at://feed") to true,
            Search to true,
            Hashtag(tag = "kotlin") to true,
            PostDetailRoute(postUri = "at://x") to true,
            PostDeepLinkKey(handle = "alice.bsky.social", rkey = "3lkbabcdefghi") to true,
            Profile(handle = "alice.bsky.social") to true,
            ProfileConnections(
                actor = "did:plc:x",
                initialTab = ProfileConnectionsTab.Followers,
                title = "Alice",
                followersCount = 1,
                followsCount = 2,
            ) to true,
            StarterPack(uri = "at://did:plc:x/app.bsky.graph.starterpack/p") to true,
            MediaViewerRoute(postUri = "at://x", imageIndex = 0) to true,
            VideoPlayerRoute(postUri = "at://x") to true,
            VideoFeed() to true,
            // A live status and its stream are public; Report from the card is gated.
            LiveNow(
                did = "did:plc:x",
                handle = "alice.bsky.social",
                displayName = "Alice",
                avatarUrl = null,
                statusUri = "at://did:plc:x/app.bsky.actor.status/self",
                statusCid = null,
                link = "https://twitch.tv/alice",
                domain = "twitch.tv",
                title = "Live",
                thumbUrl = null,
            ) to true,
            // Private: the signed-in account's own things.
            Profile(handle = null) to false,
            NotificationsTab to false,
            Chats to false,
            Chat(otherUserDid = "did:plc:x") to false,
            NewChat to false,
            NewGroup to false,
            GroupDetails(convoId = "c") to false,
            AddGroupMembers(convoId = "c") to false,
            GroupJoinRequests(convoId = "c") to false,
            ManageJoinLink(convoId = "c") to false,
            GroupJoinPreview(code = "x") to false,
            ChatSettings to false,
            ComposerRoute() to false,
            EditProfile() to false,
            Bookmarks to false,
            Feeds to false,
            Settings to false,
            Appearance to false,
            ContentFilters to false,
            FeedPreferences to false,
            MediaAndAnimations to false,
            Moderation to false,
            Translation to false,
            WatchSettings to false,
            CompanionPanelSettings to false,
            // Beside the workspace, whose choice is the account's.
            CompanionNotifications to false,
            CompanionFeed(feedUri = "at://feed", displayName = "Cats", isList = false) to false,
            About to false,
            AboutLicenses to false,
            BlockedAccounts to false,
            SafetyAndReporting to false,
            Block(did = "did:plc:x", handle = "alice.bsky.social") to false,
            Report(subject = ReportSubject.Account(did = "did:plc:x")) to false,
            PaywallRoute() to false,
            PaywallSuccessRoute to false,
            NewAccountWelcome to false,
        )

    @Test
    fun everyRoute_hasItsExpectedGuestAccess() {
        expected.forEach { (route, guest) ->
            assertEquals(guest, route.isGuestAccessible, "guest access for $route")
        }
    }

    @Test
    fun everyNavKeyOnTheClasspath_isClassified() {
        val routes = navKeyClassNamesOnClasspath()
        // Guard against a vacuous pass: a scan that found nothing would "cover" everything.
        assertTrue(Feed::class.java.name in routes && Main::class.java.name in routes) {
            "classpath scan found no feature or :app routes — the scan itself is broken: $routes"
        }

        val classified = expected.keys.map { it::class.java.name }.toSet()
        val unclassified = routes - classified
        assertTrue(unclassified.isEmpty()) {
            "Route(s) not classified for guests: $unclassified. Decide whether a signed-out reader " +
                "may open each (implement GuestAccessible, or leave it private) and add it to `expected` here."
        }
    }
}
