package net.kikin.nubecita.designsystem.spatial

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SubspaceComposable

/**
 * A [Subspace] that can leave while the activity stays, inside a navigation entry. [content] does not
 * see the entry's `LocalLifecycleOwner`, so give a panel's own content that one back.
 *
 * Subspace takes `LocalLifecycleOwner` for the activity, and only gives the main panel back if that
 * owner is not destroyed. An entry's is, on the way out, and the next full-screen route would have no
 * window to show in.
 *
 * It must not be the activity itself either: Subspace never stops observing it, which keeps everything
 * [content] refers to, ViewModels included, for as long as the activity lives. This owner follows the
 * activity and goes with the Subspace, right after it.
 */
@Composable
internal fun ActivitySubspace(
    content:
        @Composable @SubspaceComposable
        () -> Unit,
) {
    val activityLifecycleOwner = LocalActivity.current as? LifecycleOwner ?: LocalLifecycleOwner.current
    CompositionLocalProvider(LocalLifecycleOwner provides rememberLifecycleOwner(parent = activityLifecycleOwner)) {
        Subspace { content() }
    }
}
