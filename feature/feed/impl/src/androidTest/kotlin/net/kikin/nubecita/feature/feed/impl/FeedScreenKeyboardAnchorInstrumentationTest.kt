package net.kikin.nubecita.feature.feed.impl

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.feedcache.FeedRepository
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.feed.impl.testing.FakeFeedRepository
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/**
 * With a hardware keyboard, only the feed page the pager has settled on may hold
 * the keyboard focus anchor (nubecita-96l4.1.4).
 *
 * The pager keeps a page it has left composed while that page's list holds focus.
 * When the window regains focus (entering split screen, a resize), the shell hands
 * focus back to an anchor; an anchor on the page left behind took it, the pager
 * scrolled to bring it into view, and the selection sync read that scroll as a
 * swipe, so Discover switched to Following.
 */
@HiltAndroidTest
class FeedScreenKeyboardAnchorInstrumentationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    internal lateinit var feedRepository: FeedRepository

    private lateinit var navState: MainShellNavState

    @Before
    fun setUp() {
        hiltRule.inject()
        navState =
            MainShellNavState(
                startRoute = Feed,
                topLevelKeyState = mutableStateOf(Feed),
                backStacks = mapOf<NavKey, NavBackStack<NavKey>>(Feed to NavBackStack(Feed)),
            )
        (feedRepository as FakeFeedRepository).items = FakeFeedRepository.posts(FIXTURE_SIZE)
    }

    @Test
    fun aPageThePagerHasLeft_cannotTakeTheKeyboardFocusBack() {
        val anchors = KeyboardFocusAnchors()
        var isPageActive by mutableStateOf(false)
        composeTestRule.setContent {
            NubecitaTheme {
                CompositionLocalProvider(
                    LocalMainShellNavState provides navState,
                    LocalKeyboardFocusAnchors provides anchors,
                ) {
                    FeedScreen(isPageActive = isPageActive)
                }
            }
        }
        awaitFirstPost()

        // What the shell does when the window regains focus with nothing focused.
        composeTestRule.runOnIdle { assertFalse(anchors.restore()) }
        // Not focusable at all, so not focused (it has no Focused value to read).
        composeTestRule.onNodeWithTag(FeedTestTags.LIST).assert(!isFocused())

        // Settling on the page makes its list the anchor again, and it takes the focus.
        isPageActive = true
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(FeedTestTags.LIST).assertIsFocused()
    }

    private fun awaitFirstPost() {
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) {
            composeTestRule
                .onAllNodes(hasText("scroll fixture post number 0", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    private companion object {
        const val FIXTURE_SIZE = 20
        const val WAIT_TIMEOUT_MILLIS = 5_000L
    }
}
