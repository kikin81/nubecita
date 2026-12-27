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
 * Pins which navigation the shell shows (nubecita-3aa1.7, nubecita-3aa1.16): a window
 * at least 600dp wide gets the rail whatever its height, except in tabletop posture,
 * which keeps the bottom bar (beside a detail pane too); a compact-width window gets
 * the bottom bar on a tab root and none on a sub-route; and the pane check that feeds
 * it follows the list-detail scene.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class ShellNavigationLayoutTest {
    private val list = ListDetailPaneScaffoldRole.List
    private val detail = ListDetailPaneScaffoldRole.Detail
    private val extra = ListDetailPaneScaffoldRole.Extra

    private val rail = NavigationSuiteType.NavigationRail
    private val bar = NavigationSuiteType.ShortNavigationBarCompact
    private val none = NavigationSuiteType.None

    private fun layout(
        default: NavigationSuiteType = NavigationSuiteType.NavigationBar,
        isTopLevel: Boolean = false,
        isListPaneBeside: Boolean = false,
        isInPip: Boolean = false,
        isXr: Boolean = false,
        isWideWindow: Boolean = false,
        isTabletop: Boolean = false,
    ) = navigationSuiteLayoutType(default, isTopLevel, isListPaneBeside, isInPip, isXr, isWideWindow, isTabletop)

    // The suite's default is a bottom bar for a compact-height window at any width and
    // for tabletop posture, so every row below starts from NavigationBar.

    @Test
    fun `wide and short, flat - a tab root gets the rail`() {
        assertEquals(rail, layout(isWideWindow = true, isTopLevel = true))
    }

    @Test
    fun `wide and short, flat - a sub-route beside its list gets the rail`() {
        assertEquals(rail, layout(isWideWindow = true, isListPaneBeside = true))
    }

    @Test
    fun `wide and short, flat - a sub-route alone gets the rail`() {
        assertEquals(rail, layout(isWideWindow = true))
    }

    @Test
    fun `wide, tabletop - a tab root gets the short bottom bar`() {
        assertEquals(bar, layout(isWideWindow = true, isTabletop = true, isTopLevel = true))
    }

    @Test
    fun `wide, tabletop - a sub-route beside its list keeps the short bottom bar`() {
        assertEquals(bar, layout(isWideWindow = true, isTabletop = true, isListPaneBeside = true))
    }

    @Test
    fun `wide, tabletop - a sub-route alone gets no navigation`() {
        assertEquals(none, layout(isWideWindow = true, isTabletop = true))
    }

    @Test
    fun `compact width - a tab root gets the short bottom bar`() {
        assertEquals(bar, layout(isTopLevel = true))
    }

    @Test
    fun `compact width - a sub-route gets no navigation`() {
        assertEquals(none, layout())
    }

    @Test
    fun `picture-in-picture hides navigation in every window`() {
        for (wide in listOf(false, true)) {
            for (tabletop in listOf(false, true)) {
                for (default in listOf(NavigationSuiteType.NavigationBar, rail)) {
                    assertEquals(none, layout(default = default, isTopLevel = true, isListPaneBeside = true, isInPip = true, isWideWindow = wide, isTabletop = tabletop))
                    assertEquals(none, layout(default = default, isInPip = true, isWideWindow = wide, isTabletop = tabletop))
                }
            }
        }
    }

    @Test
    fun `a detail beside its list in a compact-width window keeps the short bottom bar`() {
        // Not reachable today (a compact width shows one pane), kept as the rule's edge.
        assertEquals(bar, layout(isListPaneBeside = true))
    }

    @Test
    fun `on XR a detail beside its list keeps rail-style items`() {
        assertEquals(NavigationSuiteType.NavigationRail, layout(isListPaneBeside = true, isXr = true))
        assertEquals(NavigationSuiteType.None, layout(isXr = true))
    }

    @Test
    fun `on XR a wide short panel keeps the XR rule`() {
        assertEquals(rail, layout(isXr = true, isWideWindow = true, isTopLevel = true))
        assertEquals(none, layout(isXr = true, isWideWindow = true))
    }

    @Test
    fun `picture-in-picture hides navigation even beside a list`() {
        assertEquals(NavigationSuiteType.None, layout(isTopLevel = true, isListPaneBeside = true, isInPip = true))
    }

    @Test
    fun `a rail window is unchanged`() {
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

    // The Full Space workspace: the list has a panel of its own, so it is on screen under
    // every route its tab pushes, including one with no pane role.

    @Test
    fun `the workspace keeps the tab's first list whatever is on top`() {
        assertEquals(0, workspaceListIndex(listOf(list)))
        assertEquals(0, workspaceListIndex(listOf(list, detail, detail)))
        assertEquals(0, workspaceListIndex(listOf(list, detail, null)))
    }

    @Test
    fun `a list opened from another list goes to the main panel`() {
        // A "you are verified" notification opens the account's own profile, a list entry.
        assertEquals(0, workspaceListIndex(listOf(list, list)))
        assertEquals(0, workspaceListIndex(listOf(list, detail, list, detail)))
    }

    @Test
    fun `there is no workspace without a list`() {
        assertNull(workspaceListIndex(listOf(detail, null)))
        assertNull(workspaceListIndex(emptyList()))
    }
}
