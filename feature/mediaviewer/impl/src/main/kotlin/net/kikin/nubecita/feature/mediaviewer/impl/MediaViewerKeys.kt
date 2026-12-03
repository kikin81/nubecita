package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType

/**
 * The page a hardware Left / Right arrow turns the viewer to, or null to leave
 * the key alone. Pages only while the image is at its minimum zoom: a zoomed
 * image keeps the arrows for telephoto's panning. Null past either end, on
 * key-up, with a modifier held (Alt+arrow is telephoto's fast pan), and for
 * every other key. In a right-to-left layout the pager runs right to left, so
 * the arrows mirror.
 */
internal fun arrowKeyPage(
    key: Key,
    type: KeyEventType,
    isModifierPressed: Boolean,
    isAtMinZoom: Boolean,
    isRtl: Boolean,
    currentPage: Int,
    pageCount: Int,
): Int? {
    if (type != KeyEventType.KeyDown || isModifierPressed || !isAtMinZoom) return null
    val forward =
        when (key) {
            Key.DirectionRight -> !isRtl
            Key.DirectionLeft -> isRtl
            else -> return null
        }
    val target = if (forward) currentPage + 1 else currentPage - 1
    return target.takeIf { it in 0 until pageCount }
}

/**
 * Whether a hardware key event counts as activity on the viewer's controls,
 * the keyboard's equivalent of a tap: shows them if hidden and restarts their
 * fade. Esc and Back are left out; they close the viewer, and showing the
 * controls on the way out would only flash them. So are the modifier keys on
 * their own: Ctrl is held to zoom with the mouse wheel, and pressing it should
 * not pop the controls up over the image. An auto-repeat counts only
 * while the controls are hidden: holding an arrow to pan would otherwise
 * restart the fade (and recompose the viewer) about 30 times a second.
 */
internal fun isChromeActivityKey(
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
