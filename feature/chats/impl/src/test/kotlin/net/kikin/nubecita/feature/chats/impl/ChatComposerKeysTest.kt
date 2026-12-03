package net.kikin.nubecita.feature.chats.impl

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyDown
import androidx.compose.ui.input.key.KeyEventType.Companion.KeyUp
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
}
