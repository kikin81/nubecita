package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import net.kikin.nubecita.core.common.input.tabMovesFocus
import net.kikin.nubecita.feature.composer.impl.R

/**
 * The composer's writing surface: a borderless field set straight on the
 * screen's `surface`, with only a placeholder — no outline, no floating label.
 *
 * Driven by the ViewModel-owned [TextFieldState] (the composer's sanctioned
 * editor exception), so the IME and cursor never round-trip through the
 * reducer. Over-limit is signalled by the character counter, not the field.
 *
 * No explicit accessibility label: the placeholder is exposed as the field's
 * prompt while it is empty, and the typed text after that. A content
 * description here would replace the placeholder in the accessibility tree.
 *
 * [showPlaceholder] off leaves an empty field blank: edit mode turns it off
 * until the post has loaded, so the field doesn't invite a new post first.
 *
 * [active] off (a thread's post that isn't being typed in) draws the text in
 * `onSurfaceVariant`: de-emphasised by colour, never by alpha, so it keeps
 * its contrast.
 */
@Composable
internal fun ComposerTextField(
    textFieldState: TextFieldState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    showPlaceholder: Boolean = true,
    active: Boolean = true,
) {
    val textStyle = MaterialTheme.typography.bodyLarge
    BasicTextField(
        state = textFieldState,
        // Tab leaves the field for the toolbar instead of typing a tab character.
        modifier = modifier.tabMovesFocus(),
        enabled = enabled,
        textStyle =
            textStyle.copy(
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Default,
            ),
        decorator = { innerTextField ->
            Box {
                if (showPlaceholder && textFieldState.text.isEmpty()) {
                    Text(
                        text = stringResource(R.string.composer_text_field_placeholder),
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                innerTextField()
            }
        },
    )
}
