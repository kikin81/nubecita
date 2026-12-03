package net.kikin.nubecita.core.common.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MediaKeysTest {
    private fun press(
        key: Key,
        isRepeat: Boolean = false,
        isModifierPressed: Boolean = false,
    ): MediaKeyAction? = mediaKeyAction(key, KeyEventType.KeyDown, isRepeat, isModifierPressed)

    @Test
    fun spaceKAndMediaPlayPause_togglePlayback() {
        assertEquals(MediaKeyAction.TogglePlayPause, press(Key.Spacebar))
        assertEquals(MediaKeyAction.TogglePlayPause, press(Key.K))
        assertEquals(MediaKeyAction.TogglePlayPause, press(Key.MediaPlayPause))
    }

    @Test
    fun mediaPlay_plays() {
        assertEquals(MediaKeyAction.Play, press(Key.MediaPlay))
    }

    @Test
    fun mediaPauseAndMediaStop_pause() {
        assertEquals(MediaKeyAction.Pause, press(Key.MediaPause))
        assertEquals(MediaKeyAction.Pause, press(Key.MediaStop))
    }

    @Test
    fun leftJAndMediaRewind_seekBack() {
        assertEquals(MediaKeyAction.SeekBack, press(Key.DirectionLeft))
        assertEquals(MediaKeyAction.SeekBack, press(Key.J))
        assertEquals(MediaKeyAction.SeekBack, press(Key.MediaRewind))
    }

    @Test
    fun rightLAndMediaFastForward_seekForward() {
        assertEquals(MediaKeyAction.SeekForward, press(Key.DirectionRight))
        assertEquals(MediaKeyAction.SeekForward, press(Key.L))
        assertEquals(MediaKeyAction.SeekForward, press(Key.MediaFastForward))
    }

    @Test
    fun m_togglesMute() {
        assertEquals(MediaKeyAction.ToggleMute, press(Key.M))
    }

    @Test
    fun keyUp_isIgnored() {
        assertNull(mediaKeyAction(Key.Spacebar, KeyEventType.KeyUp, isRepeat = false, isModifierPressed = false))
        assertNull(mediaKeyAction(Key.MediaPlayPause, KeyEventType.KeyUp, isRepeat = false, isModifierPressed = false))
        assertNull(mediaKeyAction(Key.DirectionLeft, KeyEventType.KeyUp, isRepeat = false, isModifierPressed = false))
    }

    @Test
    fun heldToggleKeys_actOnce() {
        // Auto-repeat would flip playback or mute about 30 times a second.
        assertNull(press(Key.Spacebar, isRepeat = true))
        assertNull(press(Key.K, isRepeat = true))
        assertNull(press(Key.MediaPlayPause, isRepeat = true))
        assertNull(press(Key.MediaPlay, isRepeat = true))
        assertNull(press(Key.MediaPause, isRepeat = true))
        assertNull(press(Key.M, isRepeat = true))
    }

    @Test
    fun heldSeekKeys_keepSeeking() {
        assertEquals(MediaKeyAction.SeekBack, press(Key.DirectionLeft, isRepeat = true))
        assertEquals(MediaKeyAction.SeekForward, press(Key.L, isRepeat = true))
        assertEquals(MediaKeyAction.SeekForward, press(Key.MediaFastForward, isRepeat = true))
    }

    @Test
    fun keyboardKeysWithAModifier_areLeftAlone() {
        // Ctrl+K, Shift+Left (text selection), Alt+Left and the like belong to
        // the system and to other shortcuts.
        assertNull(press(Key.Spacebar, isModifierPressed = true))
        assertNull(press(Key.K, isModifierPressed = true))
        assertNull(press(Key.J, isModifierPressed = true))
        assertNull(press(Key.DirectionLeft, isModifierPressed = true))
        assertNull(press(Key.DirectionRight, isModifierPressed = true))
        assertNull(press(Key.M, isModifierPressed = true))
    }

    @Test
    fun dedicatedMediaKeys_workWithAModifierHeld() {
        assertEquals(MediaKeyAction.TogglePlayPause, press(Key.MediaPlayPause, isModifierPressed = true))
        assertEquals(MediaKeyAction.SeekBack, press(Key.MediaRewind, isModifierPressed = true))
    }

    @Test
    fun onlyTheMediaKeys_areDedicatedMediaKeys() {
        listOf(Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause, Key.MediaStop, Key.MediaRewind, Key.MediaFastForward)
            .forEach { assertTrue(isDedicatedMediaKey(it), "$it") }
        listOf(Key.Spacebar, Key.K, Key.J, Key.L, Key.M, Key.DirectionLeft, Key.Enter)
            .forEach { assertFalse(isDedicatedMediaKey(it), "$it") }
    }

    @Test
    fun otherKeys_areIgnored() {
        assertNull(press(Key.Enter))
        assertNull(press(Key.Tab))
        assertNull(press(Key.Escape))
        assertNull(press(Key.DirectionUp))
        assertNull(press(Key.DirectionDown))
        assertNull(press(Key.A))
    }
}
