package net.kikin.nubecita.core.common.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExitKeyTest {
    @Test
    fun escapeKeyUp_isExitKeyUp() {
        assertTrue(isExitKeyUp(Key.Escape, KeyEventType.KeyUp))
    }

    @Test
    fun escapeKeyDown_isNotExitKeyUp() {
        assertFalse(isExitKeyUp(Key.Escape, KeyEventType.KeyDown))
    }

    @Test
    fun backKeyUp_isNotExitKeyUp() {
        // A screen that gives Esc a meaning of its own does not get Back as well.
        assertFalse(isExitKeyUp(Key.Back, KeyEventType.KeyUp))
    }

    @Test
    fun otherKeys_areIgnored() {
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Enter, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
        )
    }

    @Test
    fun backKeyUp_goesBackEvenWhenThisListenerDidNotSeeTheKeyDown() {
        // Where Back arrives as a key event (API 35 and older), Compose consumes its
        // key-down for a focus exit whenever something inside a keyboard focus anchor
        // holds focus. The window then never starts tracking the press, and its own
        // handling of the key-up does nothing: Back was dead on the vertical video feed
        // with a hardware keyboard attached (nubecita-7jgw).
        assertEquals(
            UnhandledExitKey.GoBack,
            unhandledExitKey(Key.Back, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
        )
    }

    @Test
    fun backKeyUp_goesBackWithNothingToGoBackTo() {
        // Unlike Esc: Back on the root of the app leaves it, which is the dispatcher's
        // fallback when no handler is enabled.
        assertEquals(
            UnhandledExitKey.GoBack,
            unhandledExitKey(Key.Back, KeyEventType.KeyUp, canGoBack = false, isCanceled = false),
        )
    }

    @Test
    fun backKeyDown_isLeftToTheWindow() {
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Back, KeyEventType.KeyDown, canGoBack = true, isCanceled = false),
        )
    }

    @Test
    fun canceledBackKeyUp_isLeftToTheWindow() {
        // The window ignores a cancelled Back too.
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Back, KeyEventType.KeyUp, canGoBack = true, isCanceled = true),
        )
    }

    @Test
    fun escapeWithNothingToGoBackTo_isIgnored() {
        // Lets Esc on the root of the app fall through instead of closing the app.
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Escape, KeyEventType.KeyDown, canGoBack = false, isCanceled = false),
        )
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Escape, KeyEventType.KeyUp, canGoBack = false, isCanceled = false),
        )
    }

    @Test
    fun escapeKeyDown_isSwallowedSoTheWindowDefaultDoesNotAlsoRun() {
        assertEquals(
            UnhandledExitKey.Swallow,
            unhandledExitKey(Key.Escape, KeyEventType.KeyDown, canGoBack = true, isCanceled = false),
        )
    }

    @Test
    fun escapeKeyUp_goesBack() {
        assertEquals(
            UnhandledExitKey.GoBack,
            unhandledExitKey(Key.Escape, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
        )
    }

    @Test
    fun canceledEscapeKeyUp_isSwallowedWithoutGoingBack() {
        assertEquals(
            UnhandledExitKey.Swallow,
            unhandledExitKey(Key.Escape, KeyEventType.KeyUp, canGoBack = true, isCanceled = true),
        )
    }

    @Test
    fun escapeKeyUp_goesBackEvenWhenThisListenerDidNotSeeTheKeyDown() {
        // Compose consumes the Esc key-down for a focus exit even when the exit is cancelled,
        // so pairing ups with downs would make Esc dead whenever a list holds keyboard focus.
        assertEquals(
            UnhandledExitKey.GoBack,
            unhandledExitKey(Key.Escape, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
        )
    }
}
