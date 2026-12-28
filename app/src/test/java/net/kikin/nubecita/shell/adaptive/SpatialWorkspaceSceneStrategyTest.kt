package net.kikin.nubecita.shell.adaptive

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.SceneStrategyScope
import io.mockk.mockk
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.designsystem.adaptive.nubecitaListPane
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** Which entries the Full Space workspace puts in its two panels, and what Back leaves. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class SpatialWorkspaceSceneStrategyTest {
    @Serializable private data object FeedTab : NavKey

    @Serializable private data object ChatsTab : NavKey

    @Serializable private data object Post : NavKey

    @Serializable private data object Author : NavKey

    @Serializable private data object SettingsRoute : NavKey

    @Serializable private data object Companion : NavKey

    private val workspace = mockk<SpatialWorkspaceState>()
    private val feedPlaceholder: @Composable () -> Unit = {}
    private val feed = NavEntry<NavKey>(FeedTab, metadata = nubecitaListPane(feedPlaceholder)) {}
    private val chats = NavEntry<NavKey>(ChatsTab, metadata = nubecitaListPane {}) {}
    private val post = NavEntry<NavKey>(Post, metadata = ListDetailSceneStrategy.detailPane()) {}
    private val author = NavEntry<NavKey>(Author, metadata = ListDetailSceneStrategy.detailPane()) {}
    private val settings = NavEntry<NavKey>(SettingsRoute, metadata = adaptiveDialog()) {}

    private fun sceneFor(
        vararg entries: NavEntry<NavKey>,
        activeTab: NavKey = FeedTab,
        isSpatialUiEnabled: Boolean = true,
        companion: NavEntry<NavKey>? = null,
    ): SpatialWorkspaceScene<NavKey>? =
        with(SceneStrategyScope<NavKey>()) {
            SpatialWorkspaceSceneStrategy(isSpatialUiEnabled, workspace, companion) { activeTab }.run { calculateScene(entries.toList()) }
        } as SpatialWorkspaceScene<NavKey>?

    @Test
    fun `outside Full Space the strategy declines`() {
        assertNull(sceneFor(feed, post, isSpatialUiEnabled = false))
    }

    @Test
    fun `a list alone is shown beside its placeholder`() {
        val scene = sceneFor(feed)

        assertSame(feed, scene?.list)
        assertNull(scene?.main)
        assertSame(feedPlaceholder, scene?.placeholder)
        assertEquals(listOf(feed), scene?.entries)
    }

    @Test
    fun `an opened post is shown beside the list`() {
        val scene = sceneFor(feed, post)

        assertSame(feed, scene?.list)
        assertSame(post, scene?.main)
        assertEquals(listOf(feed, post), scene?.entries)
    }

    @Test
    fun `only the newest detail is shown`() {
        val scene = sceneFor(feed, post, author)

        assertSame(author, scene?.main)
        assertEquals(listOf(feed, author), scene?.entries)
    }

    // Declining here would drop the workspace: the main panel grows back to its Home Space
    // width, where the dialog strategy claims the route and brings the workspace back below
    // it, which shrinks the panel again.
    @Test
    fun `a route with no pane of its own takes the main panel and the list stays`() {
        val scene = sceneFor(feed, post, settings)

        assertSame(feed, scene?.list)
        assertSame(settings, scene?.main)
    }

    @Test
    fun `another tab's list and detail are not shown`() {
        val scene = sceneFor(feed, post, chats, activeTab = ChatsTab)

        assertSame(chats, scene?.list)
        assertNull(scene?.main)
    }

    @Test
    fun `with no list on the active tab the strategy declines`() {
        assertNull(sceneFor(post, author))
    }

    // NavDisplay pops as many entries as the scene leaves out of `previousEntries`, counted
    // against the whole stack, not against the active tab's part of it.
    @Test
    fun `Back leaves one level on a tab that is not the first`() {
        val scene = sceneFor(feed, post, chats, author, activeTab = ChatsTab)

        assertEquals(listOf(feed, post, chats), scene?.previousEntries)
    }

    @Test
    fun `Back from another tab's list returns to the first tab`() {
        val scene = sceneFor(feed, chats, activeTab = ChatsTab)

        assertEquals(listOf(feed), scene?.previousEntries)
    }

    // An entry the scene reports has to be on the back stack.
    @Test
    fun `the companion is shown without counting as an entry`() {
        val companion = NavEntry<NavKey>(Companion) {}
        val scene = sceneFor(feed, post, companion = companion)

        assertSame(companion, scene?.companion)
        assertEquals(listOf(feed, post), scene?.entries)
        assertEquals(sceneFor(feed, post)?.key, scene?.key)
    }

    @Test
    fun `opening a post keeps the same scene so the panels are not rebuilt`() {
        assertEquals(sceneFor(feed)?.key, sceneFor(feed, post)?.key)
        assertEquals(sceneFor(feed)?.key, sceneFor(feed, chats, activeTab = ChatsTab)?.key)
    }
}
