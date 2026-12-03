package net.kikin.nubecita.core.common.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType

/**
 * Whether a hardware key event counts as activity on a full-screen viewer's
 * auto-hiding controls (the media viewer, the video player), the keyboard's
 * equivalent of a tap: shows them if hidden and restarts their fade. Esc and
 * Back are left out; they close the viewer, and showing the controls on the
 * way out would only flash them. So are the modifier keys on
 * their own: Ctrl is held to zoom with the mouse wheel, and pressing it should
 * not pop the controls up over the image. An auto-repeat counts only
 * while the controls are hidden: holding an arrow to pan would otherwise
 * restart the fade (and recompose the viewer) about 30 times a second.
 */
fun isChromeActivityKey(
    key: Key,
    type: KeyEventType,
    isRepeat: Boolean,
    isChromeVisible: Boolean,
): Boolean =
    type == KeyEventType.KeyDown &&
        key != Key.Escape &&
        key != Key.Back &&
        key !in MODIFIER_KEYS &&
        !(isRepeat && isChromeVisible)

private val MODIFIER_KEYS =
    setOf(
        Key.CtrlLeft,
        Key.CtrlRight,
        Key.ShiftLeft,
        Key.ShiftRight,
        Key.AltLeft,
        Key.AltRight,
        Key.MetaLeft,
        Key.MetaRight,
    )
