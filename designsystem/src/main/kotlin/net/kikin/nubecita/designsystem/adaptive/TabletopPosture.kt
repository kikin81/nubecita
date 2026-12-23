@file:OptIn(ExperimentalMediaQueryApi::class)

package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.mediaQuery

/**
 * True while the window is folded into tabletop posture (hinge horizontal,
 * half opened).
 *
 * Call this in composition and pass the result down. Do not call `mediaQuery`
 * inside a `Grid(config = { ... })` block: that block runs in the measure
 * pass, where composition locals cannot be read.
 *
 * `LocalUiMediaScope` only has a value when
 * `ComposeUiFlags.isMediaQueryIntegrationEnabled` was set before the
 * ComposeView root composed, and reading it otherwise throws.
 * `NubecitaApplication` sets the flag, but instrumented tests boot
 * `HiltTestApplication` instead (see `HiltTestRunner`), so
 * `MarketingScreenshotJourney` opens the video player with the flag off. Hence
 * the guard: with the integration off the posture is unknown and callers keep
 * their flat layout rather than crashing.
 *
 * Stateless content and previews take the posture as a parameter instead of
 * calling this themselves.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
@ReadOnlyComposable
fun isTabletopPosture(): Boolean {
    if (!ComposeUiFlags.isMediaQueryIntegrationEnabled) return false
    return queryTabletopPosture()
}

/**
 * The posture query itself, with no guard: it needs a `LocalUiMediaScope` in
 * scope and throws without one. Production code calls [isTabletopPosture].
 * This exists for previews and screenshot fixtures, which provide their own
 * scope (a preview `UiMediaScope`) while the global flag stays off.
 */
@Composable
@ReadOnlyComposable
fun queryTabletopPosture(): Boolean = mediaQuery { windowPosture.isTabletop }
