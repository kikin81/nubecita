package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata

/**
 * Tags a tab's root `entry` as the list pane, with [detailPlaceholder] beside it until the tab
 * opens a `detailPane()` entry.
 *
 * Use it instead of `ListDetailSceneStrategy.listPane()`: that one keeps its placeholder to
 * itself, and the Full Space workspace on Android XR, which draws the two panes as separate
 * panels, needs it too. With the library's builder the main panel would be blank there.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun nubecitaListPane(detailPlaceholder: @Composable () -> Unit): Map<String, Any> =
    ListDetailSceneStrategy.listPane(detailPlaceholder = { detailPlaceholder() }) +
        metadata { put(DetailPlaceholderKey, detailPlaceholder) }

/** The placeholder a [nubecitaListPane] entry was tagged with, or `null`. */
fun detailPlaceholder(metadata: Map<String, Any>): (@Composable () -> Unit)? = metadata[DetailPlaceholderKey]

private object DetailPlaceholderKey : NavMetadataKey<@Composable () -> Unit>
