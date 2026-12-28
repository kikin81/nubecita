package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent.NextVideoClicked
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent.PreviousVideoClicked
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

internal class VideoQueueKeysTest {
    @Test
    fun nAndTheNextKey_goToTheNextVideo() {
        assertEquals(NextVideoClicked, press(Key.N))
        assertEquals(NextVideoClicked, press(Key.MediaNext))
    }

    @Test
    fun pAndThePreviousKey_goToThePreviousVideo() {
        assertEquals(PreviousVideoClicked, press(Key.P))
        assertEquals(PreviousVideoClicked, press(Key.MediaPrevious))
    }

    @Test
    fun aHeldKey_countsOnce() {
        assertNull(press(Key.N, isRepeat = true))
        assertNull(press(Key.MediaNext, isRepeat = true))
        assertNull(press(Key.N, type = KeyEventType.KeyUp))
    }

    @Test
    fun lettersWithCtrlAltOrMeta_areLeftAlone_butNotTheMediaKeys() {
        assertNull(press(Key.N, isModifierPressed = true))
        assertEquals(NextVideoClicked, press(Key.MediaNext, isModifierPressed = true))
    }

    @Test
    fun otherKeys_areLeftAlone() {
        assertNull(press(Key.K))
        assertNull(press(Key.DirectionDown))
    }

    private fun press(
        key: Key,
        type: KeyEventType = KeyEventType.KeyDown,
        isRepeat: Boolean = false,
        isModifierPressed: Boolean = false,
    ) = videoQueueKeyEvent(key, type, isRepeat, isModifierPressed)
}
