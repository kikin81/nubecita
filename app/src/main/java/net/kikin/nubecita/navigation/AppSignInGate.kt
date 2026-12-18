package net.kikin.nubecita.navigation

import androidx.compose.runtime.MutableState
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.PushGuard
import net.kikin.nubecita.core.common.navigation.SignInLauncher
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.common.navigation.TargetStack
import net.kikin.nubecita.core.common.navigation.isGuestAccessible
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.login.api.Login
import kotlin.time.Duration.Companion.minutes

/** The action a guest's sign-in will finish, and when it was asked for. */
@Serializable
internal data class PendingSignIn(
    val action: PendingAction,
    val trigger: SignInTrigger,
    val requestedAtMillis: Long,
)

/**
 * Starts sign-in over what a guest is browsing and finishes what they tapped
 * once they are signed in.
 *
 * - [request] remembers one [PendingSignIn], replacing any other, and opens
 *   `Login` on the outer stack, where it is drawn over the screen beneath.
 * - As the [PushGuard] of both stacks, it turns a guest's push of a private
 *   route into `request(Open(route, stack))`, so the route is not opened.
 * - [onSessionState] runs the pending action when the reader is signed in,
 *   once, unless it is older than [MaxAge].
 * - [onLoginClosed] drops it when the login screen is closed while still
 *   signed out.
 *
 * The pending action lives in [pending], which `MainNavigation` saves, so it
 * survives the process being killed while the browser is open.
 */
internal class AppSignInGate(
    private val navigator: Navigator,
    private val deepLinkRouter: DeepLinkRouter,
    private val sessionState: () -> SessionState,
    private val pending: MutableState<PendingSignIn?>,
    private val now: () -> Long = System::currentTimeMillis,
) : SignInLauncher,
    PushGuard {
    override fun request(
        action: PendingAction,
        trigger: SignInTrigger,
    ) {
        pending.value = PendingSignIn(action = action, trigger = trigger, requestedAtMillis = now())
        // A double tap must not stack a second login screen.
        if (navigator.backStack.lastOrNull() != Login) navigator.goTo(Login)
    }

    override fun mayPush(
        key: NavKey,
        stack: TargetStack,
    ): Boolean {
        // Loading counts as signed in: nothing pushes before the first state, and
        // a session that turns out to exist must not be asked to sign in.
        if (sessionState() != SessionState.SignedOut || key.isGuestAccessible) return true
        request(PendingAction.Open(route = key, stack = stack), key.signInTrigger())
        return false
    }

    /** Called with every session state. Finishes the pending action once signed in. */
    fun onSessionState(state: SessionState) {
        if (state !is SessionState.SignedIn) return
        val signIn = pending.value ?: return
        pending.value = null
        if (now() - signIn.requestedAtMillis > MaxAge.inWholeMilliseconds) return
        when (val action = signIn.action) {
            is PendingAction.Open ->
                when (action.stack) {
                    TargetStack.Outer -> navigator.goTo(action.route)
                    // The shell owns its stacks; it drains the router onto the active tab.
                    TargetStack.Shell -> deepLinkRouter.tryPublish(action.route)
                }
            // Nothing asks for these yet: post and follow actions start sign-in
            // in later changes, together with the code that finishes them.
            PendingAction.None,
            is PendingAction.Like,
            is PendingAction.Repost,
            is PendingAction.Bookmark,
            is PendingAction.Follow,
            -> Unit
        }
    }

    /** Called when `Login` leaves the outer stack. Closing it while signed out drops the action. */
    fun onLoginClosed() {
        if (sessionState() == SessionState.SignedOut) pending.value = null
    }

    companion object {
        /** A pending action older than this is dropped instead of run. */
        val MaxAge = 30.minutes
    }
}

/** What the analytics `trigger` reports for a guest's push of [this] private route. */
internal fun NavKey.signInTrigger(): SignInTrigger =
    when {
        this is ComposerRoute && replyToUri != null -> SignInTrigger.Reply
        this is ComposerRoute && quotePostUri != null -> SignInTrigger.Quote
        this is ComposerRoute -> SignInTrigger.Compose
        else -> SignInTrigger.Other
    }
