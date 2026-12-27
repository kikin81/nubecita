package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class ListPaneMetadataTest {
    @Test
    fun `the entry is a list pane for the list-detail scene`() {
        val library = ListDetailSceneStrategy.listPane().entries.single()

        assertEquals(library.value.javaClass, nubecitaListPane {}[library.key]?.javaClass)
    }

    @Test
    fun `the placeholder can be read back`() {
        val placeholder: @Composable () -> Unit = {}

        assertSame(placeholder, detailPlaceholder(nubecitaListPane(placeholder)))
    }

    @Test
    fun `an entry without one has no placeholder`() {
        assertNull(detailPlaceholder(ListDetailSceneStrategy.detailPane()))
    }
}
