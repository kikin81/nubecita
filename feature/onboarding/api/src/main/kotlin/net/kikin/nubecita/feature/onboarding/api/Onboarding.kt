package net.kikin.nubecita.feature.onboarding.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.GuestAccessible

/**
 * Navigation 3 destination key for the first-launch onboarding flow.
 *
 * Lives in `:feature:onboarding:api` so the outer-nav decision in
 * `MainActivity` can depend on the key alone — never on
 * `:feature:onboarding:impl`. Reached only when
 * `UserPreferencesRepository.hasSeenOnboarding` is `false` AND the user
 * is signed out. Every exit marks the intro seen; `SessionRouter` reacts
 * to the flag and moves to the shell, keeping a `Login` the "Sign in"
 * exit pushed above the intro, so that exit lands on `[Main, Login]`.
 *
 * Carries no arguments today; if a per-user onboarding variant is ever
 * introduced, the consumer-side `hiltViewModel()` call site will need to
 * switch to assisted injection.
 */
@Serializable data object Onboarding : NavKey, GuestAccessible
