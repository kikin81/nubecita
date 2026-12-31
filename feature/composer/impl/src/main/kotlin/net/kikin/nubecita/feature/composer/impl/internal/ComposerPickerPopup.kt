package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import net.kikin.nubecita.designsystem.adaptive.insetsOffHinge

/**
 * The card a composer picker opens in when the composer is itself a dialog card
 * (see [composerInContainer]): a [Popup] over an M3 [Surface], centred in the window.
 *
 * On a half-folded device it is centred in the part of the window above the fold, so
 * a picker's content has to scroll or shrink: that part can be about 400dp tall.
 */
@Composable
internal fun ComposerPickerPopup(
    onDismiss: () -> Unit,
    properties: PopupProperties,
    modifier: Modifier = Modifier,
    hingeInsets: WindowInsets = insetsOffHinge(),
    content: @Composable () -> Unit,
) {
    Popup(
        alignment = Alignment.Center,
        onDismissRequest = onDismiss,
        properties = properties,
    ) {
        Box(modifier = modifier.fillMaxSize().windowInsetsPadding(hingeInsets), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.widthIn(max = 480.dp),
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
                content = content,
            )
        }
    }
}
