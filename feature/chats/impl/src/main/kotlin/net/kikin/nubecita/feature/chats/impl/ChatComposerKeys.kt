@file:Suppress("ktlint:standard:filename")

package net.kikin.nubecita.feature.chats.impl

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import net.kikin.nubecita.core.common.input.tabFocusDirection

internal sealed interface ChatComposerKeyAction {
    data object Send : ChatComposerKeyAction

    /** Tab / Shift+Tab: leave the field instead of typing a tab character. */
    data class MoveFocus(
        val direction: FocusDirection,
    ) : ChatComposerKeyAction

    data object PassThrough : ChatComposerKeyAction
}

/**
 * Decides what a hardware key event does in the chat composer: a plain Enter
 * key-down sends; everything else is left to the text field (so Shift+Enter
 * still inserts a newline). [isShiftPressed] means "a modifier is held"; the
 * adapter [chatComposerKeyActionFor] folds Ctrl/Alt/Meta into it.
 * [isComposing] is true while the IME holds a composing range, where Enter
 * confirms the composition and must not send the unfinished message.
 */
internal fun chatComposerKeyAction(
    key: Key,
    type: KeyEventType,
    isShiftPressed: Boolean,
    isSendEnabled: Boolean,
    isComposing: Boolean,
): ChatComposerKeyAction =
    if (
        (key == Key.Enter || key == Key.NumPadEnter) &&
        type == KeyEventType.KeyDown &&
        !isShiftPressed &&
        isSendEnabled &&
        !isComposing
    ) {
        ChatComposerKeyAction.Send
    } else {
        ChatComposerKeyAction.PassThrough
    }

/**
 * Compose adapter for [chatComposerKeyAction]: any held Shift/Ctrl/Alt/Meta
 * passes through, and an auto-repeated key-down (`repeatCount > 0`) never
 * sends, so holding Enter sends once. Tab and Shift+Tab move focus out of the
 * field (the shared [tabFocusDirection] decision), so the Send button and the
 * thread are reachable from the keyboard.
 */
internal fun chatComposerKeyActionFor(
    event: KeyEvent,
    isSendEnabled: Boolean,
    isComposing: Boolean,
): ChatComposerKeyAction {
    event.tabFocusDirection()?.let { return ChatComposerKeyAction.MoveFocus(it) }
    return if (event.nativeKeyEvent.repeatCount > 0) {
        ChatComposerKeyAction.PassThrough
    } else {
        chatComposerKeyAction(
            key = event.key,
            type = event.type,
            isShiftPressed = event.isShiftPressed || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
            isSendEnabled = isSendEnabled,
            isComposing = isComposing,
        )
    }
}
