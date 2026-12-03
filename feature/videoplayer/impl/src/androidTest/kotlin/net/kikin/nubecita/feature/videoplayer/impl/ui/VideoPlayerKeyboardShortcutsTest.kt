package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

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

    @Test
    fun keys_doNothing_withoutAKeyboard() {
        setPlayer(hasKeyboard = false)
        composeTestRule.onRoot().performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(
            emptyList<VideoPlayerEvent>(),
            events.filter { it is VideoPlayerEvent.MediaKey || it == VideoPlayerEvent.KeyboardActivity },
        )
    }

    private fun setPlayer(
        hasKeyboard: Boolean,
        loadStatus: VideoPlayerLoadStatus = VideoPlayerLoadStatus.Ready,
    ) {
        val focusRequester = FocusRequester()
        composeTestRule.setContent {
            NubecitaTheme {
                VideoPlayerContent(
                    state =
                        VideoPlayerState(
                            loadStatus = loadStatus,
                            aspectRatio = 16f / 9f,
                            isPlaying = true,
                            positionMs = 5_000L,
                            durationMs = 30_000L,
                            chromeVisible = false,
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
}
