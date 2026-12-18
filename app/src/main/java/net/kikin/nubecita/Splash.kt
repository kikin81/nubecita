@file:Suppress("ktlint:standard:filename")

package net.kikin.nubecita

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.GuestAccessible

/**
 * Start destination for the back stack on cold start. Renders an empty
 * surface — the system [androidx.core.splashscreen.SplashScreen] sits on
 * top via `setKeepOnScreenCondition` until [SessionStateProvider] resolves.
 * `SessionRouter` then replaces it with [Main], or with `Onboarding` on a
 * signed-out first launch.
 */
@Serializable data object Splash : NavKey, GuestAccessible
