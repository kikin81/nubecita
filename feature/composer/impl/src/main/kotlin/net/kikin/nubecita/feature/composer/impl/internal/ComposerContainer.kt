package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/**
 * Whether the composer is drawn inside a container (the adaptive dialog card,
 * or an extra pane) rather than as a full-screen route.
 *
 * It is in a container when it is narrower than the route area the shell gives
 * it ([hostWidth], `LocalNavHostWidth`). The window is the wrong yardstick: from
 * 600dp `MainShell` keeps the navigation rail beside sub-routes, so a
 * full-screen composer is narrower than the window. The 1dp slack absorbs
 * pixel-to-dp rounding between the two measurements.
 *
 * An unspecified [hostWidth] is never a container: outside `MainShell` (the
 * outer shell, previews) the composer is full-screen.
 *
 * In a container the composer's overlays stay inside it (pickers as centered
 * popups, the drafts list as a page); full-screen they are sheets and a
 * regular alert dialog.
 */
internal fun composerInContainer(
    containerWidth: Dp,
    hostWidth: Dp,
): Boolean = hostWidth.isSpecified && containerWidth < hostWidth - 1.dp
