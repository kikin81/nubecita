package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack
import net.kikin.nubecita.designsystem.adaptive.sheetInsetsOffHinge

/**
 * The app's modal bottom sheet: Material 3's [ModalBottomSheet] with the same
 * parameters and defaults, plus a hardware Esc that closes it the way Back does.
 *
 * A [ModalBottomSheet] is its own window, and that window swallows Esc (its
 * dialog's `cancel()` is a no-op). [EscapeKeyGoesBack] sends an unhandled Esc to
 * the sheet window's back dispatcher, so Esc runs the sheet's own back handling,
 * one level per press. Nothing else changes: look, gestures and touch dismissal
 * are Material's.
 *
 * On a half-folded device the sheet stays on one side of the fold: the flat half, or
 * the right page of a device held like a book. Its content has to scroll. A sheet with
 * a text field passes `sheetInsetsOffHinge(hasTextField = true)` as [hingeInsets],
 * because the keyboard covers the flat half.
 *
 * Use this instead of [ModalBottomSheet] everywhere; `scripts/check_modal_bottom_sheets.sh`
 * (a pre-commit hook) rejects a raw call outside this file.
 */
@ExperimentalMaterial3Api
@Composable
fun NubecitaModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    sheetGesturesEnabled: Boolean = true,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetProperties(),
    hingeInsets: WindowInsets = sheetInsetsOffHinge(),
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.windowInsetsPadding(hingeInsets).then(modifier),
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        sheetGesturesEnabled = sheetGesturesEnabled,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        scrimColor = scrimColor,
        dragHandle = dragHandle,
        contentWindowInsets = contentWindowInsets,
        properties = properties,
    ) {
        EscapeKeyGoesBack()
        content()
    }
}
