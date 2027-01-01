package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R

/**
 * The app's labeled form field: the Material 3 Expressive outlined field, with the label
 * inside ([TextFieldLabelPosition.Inside]) and `shapes.large` corners.
 *
 * The border is the full `outline` role, which keeps 3:1 or more against the surface behind
 * the field, where `outlineVariant` does not. With a [placeholder] the label stays small
 * above it, so both are readable before the field has focus. [supportingText] explains the
 * field's rules (limits, who can be added) so the form isn't just a column of placeholders.
 */
@Composable
fun NubecitaTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
) {
    OutlinedTextField(
        state = state,
        modifier = modifier,
        label = { Text(label) },
        labelPosition = labelPosition(placeholder),
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError,
        enabled = enabled,
        lineLimits = lineLimits,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        shape = MaterialTheme.shapes.large,
        colors = nubecitaTextFieldColors(),
    )
}

/**
 * [NubecitaTextField] for a field whose text lives in a ViewModel's state.
 *
 * Material's own value overload can only cut the label into the outline, so this one pairs the
 * value-based [BasicTextField] with the decorator of the state-based field. The decorator reads
 * its state only to tell whether the field is empty; editing stays with [value] and
 * [onValueChange]. Prefer the [TextFieldState] overload for new fields.
 *
 * [label] is null only where a heading right above the field already names it.
 */
@Composable
fun NubecitaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val colors = nubecitaTextFieldColors()
    val shape = MaterialTheme.shapes.large
    val errorMessage = stringResource(R.string.text_field_invalid_input)
    val decorator =
        OutlinedTextFieldDefaults.decorator(
            state = remember(value) { TextFieldState(value) },
            enabled = enabled,
            lineLimits =
                if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minLines, maxLines),
            outputTransformation = null,
            interactionSource = interactionSource,
            labelPosition = labelPosition(placeholder),
            label = label?.let { { Text(it) } },
            placeholder = placeholder?.let { { Text(it) } },
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            colors = colors,
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled,
                    isError = isError,
                    interactionSource = interactionSource,
                    colors = colors,
                    shape = shape,
                )
            },
        )
    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier =
                modifier
                    .semantics { if (isError) error(errorMessage) }
                    .defaultMinSize(
                        minWidth = OutlinedTextFieldDefaults.MinWidth,
                        minHeight = OutlinedTextFieldDefaults.MinHeight,
                    ),
            enabled = enabled,
            readOnly = readOnly,
            textStyle = LocalTextStyle.current.merge(color = colors.textColor(enabled, isError, isFocused)),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.cursorColor(isError)),
            decorationBox = { innerTextField -> decorator.Decoration(innerTextField) },
        )
    }
}

/** With a placeholder the label is always small, so the placeholder shows before focus. */
private fun labelPosition(placeholder: String?): TextFieldLabelPosition = TextFieldLabelPosition.Inside(isAlwaysMinimized = placeholder != null)

@Composable
private fun nubecitaTextFieldColors(): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        errorContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        cursorColor = MaterialTheme.colorScheme.primary,
    )

@Preview(name = "Labeled", showBackground = true)
@Composable
private fun NubecitaTextFieldPreview() {
    NubecitaTheme {
        NubecitaTextField(
            state = TextFieldState("Book club"),
            label = "Group name",
            supportingText = { Text("Up to 64 characters") },
        )
    }
}
