package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified

/**
 * The width `MainShell`'s inner `NavDisplay` gives a full-screen route: the
 * window minus the navigation rail, where one is shown.
 *
 * A screen compares its own width against this ([isNarrowerThanNavHost]) to
 * tell whether it is drawn full-screen or inside something narrower (an
 * adaptive dialog card, an extra pane). Comparing against the window would be
 * wrong: from 600dp the rail stays beside sub-routes, so a full-screen route is
 * narrower than the window.
 *
 * The shell measures it with `onSizeChanged`, and a reader must measure its own
 * width the same way: both callbacks then run in the same layout pass, so the
 * two widths always describe the same frame. Mixing `onSizeChanged` with
 * `BoxWithConstraints` (which sees the new size a frame earlier) makes a
 * full-screen route read as narrower than its host for as long as a resize
 * lasts.
 *
 * [Dp.Unspecified] until measured, and outside `MainShell` (the outer shell,
 * previews), which readers treat as "full-screen".
 *
 * `compositionLocalOf` (not static) so a width change recomposes only the
 * readers, not everything under the provider. Allowlisted in `.editorconfig`'s
 * `compose_allowed_composition_locals`.
 */
val LocalNavHostWidth: ProvidableCompositionLocal<Dp> = compositionLocalOf { Dp.Unspecified }

/**
 * Whether a route [ownWidth] wide is drawn inside something narrower than the
 * area its nav host gives a full-screen route ([hostWidth], [LocalNavHostWidth]).
 * Either width unspecified (not measured yet, or no `MainShell`) means
 * full-screen. The 1dp slack absorbs pixel-to-dp rounding between the two.
 */
fun isNarrowerThanNavHost(
    ownWidth: Dp,
    hostWidth: Dp,
): Boolean = ownWidth.isSpecified && hostWidth.isSpecified && ownWidth < hostWidth - 1.dp
