package net.kikin.nubecita.designsystem.input

import android.view.WindowManager
import androidx.compose.ui.window.PopupProperties

/**
 * Properties for a focusable popup that contains a text field. Use these instead of
 * `PopupProperties(focusable = true)`, which cannot be typed in on Android XR.
 *
 * On XR the on-screen keyboard floats in its own space, and each key press is also delivered
 * to the popup as a touch outside it (`ACTION_OUTSIDE`). Compose popups ask for those touches
 * and dismiss on them, so the first key would close the popup. These properties are the same
 * except that they do not ask.
 *
 * A tap elsewhere in the app still dismisses: a focusable popup receives those as ordinary
 * touches out of its bounds. A tap in another app's window no longer does.
 */
fun textEntryPopupProperties(clippingEnabled: Boolean = true): PopupProperties = PopupProperties(flags = textEntryPopupFlags(clippingEnabled))

/** What Compose sets for a focusable popup, minus `FLAG_WATCH_OUTSIDE_TOUCH`. */
internal fun textEntryPopupFlags(clippingEnabled: Boolean): Int = if (clippingEnabled) 0 else WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
