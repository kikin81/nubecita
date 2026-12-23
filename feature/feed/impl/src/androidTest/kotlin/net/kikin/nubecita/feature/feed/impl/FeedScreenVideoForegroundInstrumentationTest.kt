package net.kikin.nubecita.feature.feed.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.feed.impl.testing.FakeFeedRepository
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/**
 * The resting feed video plays again when the app comes back to the
 * foreground (nubecita-m9eu).
 *
 * Going to the background pauses the shared player (its process-lifecycle
 * observer). Before the fix nothing resumed it: the bound card was still
 * bound, so the feed's bind step skipped it, and the video stayed on one
 * frame until a scroll unbound and rebound it. The feed now unbinds while
 * its screen is stopped and rebinds when it starts again.
 *
 * The test drives the screen's own lifecycle through [LocalLifecycleOwner]
 * and pauses the player by hand, the way the process observer does on a
 * real trip to the background.
 */
@HiltAndroidTest
class FeedScreenVideoForegroundInstrumentationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    internal lateinit var feedRepository: net.kikin.nubecita.core.feedcache.FeedRepository

    @Inject
    lateinit var sharedVideoPlayer: SharedVideoPlayer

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
        (feedRepository as FakeFeedRepository).items =
            FakeFeedRepository.singleVideoPostTimeline(
                postUri = VIDEO_POST_URI,
                // RFC 6761 `.invalid`: the HLS load fails at once with no
                // network traffic. The test reads the player's play intent
                // (playWhenReady), which a failed load does not change.
                playlistUrl = "https://example.invalid/test-stream.m3u8",
                posterUrl = null,
                altText = VIDEO_ALT_TEXT,
            )
    }

    @Test
    fun aPausedFeedVideo_playsAgain_whenTheScreenReturnsToTheForeground() {
        val owner = TestLifecycleOwner()
        composeTestRule.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }

        composeTestRule.setContent {
            NubecitaTheme {
                CompositionLocalProvider(
                    LocalMainShellNavState provides navState,
                    LocalLifecycleOwner provides owner,
                ) {
                    FeedScreen(onNavigateToVideoPlayer = {})
                }
            }
        }
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) { wantsToPlay() }

        // The app goes to the background: the screen stops and the shared
        // player is paused, as its process-lifecycle observer does.
        composeTestRule.runOnUiThread {
            owner.registry.currentState = Lifecycle.State.CREATED
            sharedVideoPlayer.player.value?.pause()
        }
        composeTestRule.waitForIdle()

        // Back to the foreground, with no touch.
        composeTestRule.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }

        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) { wantsToPlay() }
    }

    /**
     * A video that comes into view because the window grows, with no scroll,
     * starts playing: unfolding a foldable brings back a card the fold had
     * pushed off screen (nubecita-m9eu). The feed used to pick its video only
     * when a scroll ended, so the card stayed on its poster.
     */
    @Test
    fun aVideoBroughtIntoViewByAResize_startsPlaying() {
        val height = mutableStateOf(1.dp)
        composeTestRule.setContent {
            NubecitaTheme {
                CompositionLocalProvider(LocalMainShellNavState provides navState) {
                    Box(Modifier.fillMaxWidth().height(height.value)) {
                        FeedScreen(onNavigateToVideoPlayer = {})
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        // Give the feed time to load and settle while the video cannot be seen.
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MILLIS)
        composeTestRule.waitForIdle()
        assertFalse(wantsToPlay())

        composeTestRule.runOnUiThread { height.value = 800.dp }

        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) { wantsToPlay() }
    }

    /** ExoPlayer must be read on the main thread. */
    private fun wantsToPlay(): Boolean {
        var playing = false
        composeTestRule.runOnUiThread {
            playing = sharedVideoPlayer.player.value?.playWhenReady == true
        }
        return playing
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private companion object {
        const val WAIT_TIMEOUT_MILLIS = 5_000L
        const val SETTLE_MILLIS = 2_000L
        const val VIDEO_POST_URI = "at://did:plc:video/app.bsky.feed.post/foreground"
        const val VIDEO_ALT_TEXT = "Foreground test video"
    }
}
