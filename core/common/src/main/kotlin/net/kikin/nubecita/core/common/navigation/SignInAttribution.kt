package net.kikin.nubecita.core.common.navigation

import javax.inject.Inject
import javax.inject.Singleton

/**
 * What asked for the latest sign-in, so the login screen can report it on
 * `login_redirect_launched` and `login`.
 *
 * The app's sign-in gate writes it on every request and again when its saved
 * pending action is restored after the process was killed. Nothing clears it:
 * the session turns signed-in before the login screen reports `login`, and the
 * next sign-in always comes through the gate and overwrites it.
 */
@Singleton
class SignInAttribution
    @Inject
    constructor() {
        @Volatile
        var trigger: SignInTrigger? = null
    }
