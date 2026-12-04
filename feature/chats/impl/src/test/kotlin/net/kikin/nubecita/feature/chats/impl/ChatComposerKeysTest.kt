package net.kikin.nubecita.feature.chats.impl

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
import net.kikin.nubecita.feature.chats.impl.ChatComposerKeyAction.MoveFocus
import net.kikin.nubecita.feature.chats.impl.ChatComposerKeyAction.PassThrough
import net.kikin.nubecita.feature.chats.impl.ChatComposerKeyAction.Send
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChatComposerKeysTest {
    // Arguments: key, type, isShiftPressed, isSendEnabled, isComposing
    @Test fun `enter down sends`() = assertEquals(Send, chatComposerKeyAction(Key.Enter, KeyDown, false, true, false))

    @Test fun `numpad enter down sends`() = assertEquals(Send, chatComposerKeyAction(Key.NumPadEnter, KeyDown, false, true, false))

    @Test fun `shift enter passes through as newline`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, true, true, false))

    @Test fun `enter up never sends`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyUp, false, true, false))

    @Test fun `enter with send disabled is swallowed by nothing`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, false, false, false))

    @Test fun `enter that confirms an IME composition does not send`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, false, true, true))

    @Test fun `other keys pass through`() = assertEquals(PassThrough, chatComposerKeyAction(Key.A, KeyDown, false, true, false))

    // chatComposerKeyActionOf: the full decision the field's key handler uses.
    private fun of(
        key: Key,
        shift: Boolean = false,
        other: Boolean = false,
        repeat: Int = 0,
        sendEnabled: Boolean = true,
        composing: Boolean = false,
        soft: Boolean = false,
    ) = chatComposerKeyActionOf(key, KeyDown, shift, other, repeat, sendEnabled, composing, soft)

    @Test fun `tab moves focus forward`() = assertEquals(MoveFocus(FocusDirection.Next), of(Key.Tab))

    @Test fun `shift tab moves focus back`() = assertEquals(MoveFocus(FocusDirection.Previous), of(Key.Tab, shift = true))

    @Test fun `held tab keeps moving focus instead of typing tabs`() = assertEquals(MoveFocus(FocusDirection.Next), of(Key.Tab, repeat = 3))

    @Test fun `tab while composing still moves focus`() = assertEquals(MoveFocus(FocusDirection.Next), of(Key.Tab, composing = true))

    @Test fun `ctrl tab is left to the system`() = assertEquals(PassThrough, of(Key.Tab, other = true))

    @Test fun `tab up is left alone`() = assertEquals(PassThrough, chatComposerKeyActionOf(Key.Tab, KeyUp, false, false, 0, true, false, false))

    @Test fun `plain enter still sends`() = assertEquals(Send, of(Key.Enter))

    @Test fun `held enter sends once`() = assertEquals(PassThrough, of(Key.Enter, repeat = 1))

    @Test fun `ctrl enter does not send`() = assertEquals(PassThrough, of(Key.Enter, other = true))

    @Test fun `shift enter does not send`() = assertEquals(PassThrough, of(Key.Enter, shift = true))

    // An input method's key events (FLAG_SOFT_KEYBOARD) keep their old meaning.
    @Test fun `soft keyboard enter with a sendable draft types a line break`() = assertEquals(PassThrough, of(Key.Enter, soft = true))

    @Test fun `soft keyboard tab is left to the field`() = assertEquals(PassThrough, of(Key.Tab, soft = true))

    @Test fun `soft keyboard shift tab is left to the field`() = assertEquals(PassThrough, of(Key.Tab, shift = true, soft = true))
}
