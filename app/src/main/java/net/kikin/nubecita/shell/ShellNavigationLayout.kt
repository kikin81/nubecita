package net.kikin.nubecita.shell

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldDefaults
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldDestinationItem
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.layout.calculateThreePaneScaffoldValue
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType

/**
 * The navigation the shell shows beside the inner `NavDisplay`, from the navigation
 * suite's default for the window ([defaultLayoutType]).
 *
 * - Picture-in-Picture: none.
 * - On XR, where the default is a bottom bar: rail-style items in the spatial capsule
 *   on a tab root or beside a list, none on a sub-route alone.
 * - Where the default is a bottom bar only because the window is short (it is at
 *   least 600dp wide, [isWideWindow], and not in tabletop posture: a phone in
 *   landscape, a short desktop window): the rail, on tab roots and sub-routes alike.
 *   Height is the scarce dimension there and a bar would take a fifth of it; the
 *   icon-only rail fits beside one or two panes.
 * - Where the default is a bottom bar otherwise (a compact-width window, or
 *   [isTabletop] posture, whose hinge splits the screen above the bar): a tab root
 *   gets the short bottom bar. A sub-route filling the content area alone, as on a
 *   phone, gets none, so it has the whole screen. A sub-route in the detail pane
 *   beside its list ([isListPaneBeside]) keeps the bar: the list is still on screen,
 *   and without it the other tabs could not be reached until the detail was closed.
 * - A drawer becomes a rail (five destinations do not need a permanent drawer).
 * - Anything else (the rail at Medium and Expanded widths) is kept.
 */
internal fun navigationSuiteLayoutType(
    defaultLayoutType: NavigationSuiteType,
    isTopLevel: Boolean,
    isListPaneBeside: Boolean,
    isInPip: Boolean,
    isXr: Boolean,
    isWideWindow: Boolean,
    isTabletop: Boolean,
): NavigationSuiteType {
    val keepsNavigation = isTopLevel || isListPaneBeside
    return when {
        isInPip -> NavigationSuiteType.None
        isXr && defaultLayoutType == NavigationSuiteType.NavigationBar ->
            if (keepsNavigation) NavigationSuiteType.NavigationRail else NavigationSuiteType.None
        defaultLayoutType == NavigationSuiteType.NavigationBar && isWideWindow && !isTabletop ->
            NavigationSuiteType.NavigationRail
        defaultLayoutType == NavigationSuiteType.NavigationBar ->
            if (keepsNavigation) NavigationSuiteType.ShortNavigationBarCompact else NavigationSuiteType.None
        defaultLayoutType == NavigationSuiteType.NavigationDrawer -> NavigationSuiteType.NavigationRail
        else -> defaultLayoutType
    }
}

/**
 * Whether the top of [paneRoles] is a detail (or extra) pane shown with the list pane
 * still on screen, as the list-detail scene would lay it out.
 *
 * [paneRoles] is the active tab's segment of the back stack, bottom to top, with each
 * entry's [listDetailPaneRole] (`null` for an entry without pane metadata). This
 * repeats the scene's own steps (`ListDetailSceneStrategy.calculateScene` and
 * `ThreePaneScaffoldScene`, adaptive-navigation3 1.3.0) with the same inputs, so it
 * cannot disagree with what is on screen: the scene is built from the unbroken run of
 * pane entries at the top of the stack, and its panes come from
 * [calculateThreePaneScaffoldValue] over that run with the directive's
 * [maxHorizontalPartitions] and [maxVerticalPartitions] and the default adapt strategies, which is what
 * `MainShell` gives `rememberListDetailSceneStrategy`. Every entry in the app uses the
 * default scene key, so the run is not split by key.
 *
 * `false` when the top entry is not a pane (a dialog route, a full-screen route) or is
 * itself the list.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun isListPaneBesideDetail(
    paneRoles: List<ThreePaneScaffoldRole?>,
    maxHorizontalPartitions: Int,
    maxVerticalPartitions: Int,
): Boolean {
    val top = paneRoles.lastOrNull() ?: return false
    if (top == ListDetailPaneScaffoldRole.List) return false
    val run = paneRoles.takeLastWhile { it != null }.filterNotNull()
    val scaffoldValue =
        calculateThreePaneScaffoldValue(
            maxHorizontalPartitions = maxHorizontalPartitions,
            adaptStrategies = ListDetailPaneScaffoldDefaults.adaptStrategies(),
            destinationHistory = run.map { ThreePaneScaffoldDestinationItem<Any>(it) },
            maxVerticalPartitions = maxVerticalPartitions,
        )
    return scaffoldValue[ListDetailPaneScaffoldRole.List] != PaneAdaptedValue.Hidden
}

/**
 * The entry the Full Space workspace shows in its list panel: the first list among
 * [paneRoles], the active tab's segment of the back stack with each entry's
 * [listDetailPaneRole]. `null` when the segment has no list, and so no workspace.
 *
 * Unlike the list-detail scene, a route without a pane role on top does not hide the list:
 * the list has a panel of its own, and the route takes the main one. So does a second list, such
 * as the account's own profile opened from a notification.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun workspaceListIndex(paneRoles: List<ThreePaneScaffoldRole?>): Int? = paneRoles.indexOf(ListDetailPaneScaffoldRole.List).takeIf { it >= 0 }

/**
 * The pane an entry asks for through `ListDetailSceneStrategy.listPane()`,
 * `detailPane()` or `extraPane()` metadata, or `null` when it has none.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun listDetailPaneRole(metadata: Map<String, Any>): ThreePaneScaffoldRole? = metadata[PaneRoleKey]?.let { PaneRoleByClass[it.javaClass] }

// The metadata key and value classes are internal to adaptive-navigation3, so read
// them off samples of the public builders instead of hard-coding them.
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val PaneRoleKey: String = ListDetailSceneStrategy.listPane().keys.single()

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val PaneRoleByClass: Map<Class<out Any>, ThreePaneScaffoldRole> =
    mapOf(
        ListDetailSceneStrategy
            .listPane()
            .values
            .single()
            .javaClass to ListDetailPaneScaffoldRole.List,
        ListDetailSceneStrategy
            .detailPane()
            .values
            .single()
            .javaClass to ListDetailPaneScaffoldRole.Detail,
        ListDetailSceneStrategy
            .extraPane()
            .values
            .single()
            .javaClass to ListDetailPaneScaffoldRole.Extra,
    )
