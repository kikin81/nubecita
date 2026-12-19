package net.kikin.nubecita.feature.composer.impl.internal

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.feature.composer.impl.R

/**
 * One button in a [ComposerDiscardDialog]. Data-driven so the dialog
 * supports an arbitrary action set: V1 ships exactly two
 * (`Cancel` + `Discard`), but the eventual `:core:drafts` integration
 * adds a third "Save draft" action without a layout rewrite.
 *
 * `destructive = true` paints the button with `colorScheme.error` per
 * M3's destructive-tone guidance — used on `Discard` so the visual
 * weight of the irreversible action matches its impact.
 */
@Immutable
internal data class ComposerDialogAction(
    @param:StringRes val label: Int,
    val destructive: Boolean = false,
    /** The action the dialog leads with, drawn as a filled tonal button. */
    val emphasized: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * The delete-post confirmation's buttons: Cancel, then Delete in the
 * destructive tone. Shown when a thread's post that holds something is deleted.
 */
internal fun removePostDialogActions(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
): ImmutableList<ComposerDialogAction> =
    persistentListOf(
        ComposerDialogAction(label = R.string.composer_discard_cancel, onClick = onCancel),
        ComposerDialogAction(label = R.string.composer_remove_post_confirm, destructive = true, onClick = onConfirm),
    )
