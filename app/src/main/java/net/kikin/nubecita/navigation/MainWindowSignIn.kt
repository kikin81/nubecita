package net.kikin.nubecita.navigation

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Carries a guest's tap from an extra window to the main one, which signs them in and
 * finishes it. Holds the last request until the main window is there to collect it.
 */
@Singleton
class MainWindowSignIn
    @Inject
    constructor() {
        private val channel = Channel<SignInRequest>(Channel.CONFLATED)

        /** Collected by the main window only. */
        val requests: Flow<SignInRequest> = channel.receiveAsFlow()

        fun ask(
            action: PendingAction,
            trigger: SignInTrigger,
        ) {
            channel.trySend(SignInRequest(action, trigger))
        }
    }

data class SignInRequest(
    val action: PendingAction,
    val trigger: SignInTrigger,
)
