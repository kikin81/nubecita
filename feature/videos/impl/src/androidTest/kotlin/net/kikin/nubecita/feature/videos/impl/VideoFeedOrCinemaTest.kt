package net.kikin.nubecita.feature.videos.impl

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.PushGuard
import net.kikin.nubecita.designsystem.spatial.LocalSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.SpatialSessionEnvironment
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute
import net.kikin.nubecita.feature.videoplayer.api.VideoQueue
import net.kikin.nubecita.feature.videos.api.VideoFeed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Which of the two layouts a [VideoFeed] opens in, and what is left on the stacks. */
@RunWith(AndroidJUnit4::class)
class VideoFeedOrCinemaTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val navigator = FakeNavigator()
    private var isFullSpace by mutableStateOf(false)

    @Test
    fun outsideFullSpace_showsTheFeed() {
        val navState = show(VideoFeed(startPostUri = "at://a", authorDid = "did:plc:a"))

        composeTestRule.onNodeWithText(SCREEN).assertIsDisplayed()
        assertEquals(2, navState.backStack.size)
        assertEquals(emptyList<NavKey>(), navigator.backStack.toList())
    }

    @Test
    fun inFullSpace_opensTheCinemaInstead_withTheSameFeed() {
        isFullSpace = true
        val navState = show(VideoFeed(startPostUri = "at://a", authorDid = "did:plc:a"))

        composeTestRule.onNodeWithText(SCREEN).assertDoesNotExist()
        assertEquals(listOf<NavKey>(Home), navState.backStack.toList())
        assertEquals(listOf<NavKey>(VideoPlayerRoute("at://a", VideoQueue(authorDid = "did:plc:a"))), navigator.backStack.toList())
    }

    @Test
    fun enteringFullSpace_goesOnWithTheVideoBeingWatched() {
        val navState = show(VideoFeed(startPostUri = "at://a"), watched = "at://b")
        composeTestRule.onNodeWithText(SCREEN).assertIsDisplayed()

        isFullSpace = true
        composeTestRule.waitForIdle()

        assertEquals(listOf<NavKey>(Home), navState.backStack.toList())
        assertEquals(listOf<NavKey>(VideoPlayerRoute("at://b", VideoQueue())), navigator.backStack.toList())
    }

    @Test
    fun inFullSpace_withoutAVideo_showsTheFeedUntilThereIsOne() {
        isFullSpace = true
        show(VideoFeed())

        composeTestRule.onNodeWithText(SCREEN).assertIsDisplayed()
        assertEquals(emptyList<NavKey>(), navigator.backStack.toList())
    }

    @Test
    fun enteringFullSpace_underAnotherScreen_waitsUntilThatIsClosed() {
        val navState = show(VideoFeed(startPostUri = "at://a"), onTop = Reply)

        isFullSpace = true
        composeTestRule.waitForIdle()
        assertEquals(emptyList<NavKey>(), navigator.backStack.toList())
        assertEquals(Reply, navState.backStack.last())

        composeTestRule.runOnIdle { navState.removeLast() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(SCREEN).assertDoesNotExist()
        assertEquals(listOf<NavKey>(Home), navState.backStack.toList())
        assertEquals(listOf<NavKey>(VideoPlayerRoute("at://a", VideoQueue())), navigator.backStack.toList())
    }

    private fun show(
        route: VideoFeed,
        watched: String? = null,
        onTop: NavKey? = null,
    ): MainShellNavState {
        val navState =
            MainShellNavState(
                startRoute = Home,
                topLevelKeyState = mutableStateOf(Home),
                backStacks = mapOf(Home to NavBackStack(*listOfNotNull(Home, route, onTop).toTypedArray())),
            )
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalMainShellNavState provides navState,
                LocalAppNavigator provides navigator,
                LocalSpatialSessionEnvironment provides XrEnvironment(isSpatialUiEnabled = isFullSpace),
            ) {
                VideoFeedOrCinema(route) { onWatch ->
                    Text(SCREEN)
                    if (watched != null) LaunchedEffect(Unit) { onWatch(watched) }
                }
            }
        }
        composeTestRule.waitForIdle()
        return navState
    }

    private data class XrEnvironment(
        override val isSpatialUiEnabled: Boolean,
    ) : SpatialSessionEnvironment {
        override val isXr = true
    }

    private data object Home : NavKey

    private data object Reply : NavKey

    private class FakeNavigator : Navigator {
        override val backStack: SnapshotStateList<NavKey> = mutableStateListOf()

        override fun goTo(key: NavKey) {
            backStack += key
        }

        override fun setPushGuard(guard: PushGuard?) = Unit

        override fun goBack() = Unit

        override fun closeAndOpenInMainShell(key: NavKey) = Unit

        override fun replaceTo(key: NavKey) = Unit
    }

    private companion object {
        const val SCREEN = "The feed"
    }
}
