package net.kikin.nubecita.designsystem.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogProperties
import net.kikin.nubecita.designsystem.adaptive.dialogHingeGeometry
import net.kikin.nubecita.designsystem.adaptive.dialogOffHinge

/**
 * The app's alert dialog: Material 3's `AlertDialog`, with the same
 * parameters, that keeps clear of a foldable's hinge. In tabletop posture the
 * dialog moves to the half above the hinge (or below it, when it is too tall
 * for the upper half) instead of straddling the fold (nubecita-96l4.2.1).
 * Everywhere else it is identical to `AlertDialog`.
 *
 * Use this rather than `AlertDialog` for every dialog on the phone app.
 */
@Composable
fun NubecitaAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    val hingeGeometry = dialogHingeGeometry()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.dialogOffHinge(hingeGeometry),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = tonalElevation,
        properties = properties,
    )
}
