package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerEvent
import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus
import android.view.KeyEvent as AndroidKeyEvent

/**
 * Whether a hardware Tab on the player should be held back (consumed and replayed
 * once the controls have composed) because it is revealing hidden controls. Only a
 * ready video has controls to reveal: in the loading and error states, and in
 * picture-in-picture where the controls never show, Tab goes through untouched, so
 * it can reach the error screen's Retry button.
 */
internal fun holdsTabToRevealControls(
    loadStatus: VideoPlayerLoadStatus,
    areControlsVisible: Boolean,
    isInPip: Boolean,
): Boolean = loadStatus == VideoPlayerLoadStatus.Ready && !areControlsVisible && !isInPip

/**
 * What a hardware key asks of the queue, or null to leave the key alone: N and Next go to the next
 * video, P and Previous to the one before. Shift+N and Shift+P count as well, as on video sites.
 */
internal fun videoQueueKeyEvent(
    key: Key,
    type: KeyEventType,
    isRepeat: Boolean,
    isModifierPressed: Boolean,
): VideoPlayerEvent? {
    if (type != KeyEventType.KeyDown || isRepeat) return null
    return when (key) {
        Key.MediaNext -> VideoPlayerEvent.NextVideoClicked
        Key.MediaPrevious -> VideoPlayerEvent.PreviousVideoClicked
        Key.N -> VideoPlayerEvent.NextVideoClicked.takeUnless { isModifierPressed }
        Key.P -> VideoPlayerEvent.PreviousVideoClicked.takeUnless { isModifierPressed }
        else -> null
    }
}

/** Hands [onEvent] what [videoQueueKeyEvent] finds. True for a key it used, and for all of a media key, as in `handleMediaKey`. */
internal fun KeyEvent.handleVideoQueueKey(onEvent: (VideoPlayerEvent) -> Unit): Boolean {
    if (nativeKeyEvent.flags and AndroidKeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
    val event =
        videoQueueKeyEvent(
            key = key,
            type = type,
            isRepeat = nativeKeyEvent.repeatCount > 0,
            isModifierPressed = isCtrlPressed || isAltPressed || isMetaPressed,
        )
    if (event != null) onEvent(event)
    return event != null || key == Key.MediaNext || key == Key.MediaPrevious
}
