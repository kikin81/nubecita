package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.ui.unit.Dp
import net.kikin.nubecita.core.common.navigation.isNarrowerThanNavHost

/**
 * Whether the composer is drawn inside a container (the adaptive dialog card,
 * or an extra pane) rather than as a full-screen route.
 *
 * It is in a container when it is narrower than the route area the shell gives
 * it ([hostWidth], `LocalNavHostWidth`); see [isNarrowerThanNavHost]. The
 * window is the wrong yardstick: from 600dp `MainShell` keeps the navigation
 * rail beside sub-routes, so a full-screen composer is narrower than the window.
 * [containerWidth] must come from `onSizeChanged`, like the host's, so the two
 * are from the same layout pass.
 *
 * Either width unspecified is never a container: not measured yet, or outside
 * `MainShell` (the outer shell, previews), where the composer is full-screen.
 *
 * In a container the composer's overlays stay inside it (pickers as centered
 * popups, the drafts list as a page); full-screen they are sheets and a
 * regular alert dialog.
 */
internal fun composerInContainer(
    containerWidth: Dp,
    hostWidth: Dp,
): Boolean = isNarrowerThanNavHost(ownWidth = containerWidth, hostWidth = hostWidth)
