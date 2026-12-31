package net.kikin.nubecita.feature.composer.impl.internal

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.collections.immutable.ImmutableList
import net.kikin.nubecita.designsystem.adaptive.OffHingePopupPositionProvider
import net.kikin.nubecita.designsystem.adaptive.dialogHingeGeometry
import net.kikin.nubecita.designsystem.adaptive.dialogOffHinge
import net.kikin.nubecita.designsystem.adaptive.separatingHingeBounds
import net.kikin.nubecita.feature.composer.impl.R

/**
 * Discard-confirmation dialog for the composer. Branches on
 * [inContainer] (see [composerInContainer]) so that:
 *
 * - **Full-screen** uses [BasicAlertDialog]. The composer is a
 *   `NavDisplay` route — there is no other Window in the stack, so
 *   one Compose Dialog hosting the confirmation is the cleanest
 *   shape.
 * - **In a container** uses [Popup] wrapping an M3 [Surface] card
 *   with rounded corners + tonalElevation. The confirmation stays a
 *   layer over the container rather than a full-window `Dialog`: in
 *   the adaptive dialog card the composer is itself a `Dialog` with
 *   its own scrim, and a second `Dialog` would composite a second dim
 *   layer ("double-scrim regression") darker than M3's single dialog
 *   spec. A `Popup` paints no scrim of its own, so whatever surrounds
 *   the container (the card's scrim, or the content beside a pane)
 *   is left as it is.
 *
 * Layoutlib (Compose Preview / screenshot tests) can't host
 * `BasicAlertDialog` or `Popup` because those require an
 * Activity-hosted `Window`; previews and screenshot fixtures render
 * [ComposerDiscardDialogContent] directly instead (the standard
 * split-out-the-windowed-chrome pattern for screenshot-testability).
 *
 * The action list is data-driven ([ComposerDialogAction]); V1 ships
 * exactly `Cancel` + `Discard` but the eventual third "Save draft"
 * action drops in without a layout rewrite.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposerDiscardDialog(
    actions: ImmutableList<ComposerDialogAction>,
    onDismiss: () -> Unit,
    inContainer: Boolean,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.composer_discard_title,
    @StringRes message: Int? = null,
) {
    // `modifier` is routed to [ComposerDiscardDialogContent] (the
    // visible card) in BOTH branches so caller-supplied sizing
    // constraints (e.g. `widthIn(max = ...)`) target the same surface
    // either way. Routing it to BasicAlertDialog full-screen and to
    // the inner content in a container would let the same
    // `modifier` argument size two different surfaces — a footgun for
    // anyone wiring `widthIn` / `padding` etc. through the public
    // signature.
    // On a half-folded device both branches keep the card off the hinge
    // (nubecita-96l4.2.1): the dialog window moves, the popup is placed.
    if (!inContainer) {
        val hingeGeometry = dialogHingeGeometry()
        BasicAlertDialog(onDismissRequest = onDismiss) {
            ComposerDiscardDialogContent(
                actions = actions,
                modifier = modifier.dialogOffHinge(hingeGeometry),
                title = title,
                message = message,
            )
        }
    } else {
        val hingeBounds = separatingHingeBounds()
        Popup(
            popupPositionProvider = remember(hingeBounds) { OffHingePopupPositionProvider(hingeBounds) },
            onDismissRequest = onDismiss,
            properties =
                PopupProperties(
                    focusable = true,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                ),
        ) {
            ComposerDiscardDialogContent(actions = actions, modifier = modifier, title = title, message = message)
        }
    }
}

/**
 * M3's dialog width bounds. `BasicAlertDialog` applies the same pair, but a
 * `Popup` hands its content the whole window, so the card carries them itself.
 */
private val DialogMinWidth = 280.dp
private val DialogMaxWidth = 560.dp

/**
 * M3's dialog elevation (level 3). On wide windows the card is a `Popup` with
 * no scrim of its own, and it can sit on a surface of its own colour (the
 * drafts list), so the shadow is the only edge it has.
 */
private val DialogShadowElevation = 6.dp

/**
 * Pure rendering of the discard-confirmation card. Extracted so
 * Compose previews + screenshot fixtures can render it directly
 * without a `BasicAlertDialog` / `Popup` wrapper (Layoutlib can't
 * host either).
 *
 * Visual treatment matches M3 AlertDialog: the dialog shape and
 * tonal elevation come from [AlertDialogDefaults]; padding is the
 * 24dp spec value; actions sit in a [FlowRow] aligned to the
 * end-bottom corner so a future third action wraps gracefully.
 *
 * Width follows M3 too: the card is as wide as its title, message and
 * actions need, never narrower than 280dp or wider than 560dp, at every
 * window size.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposerDiscardDialogContent(
    actions: ImmutableList<ComposerDialogAction>,
    modifier: Modifier = Modifier,
    @StringRes title: Int = R.string.composer_discard_title,
    @StringRes message: Int? = null,
) {
    Surface(
        modifier = modifier.widthIn(min = DialogMinWidth, max = DialogMaxWidth),
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
        shadowElevation = DialogShadowElevation,
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                color = AlertDialogDefaults.titleContentColor,
            )
            if (message != null) {
                Text(
                    text = stringResource(message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlertDialogDefaults.textContentColor,
                )
            }
            // Aligned to the end rather than filling the width: a row that
            // fills its width makes the card take the widest size it is
            // allowed, whatever its content.
            FlowRow(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                actions.forEach { action ->
                    if (action.emphasized) {
                        FilledTonalButton(onClick = action.onClick) {
                            Text(text = stringResource(action.label))
                        }
                    } else {
                        val colors =
                            if (action.destructive) {
                                ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                ButtonDefaults.textButtonColors()
                            }
                        TextButton(onClick = action.onClick, colors = colors) {
                            Text(text = stringResource(action.label))
                        }
                    }
                }
            }
        }
    }
}
