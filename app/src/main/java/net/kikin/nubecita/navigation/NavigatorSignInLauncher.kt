package net.kikin.nubecita.navigation

import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.SignInLauncher
import net.kikin.nubecita.feature.login.api.Login

/**
 * Opens the login screen on the outer stack, above whatever the guest is
 * browsing, so Back from it returns there. When sign-in completes,
 * `SessionRouter` removes `Login` and keeps the rest of the stack.
 */
internal class NavigatorSignInLauncher(
    private val navigator: Navigator,
) : SignInLauncher {
    override fun signIn() {
        // A double tap must not stack a second login screen.
        if (navigator.backStack.lastOrNull() != Login) navigator.goTo(Login)
    }

    override fun createAccount() = signIn()
}
