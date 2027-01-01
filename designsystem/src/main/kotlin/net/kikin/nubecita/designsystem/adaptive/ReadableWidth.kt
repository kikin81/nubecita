package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * Keeps a row's content in a column at most [maxWidth] wide, centred in the row. The row
 * itself still takes the full width, so a list of such rows scrolls from anywhere in its pane.
 *
 * Pass `MaterialTheme.sizing.readableWidth`. Modifiers before this one (a background, a
 * divider's line, a click target with its press, hover and focus states) span the pane;
 * modifiers after it (padding, the thread line) belong to the column. In a pane no wider
 * than [maxWidth] it changes nothing.
 */
fun Modifier.readableWidth(maxWidth: Dp): Modifier =
    this
        .fillMaxWidth()
        .wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = maxWidth)
        .fillMaxWidth()
