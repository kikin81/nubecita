package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Starts sign-in or account creation from anywhere a guest is offered it: the
 * in-place sign-in prompts, the Feed top bar, a screen's "signed-in only"
 * state, and any account action a guest taps. One seam, so every "Sign in"
 * behaves the same.
 *
 * Provided by `:app`'s `MainNavigation`, above both `NavDisplay`s. The app's
 * implementation keeps the [PendingAction] and finishes it once the reader is
 * signed in.
 */
interface SignInLauncher {
    /**
     * Open the login screen over what the reader is browsing and remember
     * [action], replacing any action already pending. [trigger] says what
     * started it, for analytics.
     */
    fun request(
        action: PendingAction,
        trigger: SignInTrigger,
    )

    /** Open the login screen with nothing to finish afterwards. */
    fun signIn() = request(PendingAction.None, SignInTrigger.Other)

    /**
     * Start account creation. Today this opens the login screen too, whose
     * "Create account" action starts sign-up: the screen that begins an OAuth
     * flow has to be on the stack to finish it.
     */
    fun createAccount() = signIn()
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
    override fun request(
        action: PendingAction,
        trigger: SignInTrigger,
    ) = Unit
}
