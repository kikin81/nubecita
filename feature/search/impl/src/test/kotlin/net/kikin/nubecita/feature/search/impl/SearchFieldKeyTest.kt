package net.kikin.nubecita.feature.search.impl

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * What a key pressed in the search field does. Only a hardware Esc on the
 * expanded bar is handled here; Back is left to the bar's own back path, so its
 * behaviour (collapse, typed text kept) does not change.
 */
class SearchFieldKeyTest {
    @Test
    fun escapeUp_onExpandedBar_cancelsAndCollapses() {
        assertEquals(
            SearchFieldKey.CancelAndCollapse,
            searchFieldKey(Key.Escape, KeyEventType.KeyUp, isExpanded = true, isComposing = false),
        )
    }

    @Test
    fun escapeDown_onExpandedBar_isConsumedSoTheBarsBackPathDoesNotAlsoRun() {
        assertEquals(
            SearchFieldKey.Consume,
            searchFieldKey(Key.Escape, KeyEventType.KeyDown, isExpanded = true, isComposing = false),
        )
    }

    @Test
    fun back_onExpandedBar_passesThroughToTheBarsBackPath() {
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Back, KeyEventType.KeyDown, isExpanded = true, isComposing = false),
        )
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Back, KeyEventType.KeyUp, isExpanded = true, isComposing = false),
        )
    }

    @Test
    fun escape_onCollapsedBar_passesThrough() {
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Escape, KeyEventType.KeyDown, isExpanded = false, isComposing = false),
        )
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Escape, KeyEventType.KeyUp, isExpanded = false, isComposing = false),
        )
    }

    @Test
    fun typing_passesThrough() {
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.A, KeyEventType.KeyDown, isExpanded = true, isComposing = false),
        )
    }

    @Test
    fun escape_duringAnImeComposition_passesThroughSoTheImeCanCancelIt() {
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Escape, KeyEventType.KeyDown, isExpanded = true, isComposing = true),
        )
        assertEquals(
            SearchFieldKey.PassThrough,
            searchFieldKey(Key.Escape, KeyEventType.KeyUp, isExpanded = true, isComposing = true),
        )
    }
}
