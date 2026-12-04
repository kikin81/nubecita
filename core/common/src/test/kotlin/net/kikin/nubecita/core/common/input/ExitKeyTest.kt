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
        // The system already turns Back into a back press.
        assertFalse(isExitKeyUp(Key.Back, KeyEventType.KeyUp))
    }

    @Test
    fun otherKeys_areIgnored() {
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Enter, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
        )
        assertEquals(
            UnhandledExitKey.Ignore,
            unhandledExitKey(Key.Back, KeyEventType.KeyUp, canGoBack = true, isCanceled = false),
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
