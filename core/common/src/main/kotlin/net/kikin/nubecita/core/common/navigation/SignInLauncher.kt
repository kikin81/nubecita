package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Starts sign-in or account creation from anywhere a guest is offered it: the
 * in-place sign-in prompts, the Feed top bar, a screen's "signed-in only"
 * state. One seam, so every "Sign in" button behaves the same and the
 * behaviour can grow (a pending action to finish after sign-in) in one place.
 *
 * Provided by `:app`'s `MainNavigation`, above both `NavDisplay`s.
 */
interface SignInLauncher {
    /** Open the login screen. */
    fun signIn()

    /**
     * Start account creation. Today this opens the login screen too, whose
     * "Create account" action starts sign-up: the screen that begins an OAuth
     * flow has to be on the stack to finish it.
     */
    fun createAccount()
}

/**
 * The [SignInLauncher] for this composition. Defaults to one that does
 * nothing, so previews and screenshot fixtures render without a provider;
 * the app always provides the real one. Allowlisted in `.editorconfig`'s
 * `compose_allowed_composition_locals`.
 */
@Suppress("ktlint:compose:compositionlocal-allowlist")
val LocalSignInLauncher: ProvidableCompositionLocal<SignInLauncher> =
    staticCompositionLocalOf { NoOpSignInLauncher }

private object NoOpSignInLauncher : SignInLauncher {
    override fun signIn() = Unit

    override fun createAccount() = Unit
}
