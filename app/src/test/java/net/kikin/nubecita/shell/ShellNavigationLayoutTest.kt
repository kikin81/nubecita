package net.kikin.nubecita.shell

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins which navigation the shell shows (nubecita-3aa1.7): a sub-route in the detail
 * pane beside its list keeps the tab root's navigation in a compact-height window,
 * while a sub-route alone on screen hides it as on a phone; and the pane check that
 * feeds it follows the list-detail scene.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class ShellNavigationLayoutTest {
    private val list = ListDetailPaneScaffoldRole.List
    private val detail = ListDetailPaneScaffoldRole.Detail
    private val extra = ListDetailPaneScaffoldRole.Extra

    private fun layout(
        default: NavigationSuiteType = NavigationSuiteType.NavigationBar,
        isTopLevel: Boolean = false,
        isListPaneBeside: Boolean = false,
        isInPip: Boolean = false,
        isXr: Boolean = false,
    ) = navigationSuiteLayoutType(default, isTopLevel, isListPaneBeside, isInPip, isXr)

    @Test
    fun `a detail beside its list keeps the short bottom bar`() {
        assertEquals(NavigationSuiteType.ShortNavigationBarCompact, layout(isListPaneBeside = true))
    }

    @Test
    fun `a tab root gets the short bottom bar`() {
        assertEquals(NavigationSuiteType.ShortNavigationBarCompact, layout(isTopLevel = true))
    }

    @Test
    fun `a sub-route alone on screen hides the bottom bar`() {
        assertEquals(NavigationSuiteType.None, layout())
    }

    @Test
    fun `on XR a detail beside its list keeps rail-style items`() {
        assertEquals(NavigationSuiteType.NavigationRail, layout(isListPaneBeside = true, isXr = true))
        assertEquals(NavigationSuiteType.None, layout(isXr = true))
    }

    @Test
    fun `picture-in-picture hides navigation even beside a list`() {
        assertEquals(NavigationSuiteType.None, layout(isTopLevel = true, isListPaneBeside = true, isInPip = true))
    }

    @Test
    fun `a rail window is unchanged`() {
        val rail = NavigationSuiteType.NavigationRail
        assertEquals(rail, layout(default = rail))
        assertEquals(rail, layout(default = rail, isListPaneBeside = true))
        assertEquals(rail, layout(default = NavigationSuiteType.NavigationDrawer))
    }

    @Test
    fun `two partitions show the list beside a detail`() {
        assertTrue(isListPaneBesideDetail(listOf(list, detail), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
        assertTrue(isListPaneBesideDetail(listOf(list, detail, detail), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
    }

    @Test
    fun `one partition shows the detail alone`() {
        assertFalse(isListPaneBesideDetail(listOf(list, detail), maxHorizontalPartitions = 1, maxVerticalPartitions = 1))
    }

    @Test
    fun `the scene's run ends at an untagged entry`() {
        // The list below the untagged entry is not in the scene, but with two partitions the
        // scaffold still lays out a (blank) list pane beside the detail, so two panes show.
        assertTrue(isListPaneBesideDetail(listOf(list, null, detail), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
        assertFalse(isListPaneBesideDetail(listOf(list, null, detail), maxHorizontalPartitions = 1, maxVerticalPartitions = 1))
    }

    @Test
    fun `a list on top is not a detail beside a list`() {
        assertFalse(isListPaneBesideDetail(listOf(list), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
        assertFalse(isListPaneBesideDetail(listOf(list, detail, list), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
    }

    @Test
    fun `a dialog or full-screen route on top is not beside a list`() {
        assertFalse(isListPaneBesideDetail(listOf(list, detail, null), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
        assertFalse(isListPaneBesideDetail(emptyList(), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
    }

    @Test
    fun `an extra pane takes the list's place`() {
        // Two partitions: the extra pane and the detail it came from; the list is hidden.
        assertFalse(isListPaneBesideDetail(listOf(list, detail, extra), maxHorizontalPartitions = 2, maxVerticalPartitions = 1))
    }

    @Test
    fun `pane roles are read from the list-detail metadata`() {
        assertEquals(list, listDetailPaneRole(ListDetailSceneStrategy.listPane()))
        assertEquals(detail, listDetailPaneRole(ListDetailSceneStrategy.detailPane()))
        assertEquals(extra, listDetailPaneRole(ListDetailSceneStrategy.extraPane()))
        assertNull(listDetailPaneRole(adaptiveDialog()))
        assertNull(listDetailPaneRole(emptyMap()))
    }
}
