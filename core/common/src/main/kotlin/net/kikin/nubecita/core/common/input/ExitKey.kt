package net.kikin.nubecita.core.common.input

import android.view.View
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import android.view.KeyEvent as AndroidKeyEvent

/**
 * True for the release of a hardware Esc key: the moment Esc should leave the
 * current surface. Back is not an exit key here; the system already turns it
 * into a back press.
 */
fun isExitKeyUp(
    key: Key,
    type: KeyEventType,
): Boolean = key == Key.Escape && type == KeyEventType.KeyUp

/** What a window does with an Esc key event that nothing inside it handled. */
internal enum class UnhandledExitKey {
    /** Not ours: let the window's own key handling see it. */
    Ignore,

    /** Consume it without acting, so the window's default Esc handling does not also run. */
    Swallow,

    /** Consume it and send the window a back press. */
    GoBack,
}

/**
 * Decides what [EscapeKeyGoesBack] does with one unhandled key event. [canGoBack]
 * is whether the window has a back handler to receive the press: with none, Esc
 * is left alone so that on the root of the app it does not close the app.
 *
 * An unhandled Esc up goes back even if this listener never saw its down, on
 * purpose: Compose consumes the Esc down for a focus exit even when the exit is
 * cancelled, so pairing ups with downs would make Esc dead whenever a list holds
 * keyboard focus.
 */
internal fun unhandledExitKey(
    key: Key,
    type: KeyEventType,
    canGoBack: Boolean,
    isCanceled: Boolean,
): UnhandledExitKey =
    when {
        key != Key.Escape || !canGoBack -> UnhandledExitKey.Ignore
        isExitKeyUp(key, type) && !isCanceled -> UnhandledExitKey.GoBack
        else -> UnhandledExitKey.Swallow
    }

/**
 * Makes a hardware Esc key behave like Back in the window this is composed in:
 * the press goes to that window's `OnBackPressedDispatcher`, so it reaches the
 * same back handlers (discard prompts, sheet dismissal, back-stack pops) a Back
 * press would, one level per press.
 *
 * Only an Esc that nothing in the window consumed is turned into Back: a text
 * field that uses Esc to drop focus, or a popup that dismisses itself on Esc,
 * keeps doing that. The listener is a View unhandled-key listener, which runs
 * after the view hierarchy and before the window's own default key handling
 * (Activity, Dialog). It sees key events only, so touch input never reaches it.
 *
 * Every window needs its own call: an Activity, a Compose `Dialog` and a
 * `ModalBottomSheet` are separate windows with separate key dispatch. Compose a
 * second call in the same window is harmless (the first listener consumes the
 * key).
 *
 * Below API 28 the platform has no unhandled-key listeners; androidx.core
 * emulates them only for windows whose `dispatchKeyEvent` goes through
 * `KeyEventDispatcher`. `androidx.core.app.ComponentActivity` does, so the
 * activity window works on API 26 and 27. `ComponentDialog`, Compose's `Dialog`
 * and Material's `ModalBottomSheet` window do not, so there this is inert and
 * those windows keep their own Esc handling (a sheet ignores Esc; a Compose
 * `Dialog` calls its `onDismissRequest`).
 */
@Composable
fun EscapeKeyGoesBack() {
    val view = LocalView.current
    DisposableEffect(view) {
        val listener = ViewCompat.OnUnhandledKeyEventListenerCompat(::onUnhandledKey)
        ViewCompat.addOnUnhandledKeyEventListener(view, listener)
        onDispose { ViewCompat.removeOnUnhandledKeyEventListener(view, listener) }
    }
}

private fun onUnhandledKey(
    view: View,
    nativeEvent: AndroidKeyEvent,
): Boolean {
    if (nativeEvent.keyCode != AndroidKeyEvent.KEYCODE_ESCAPE) return false
    val dispatcher = view.findViewTreeOnBackPressedDispatcherOwner()?.onBackPressedDispatcher ?: return false
    val event = KeyEvent(nativeEvent)
    return when (
        unhandledExitKey(
            key = event.key,
            type = event.type,
            canGoBack = dispatcher.hasEnabledCallbacks(),
            isCanceled = nativeEvent.isCanceled,
        )
    ) {
        UnhandledExitKey.Ignore -> false
        UnhandledExitKey.Swallow -> true
        UnhandledExitKey.GoBack -> {
            dispatcher.onBackPressed()
            true
        }
    }
}
