package net.kikin.nubecita.shell.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import net.kikin.nubecita.core.common.navigation.LocalTabReTapSignal
import net.kikin.nubecita.designsystem.adaptive.detailPlaceholder
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspace
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.shell.listDetailPaneRole
import net.kikin.nubecita.shell.workspaceListIndex

/**
 * Full Space on Android XR: the active tab's list in a panel of its own, and whatever is on top
 * of the tab's stack in the main panel, or the list's placeholder when nothing is.
 *
 * Declines (`null`) outside Full Space, so Home Space, phones, foldables and tablets keep the
 * list-detail scene that follows it in `NavDisplay`'s `sceneStrategies`.
 *
 * [companion] is the third panel, when there is one: it stays the same whatever is open.
 *
 * It keeps the workspace for a route without pane metadata (Settings, the composer) too. Declining
 * there would give the main panel its Home Space width back; at that width
 * [AdaptiveDialogSceneStrategy] takes the route and puts the workspace under it, the panel shrinks,
 * and the dialog strategy lets go of the route again.
 *
 * Unlike the list-detail scene this one is not wrapped in [ActiveTabScopedSceneStrategy]:
 * [Scene.previousEntries] has to be counted against the whole stack, because `NavDisplay` pops one
 * entry for each one missing from it. The library's scene does its own popping instead.
 */
internal class SpatialWorkspaceSceneStrategy<T : Any>(
    private val isSpatialUiEnabled: Boolean,
    private val workspace: SpatialWorkspaceState,
    private val companion: NavEntry<T>? = null,
    private val activeTabKey: () -> T,
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        if (!isSpatialUiEnabled) return null
        val tab = activeTabSegment(entries, activeTabKey())
        val list = workspaceListIndex(tab.map { listDetailPaneRole(it.metadata) })?.let(tab::get) ?: return null
        return SpatialWorkspaceScene(
            workspace = workspace,
            list = list,
            main = tab.last().takeIf { it !== list },
            companion = companion,
            placeholder = detailPlaceholder(list.metadata),
            previousEntries = entries.dropLast(1),
        )
    }
}

/** See [SpatialWorkspaceSceneStrategy]. A data class, as the [Scene] contract asks for equality. */
internal data class SpatialWorkspaceScene<T : Any>(
    val workspace: SpatialWorkspaceState,
    val list: NavEntry<T>,
    val main: NavEntry<T>?,
    val companion: NavEntry<T>?,
    val placeholder: (@Composable () -> Unit)?,
    override val previousEntries: List<NavEntry<T>>,
) : Scene<T> {
    // One key for every tab and every route: a new one would rebuild the panels.
    override val key: Any = SpatialWorkspaceKey

    // Without the companion, which is not on the back stack.
    override val entries: List<NavEntry<T>> = listOfNotNull(list, main)

    override val content: @Composable () -> Unit = {
        SpatialWorkspace(
            state = workspace,
            mainContentKey = main?.contentKey,
            listContentKey = list.contentKey,
            listPanel = { list.Content() },
            companionPanel =
                companion?.let {
                    {
                        // Tapping a tab again scrolls that tab's list, not the companion's.
                        CompositionLocalProvider(LocalTabReTapSignal provides NoTabReTap) { it.Content() }
                    }
                },
        ) {
            if (main != null) main.Content() else placeholder?.invoke()
        }
    }
}

private data object SpatialWorkspaceKey

private val NoTabReTap: SharedFlow<Unit> = MutableSharedFlow()
