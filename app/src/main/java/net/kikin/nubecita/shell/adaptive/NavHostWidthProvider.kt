package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import net.kikin.nubecita.core.common.navigation.LocalNavHostWidth

private const val UNMEASURED = -1

/**
 * Measures the area it is given and provides its width as [LocalNavHostWidth]
 * to [content]. `MainShell` wraps its inner `NavDisplay` in it, so a route can
 * tell whether it is drawn full-screen (its width equals the host's) or in
 * something narrower, such as the adaptive dialog card.
 *
 * The width comes from `onSizeChanged`, so a route that measures itself the
 * same way gets both widths from the same layout pass (see [LocalNavHostWidth]).
 * It is kept in pixels and converted with the current density during
 * composition, so a density change with no change in pixels still yields the
 * right dp. [Dp.Unspecified] until the first measure. Only the readers of
 * [LocalNavHostWidth] recompose when it changes (the local is not static).
 */
@Composable
internal fun NavHostWidthProvider(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(UNMEASURED) }
    val width = if (widthPx == UNMEASURED) Dp.Unspecified else with(LocalDensity.current) { widthPx.toDp() }
    Box(modifier = modifier.onSizeChanged { size -> widthPx = size.width }) {
        CompositionLocalProvider(LocalNavHostWidth provides width) {
            content()
        }
    }
}
