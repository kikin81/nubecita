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
import android.view.KeyEvent as AndroidKeyEvent

internal sealed interface ChatComposerKeyAction {
    data object Send : ChatComposerKeyAction

    /** Tab / Shift+Tab: leave the field instead of typing a tab character. */
    data class MoveFocus(
        val direction: FocusDirection,
    ) : ChatComposerKeyAction

    data object PassThrough : ChatComposerKeyAction

    /** Swallow the key: the auto-repeats of a held Enter that already sent. */
    data object Consume : ChatComposerKeyAction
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
 * The whole key decision for the chat composer, from plain values. A key
 * event an input method sent ([isFromSoftKeyboard]: the platform's
 * `FLAG_SOFT_KEYBOARD`) is never interpreted, so an on-screen keyboard's
 * Enter still types a line break and its Tab is left to the field, exactly
 * as before. For a hardware key: Tab and Shift+Tab move focus out of the field (the shared [tabFocusDirection]
 * decision, ahead of everything else, so a held Tab keeps moving instead of
 * typing tabs); otherwise an auto-repeated key-down (`repeatCount > 0`) never
 * sends, so holding Enter sends once, and the repeats of a plain Enter are
 * consumed so they type no line breaks into the emptied field; otherwise [chatComposerKeyAction] with
 * any held Shift/Ctrl/Alt/Meta counting as a modifier.
 */
internal fun chatComposerKeyActionOf(
    key: Key,
    type: KeyEventType,
    isShiftPressed: Boolean,
    isOtherModifierPressed: Boolean,
    repeatCount: Int,
    isSendEnabled: Boolean,
    isComposing: Boolean,
    isFromSoftKeyboard: Boolean,
): ChatComposerKeyAction {
    if (isFromSoftKeyboard) return ChatComposerKeyAction.PassThrough
    tabFocusDirection(key, type, isShiftPressed, isOtherModifierPressed)?.let {
        return ChatComposerKeyAction.MoveFocus(it)
    }
    return if (repeatCount > 0) {
        val isPlainEnter = (key == Key.Enter || key == Key.NumPadEnter) && !isShiftPressed && !isOtherModifierPressed
        // The first key-down already sent (or, on a blank draft, typed its one line break);
        // its repeats reach a field the send just emptied, so swallow them. Shift+Enter keeps
        // repeating line breaks, and an Enter confirming a composition stays the IME's.
        if (isPlainEnter && type == KeyEventType.KeyDown && !isComposing) {
            ChatComposerKeyAction.Consume
        } else {
            ChatComposerKeyAction.PassThrough
        }
    } else {
        chatComposerKeyAction(
            key = key,
            type = type,
            isShiftPressed = isShiftPressed || isOtherModifierPressed,
            isSendEnabled = isSendEnabled,
            isComposing = isComposing,
        )
    }
}

/**
 * Compose adapter for [chatComposerKeyActionOf]: only extracts the event's
 * values. [isSendEnabled] must be read when the key arrives (the draft's
 * current text), not from a recomposed projection that can lag a keystroke.
 */
internal fun chatComposerKeyActionFor(
    event: KeyEvent,
    isSendEnabled: Boolean,
    isComposing: Boolean,
): ChatComposerKeyAction =
    chatComposerKeyActionOf(
        key = event.key,
        type = event.type,
        isShiftPressed = event.isShiftPressed,
        isOtherModifierPressed = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed,
        repeatCount = event.nativeKeyEvent.repeatCount,
        isSendEnabled = isSendEnabled,
        isComposing = isComposing,
        isFromSoftKeyboard = event.nativeKeyEvent.flags and AndroidKeyEvent.FLAG_SOFT_KEYBOARD != 0,
    )
