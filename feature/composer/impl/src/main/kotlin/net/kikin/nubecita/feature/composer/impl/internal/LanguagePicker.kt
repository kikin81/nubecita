package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.designsystem.adaptive.sheetInsetsOffHinge
import net.kikin.nubecita.designsystem.component.NubecitaLanguagePicker
import net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet
import net.kikin.nubecita.designsystem.input.textEntryPopupProperties
import net.kikin.nubecita.feature.composer.impl.ComposerViewModel

/**
 * Adaptive wrapper around [NubecitaLanguagePicker]. Full-screen it
 * uses [NubecitaModalBottomSheet]; [inContainer] (see [composerInContainer]) it
 * uses [ComposerPickerPopup] over an M3 `Surface` card — same branching pattern as
 * [ComposerDiscardDialog], sidestepping the double-scrim issue when
 * the composer is itself a Compose `Dialog`.
 *
 * Manages the picker's local draft selection: tap-toggle mutates
 * [draft] without dispatching to the VM; only [onConfirm] commits the
 * draft. Drag-down on the bottom sheet, scrim-tap on the popup, and
 * Cancel all map to [onDismiss] without commit.
 *
 * The picker's initial selection is computed by the caller (typically
 * `state.selectedLangs ?: listOf(viewModel.deviceLocaleTag)`) and
 * passed in as [initialSelection].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguagePicker(
    allTags: ImmutableList<String>,
    initialSelection: ImmutableList<String>,
    deviceLocaleTag: String,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
    inContainer: Boolean,
    modifier: Modifier = Modifier,
) {
    var draft by rememberSaveable(initialSelection) {
        mutableStateOf(initialSelection.toList())
    }
    val toggle: (String) -> Unit = { tag ->
        draft = if (draft.contains(tag)) draft - tag else draft + tag
    }
    if (!inContainer) {
        val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
        NubecitaModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            hingeInsets = sheetInsetsOffHinge(hasTextField = true),
            modifier = modifier,
        ) {
            NubecitaLanguagePicker(
                allTags = allTags,
                draftSelection = draft.toImmutableList(),
                deviceLocaleTag = deviceLocaleTag,
                onToggle = toggle,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                maxSelection = ComposerViewModel.MAX_LANGS,
            )
        }
    } else {
        ComposerPickerPopup(
            onDismiss = onDismiss,
            properties = textEntryPopupProperties(),
            modifier = modifier,
        ) {
            NubecitaLanguagePicker(
                allTags = allTags,
                draftSelection = draft.toImmutableList(),
                deviceLocaleTag = deviceLocaleTag,
                onToggle = toggle,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
                maxSelection = ComposerViewModel.MAX_LANGS,
            )
        }
    }
}
