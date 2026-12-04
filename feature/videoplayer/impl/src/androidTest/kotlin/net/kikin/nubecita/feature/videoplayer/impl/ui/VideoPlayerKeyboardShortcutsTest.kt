package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.core.common.input.MediaKeyAction
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.videoplayer.impl.R
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerError
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * Hardware keyboard keys on the fullscreen player (nubecita-h6kf.5, nubecita-3aa1.10): with
 * the video focused, the playback keys (Space / K, J / L, the arrows, M, the media keys) reach
 * the view model as MediaKey events (not the root clickable's chrome toggle), and any key press
 * counts as activity that shows the controls. Without a keyboard none of it is set up.
 */
@OptIn(ExperimentalTestApi::class)
class VideoPlayerKeyboardShortcutsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<VideoPlayerEvent>()
    private var ringColor = Color.Unspecified

    // A hardware key press takes a real device out of touch mode; the test activity starts in
    // it. setInTouchMode is device-wide, so put it back afterwards.
    @Before
    fun leaveTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @After
    fun restoreTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @Test
    fun keys_drivePlayback_whenAKeyboardIsAttached() {
        setPlayer(hasKeyboard = true)
        composeTestRule.onRoot().performKeyInput {
            pressKey(Key.Spacebar)
            pressKey(Key.K)
            pressKey(Key.DirectionLeft)
            pressKey(Key.J)
            pressKey(Key.DirectionRight)
            pressKey(Key.L)
            pressKey(Key.M)
            pressKey(Key.MediaPlayPause)
            pressKey(Key.MediaPlay)
            pressKey(Key.MediaPause)
            pressKey(Key.MediaStop)
            pressKey(Key.MediaRewind)
            pressKey(Key.MediaFastForward)
        }
        assertEquals(
            listOf(
                MediaKeyAction.TogglePlayPause,
                MediaKeyAction.TogglePlayPause,
                MediaKeyAction.SeekBack,
                MediaKeyAction.SeekBack,
                MediaKeyAction.SeekForward,
                MediaKeyAction.SeekForward,
                MediaKeyAction.ToggleMute,
                MediaKeyAction.TogglePlayPause,
                MediaKeyAction.Play,
                MediaKeyAction.Pause,
                MediaKeyAction.Pause,
                MediaKeyAction.SeekBack,
                MediaKeyAction.SeekForward,
            ),
            events.filterIsInstance<VideoPlayerEvent.MediaKey>().map { it.action },
        )
        // Each press is also the keyboard's tap on the hidden controls.
        assertEquals(13, events.count { it == VideoPlayerEvent.KeyboardActivity })
    }

    @Test
    fun tab_reachesRetry_inTheErrorState() {
        setPlayer(hasKeyboard = true, loadStatus = VideoPlayerLoadStatus.Error(VideoPlayerError.Network))
        val retry = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.video_player_error_retry)
        composeTestRule.onRoot().performKeyInput { pressKey(Key.Tab) }
        composeTestRule.onNodeWithText(retry).assertIsFocused()

        composeTestRule.onRoot().performKeyInput { pressKey(Key.Enter) }
        assertTrue(VideoPlayerEvent.RetryClicked in events)
    }

    /**
     * The centre play / pause draws its keyboard focus ring once Tab reaches it (close, skip
     * back, play / pause). The ring is the button's outer 2dp, so the pixel 1dp below its top
     * edge, at its horizontal centre, turns from the primary fill to the ring colour.
     */
    @Test
    fun tab_toPlayPause_drawsTheRing() {
        setPlayer(hasKeyboard = true, chromeVisible = true)
        val pause = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.video_player_pause_content_description)
        assertFalse("no ring before the button is focused", playPauseRingPixelMatches(pause))

        composeTestRule.onRoot().performKeyInput {
            pressKey(Key.Tab)
            pressKey(Key.Tab)
            pressKey(Key.Tab)
        }
        composeTestRule.onNodeWithContentDescription(pause).assertIsFocused()
        assertTrue("keyboard focus must draw the ring on play / pause", playPauseRingPixelMatches(pause))
    }

    @Test
    fun keys_doNothing_withoutAKeyboard() {
        setPlayer(hasKeyboard = false)
        composeTestRule.onRoot().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(
            emptyList<VideoPlayerEvent>(),
            events.filter { it is VideoPlayerEvent.MediaKey || it == VideoPlayerEvent.KeyboardActivity },
        )
    }

    private fun playPauseRingPixelMatches(label: String): Boolean {
        val button = composeTestRule.onNodeWithContentDescription(label).getUnclippedBoundsInRoot()
        val (x, y) =
            with(composeTestRule.density) {
                ((button.left + button.right) / 2).roundToPx() to (button.top + 1.dp).roundToPx()
            }
        val pixel = composeTestRule.onRoot().captureToImage().toPixelMap()[x, y]
        return abs(pixel.red - ringColor.red) < RING_TOLERANCE &&
            abs(pixel.green - ringColor.green) < RING_TOLERANCE &&
            abs(pixel.blue - ringColor.blue) < RING_TOLERANCE
    }

    private fun setPlayer(
        hasKeyboard: Boolean,
        loadStatus: VideoPlayerLoadStatus = VideoPlayerLoadStatus.Ready,
        chromeVisible: Boolean = false,
    ) {
        val focusRequester = FocusRequester()
        composeTestRule.setContent {
            NubecitaTheme {
                ringColor = MaterialTheme.colorScheme.onPrimary
                VideoPlayerContent(
                    state =
                        VideoPlayerState(
                            loadStatus = loadStatus,
                            aspectRatio = 16f / 9f,
                            isPlaying = true,
                            positionMs = 5_000L,
                            durationMs = 30_000L,
                            chromeVisible = chromeVisible,
                        ),
                    player = null,
                    onEvent = { events += it },
                    keyboardFocusRequester = if (hasKeyboard) focusRequester else null,
                )
            }
        }
        // The screen takes this focus once it has entered; here the content stands alone.
        if (hasKeyboard) composeTestRule.runOnIdle { focusRequester.requestFocus() }
        composeTestRule.waitForIdle()
    }

    private companion object {
        const val RING_TOLERANCE = 0.08f
    }
}
