package net.kikin.nubecita.core.common.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import android.view.KeyEvent as AndroidKeyEvent

/** What a hardware key asks a video player to do. */
enum class MediaKeyAction {
    TogglePlayPause,
    Play,
    Pause,

    /** Seek back by the player's skip step (the on-screen -10 s button's). */
    SeekBack,

    /** Seek forward by the player's skip step (the on-screen +10 s button's). */
    SeekForward,
    ToggleMute,
}

/**
 * The [MediaKeyAction] a hardware key event asks for, or null to leave the
 * key alone:
 *
 * - Space, K, Play/Pause: toggle playback. Play plays; Pause and Stop pause.
 * - Left, J, Rewind: seek back. Right, L, Fast-forward: seek forward.
 * - M: mute or unmute.
 *
 * Key-down only. Holding a seek key keeps seeking; holding any other key acts
 * once, so playback and mute do not flicker. The keyboard keys are left alone
 * with Ctrl, Alt, Meta or Shift held (system shortcuts, text selection); the
 * dedicated media keys work whatever is held.
 */
fun mediaKeyAction(
    key: Key,
    type: KeyEventType,
    isRepeat: Boolean,
    isModifierPressed: Boolean,
): MediaKeyAction? {
    if (type != KeyEventType.KeyDown) return null
    val action = MEDIA_KEYS[key] ?: (if (isModifierPressed) null else KEYBOARD_KEYS[key]) ?: return null
    val isSeek = action == MediaKeyAction.SeekBack || action == MediaKeyAction.SeekForward
    return action.takeIf { isSeek || !isRepeat }
}

/**
 * True for a dedicated media key (Play/Pause, Play, Pause, Stop, Rewind,
 * Fast-forward). A screen that handles media keys consumes every event of
 * one (key-down, auto-repeat and key-up), whether or not it yields an action:
 * an unconsumed one reaches the window's fallback handler, which hands it to
 * the system's media-button routing and can toggle another app's playback.
 */
fun isDedicatedMediaKey(key: Key): Boolean = key in MEDIA_KEYS

/**
 * Whether [mediaKeyShortcuts] consumes an event: always when it yielded an
 * [action], and for every event of a dedicated media key even without one (the
 * repeat of an act-once key, a key-up). Other keys without an action, such as a
 * held Space, are left to the rest of the tree.
 */
fun consumesMediaKey(
    key: Key,
    action: MediaKeyAction?,
): Boolean = action != null || isDedicatedMediaKey(key)

/**
 * Handles hardware media and playback keys ([mediaKeyAction]) in the bubbling
 * key phase: a key reaches it only when the focused element did not consume
 * it, so Space or Enter on a focused button presses that button and letters
 * typed into a text field stay text. Every event of a dedicated media key is
 * consumed ([consumesMediaKey]), so none reaches the system. Keys an input method sends
 * (`FLAG_SOFT_KEYBOARD`) are left alone.
 *
 * Put it on the root of the screen, ahead of anything focusable there, and
 * make sure something inside the screen holds keyboard focus: Compose sends
 * key events only along the path from the focused element to the root.
 */
fun Modifier.mediaKeyShortcuts(onAction: (MediaKeyAction) -> Unit): Modifier = onKeyEvent { it.handleMediaKey(onAction) }

/** [mediaKeyShortcuts] for a screen that gets its key events some other way. True for a key it used. */
fun KeyEvent.handleMediaKey(onAction: (MediaKeyAction) -> Unit): Boolean {
    if (nativeKeyEvent.flags and AndroidKeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
    val action =
        mediaKeyAction(
            key = key,
            type = type,
            isRepeat = nativeKeyEvent.repeatCount > 0,
            isModifierPressed = isCtrlPressed || isAltPressed || isMetaPressed || isShiftPressed,
        )
    if (action != null) onAction(action)
    return consumesMediaKey(key, action)
}

private val MEDIA_KEYS: Map<Key, MediaKeyAction> =
    mapOf(
        Key.MediaPlayPause to MediaKeyAction.TogglePlayPause,
        Key.MediaPlay to MediaKeyAction.Play,
        Key.MediaPause to MediaKeyAction.Pause,
        Key.MediaStop to MediaKeyAction.Pause,
        Key.MediaRewind to MediaKeyAction.SeekBack,
        Key.MediaFastForward to MediaKeyAction.SeekForward,
    )

private val KEYBOARD_KEYS: Map<Key, MediaKeyAction> =
    mapOf(
        Key.Spacebar to MediaKeyAction.TogglePlayPause,
        Key.K to MediaKeyAction.TogglePlayPause,
        Key.DirectionLeft to MediaKeyAction.SeekBack,
        Key.J to MediaKeyAction.SeekBack,
        Key.DirectionRight to MediaKeyAction.SeekForward,
        Key.L to MediaKeyAction.SeekForward,
        Key.M to MediaKeyAction.ToggleMute,
    )
