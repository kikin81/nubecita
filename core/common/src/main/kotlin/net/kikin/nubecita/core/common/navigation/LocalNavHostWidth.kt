package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp

/**
 * The width `MainShell`'s inner `NavDisplay` gives a full-screen route: the
 * window minus the navigation rail, where one is shown.
 *
 * A screen compares its own width against this to tell whether it is drawn
 * full-screen or inside something narrower (an adaptive dialog card, an extra
 * pane). Comparing against the window would be wrong: from 600dp the rail stays
 * beside sub-routes, so a full-screen route is narrower than the window.
 *
 * [Dp.Unspecified] outside `MainShell` (the outer shell, previews), which
 * readers treat as "full-screen".
 *
 * `compositionLocalOf` (not static) so a width change recomposes only the
 * readers, not everything under the provider. Allowlisted in `.editorconfig`'s
 * `compose_allowed_composition_locals`.
 */
val LocalNavHostWidth: ProvidableCompositionLocal<Dp> = compositionLocalOf { Dp.Unspecified }
