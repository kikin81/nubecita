package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
     * A tap on something that needs an account: open the login screen over
     * what the reader is browsing and remember [action], replacing any action
     * already pending. The login screen is the ask, so this reports a sign-in
     * prompt for [trigger].
     */
    fun request(
        action: PendingAction,
        trigger: SignInTrigger,
    )

    /**
     * An in-place prompt for [trigger] came into view. Reported once per
     * prompt per screen visit; [ReportSignInPrompt] calls this.
     */
    fun promptShown(trigger: SignInTrigger)

    /**
     * "Sign in" on an in-place prompt for [trigger]: open the login screen
     * with nothing to finish afterwards. The prompt already reported itself,
     * so this reports nothing more.
     */
    fun signIn(trigger: SignInTrigger)

    /**
     * Start account creation. Today this opens the login screen too, whose
     * "Create account" action starts sign-up: the screen that begins an OAuth
     * flow has to be on the stack to finish it.
     */
    fun createAccount(trigger: SignInTrigger) = signIn(trigger)
}

/**
 * Reports that the in-place sign-in prompt for [trigger] is on screen. Place
 * it beside the prompt. The launcher logs each trigger once per screen visit,
 * so a prompt that recomposes, or scrolls out and back in, is still one.
 */
@Composable
fun ReportSignInPrompt(trigger: SignInTrigger) {
    val launcher = LocalSignInLauncher.current
    LaunchedEffect(launcher, trigger) { launcher.promptShown(trigger) }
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

    override fun promptShown(trigger: SignInTrigger) = Unit

    override fun signIn(trigger: SignInTrigger) = Unit
}
