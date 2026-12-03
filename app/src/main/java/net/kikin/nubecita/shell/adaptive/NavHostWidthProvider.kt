package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import net.kikin.nubecita.core.common.navigation.LocalNavHostWidth

/**
 * Measures the area it is given and provides its width as [LocalNavHostWidth]
 * to [content]. `MainShell` wraps its inner `NavDisplay` in it, so a route can
 * tell whether it is drawn full-screen (its width equals the host's) or in
 * something narrower, such as the adaptive dialog card.
 *
 * The width is [Dp.Unspecified] until the first measure. Only the readers of
 * [LocalNavHostWidth] recompose when it changes (the local is not static).
 */
@Composable
internal fun NavHostWidthProvider(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    var width by remember { mutableStateOf(Dp.Unspecified) }
    Box(
        modifier =
            modifier.onSizeChanged { size ->
                width = with(density) { size.width.toDp() }
            },
    ) {
        CompositionLocalProvider(LocalNavHostWidth provides width) {
            content()
        }
    }
}
