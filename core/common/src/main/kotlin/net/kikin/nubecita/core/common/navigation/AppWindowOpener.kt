package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavKey

/** Opens another window of the app, on one screen. This window stays as it is. */
fun interface AppWindowOpener {
    fun open(route: NavKey)
}

/**
 * The [AppWindowOpener] of this window, provided by `:app` above both `NavDisplay`s. Null where
 * a second window has no room to be useful, as on an ordinary phone: offer nothing there.
 * Allowlisted in `.editorconfig`'s `compose_allowed_composition_locals`.
 */
@Suppress("ktlint:compose:compositionlocal-allowlist")
val LocalAppWindowOpener: ProvidableCompositionLocal<AppWindowOpener?> = staticCompositionLocalOf { null }
