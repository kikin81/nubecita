package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.contains
import androidx.window.core.layout.WindowSizeClass
import net.kikin.nubecita.core.common.navigation.AdaptiveDialogKey
import net.kikin.nubecita.core.common.navigation.AdaptiveSheetKey
import net.kikin.nubecita.shell.listDetailPaneRole
import net.kikin.nubecita.shell.panesSplitAtHinge

/**
 * Entry decorator that keeps a route without a second pane (Bookmarks, Feeds, a new chat)
 * on the left page of a device held like a book, next to the navigation rail, so none of its
 * text lies on the fold (nubecita-96l4.2.2). In every other posture it adds nothing.
 *
 * The list-detail scaffold and the dialog scenes keep their own entries off the fold.
 */
@Composable
internal fun rememberOnePageNavEntryDecorator(): NavEntryDecorator<NavKey> =
    remember {
        NavEntryDecorator { entry ->
            val isExpanded =
                currentWindowAdaptiveInfoV2()
                    .windowSizeClass
                    .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
            // One call of Content() for both cases: unfolding turns a full screen into a card,
            // and a second call would start without what the user had in the first.
            val insets = if (fillsTheWindow(entry.metadata, isExpanded)) rightPageInsets() else WindowInsets(0)
            Box(Modifier.windowInsetsPadding(insets), propagateMinConstraints = true) { entry.Content() }
        }
    }

/** Whether an entry with this [metadata] is drawn across the whole window, not in a pane, card or sheet. */
internal fun fillsTheWindow(
    metadata: Map<String, Any>,
    isExpanded: Boolean,
): Boolean =
    listDetailPaneRole(metadata) == null &&
        AdaptiveSheetKey !in metadata &&
        !(isExpanded && AdaptiveDialogKey in metadata)

/** The window from the fold to its right edge, or nothing when the panes don't split at the fold. */
@Composable
private fun rightPageInsets(): WindowInsets {
    val posture = currentWindowAdaptiveInfoV2().windowPosture
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    if (!panesSplitAtHinge(posture, with(density) { windowWidth.toDp() }, density)) return WindowInsets(0)
    return WindowInsets(
        right =
            windowWidth -
                posture.separatingVerticalHingeBounds
                    .single()
                    .left
                    .toInt(),
    )
}
