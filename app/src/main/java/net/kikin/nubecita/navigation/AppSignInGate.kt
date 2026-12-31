package net.kikin.nubecita.navigation

import androidx.compose.runtime.MutableState
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.analytics.VisibleScreen
import net.kikin.nubecita.analytics.toAnalyticsScreenOrNull
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.SignInPromptShown
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.PushGuard
import net.kikin.nubecita.core.common.navigation.SignInAttribution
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
 *   The login screen is the ask, so it logs `sign_in_prompt`; an in-place
 *   prompt logs its own through [promptShown], once per screen visit, and
 *   its button calls [signIn], which logs nothing more. Each writes the
 *   trigger to [attribution] for the login screen's own events.
 * - As the [PushGuard] of both stacks, it turns a guest's push of a private
 *   route into `request(Open(route, stack))`, so the route is not opened.
 * - [onSessionState] runs the pending action when the reader is signed in,
 *   once, unless it is older than [MaxAge]: it opens a pending route itself
 *   and hands every action but [PendingAction.None] to [resume], which keeps
 *   the new-account welcome away and writes a like, repost, bookmark or follow.
 * - An extra window hands all of this to the main one ([signInInMainWindow]),
 *   whose gate takes it up with [signInFor]; nothing is pending in the extra one.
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
    private val resume: (PendingAction) -> Unit,
    private val analytics: AnalyticsClient,
    private val attribution: SignInAttribution,
    private val visibleScreen: VisibleScreen,
    /** Set in an extra window: the browser returns to the main one, so sign-in runs there. */
    private val signInInMainWindow: ((PendingAction, SignInTrigger) -> Unit)? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : SignInLauncher,
    PushGuard {
    /** The visit [promptedThisVisit] belongs to. */
    private var promptVisit = -1

    /** In-place prompts already logged on the current screen visit. */
    private val promptedThisVisit = mutableSetOf<SignInTrigger>()

    init {
        // Restored after the process was killed with the browser open: the
        // login screen that finishes the redirect still reports this trigger.
        pending.value?.let { attribution.trigger = it.trigger }
    }

    override fun request(
        action: PendingAction,
        trigger: SignInTrigger,
    ) {
        logPrompt(trigger)
        open(action, trigger)
    }

    override fun promptShown(trigger: SignInTrigger) {
        if (promptVisit != visibleScreen.visit) {
            promptVisit = visibleScreen.visit
            promptedThisVisit.clear()
        }
        if (promptedThisVisit.add(trigger)) logPrompt(trigger)
    }

    override fun signIn(trigger: SignInTrigger) = open(PendingAction.None, trigger)

    /** Signs in for a guest who tapped [action] in another window, which has logged the prompt. */
    fun signInFor(
        action: PendingAction,
        trigger: SignInTrigger,
    ) = open(action, trigger)

    private fun open(
        action: PendingAction,
        trigger: SignInTrigger,
    ) {
        if (signInInMainWindow != null) {
            signInInMainWindow(action, trigger)
            return
        }
        pending.value = PendingSignIn(action = action, trigger = trigger, requestedAtMillis = now())
        attribution.trigger = trigger
        // A double tap must not stack a second login screen.
        if (navigator.backStack.lastOrNull() != Login) navigator.goTo(Login)
    }

    private fun logPrompt(trigger: SignInTrigger) {
        val surface = visibleScreen.current?.toAnalyticsScreenOrNull()?.screenName ?: SURFACE_UNKNOWN
        analytics.log(SignInPromptShown(trigger = trigger.value, surface = surface))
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
        val action = signIn.action
        if (action is PendingAction.Open) {
            when (action.stack) {
                TargetStack.Outer -> navigator.goTo(action.route)
                // The shell owns its stacks; it drains the router onto the active tab.
                TargetStack.Shell -> deepLinkRouter.tryPublish(action.route)
            }
        }
        // A menu action asks for an account but promises nothing to finish.
        if (action != PendingAction.None) resume(action)
    }

    /** Called when `Login` leaves the outer stack. Closing it while signed out drops the action. */
    fun onLoginClosed() {
        if (sessionState() == SessionState.SignedOut) pending.value = null
    }

    companion object {
        /** A pending action older than this is dropped instead of run. */
        val MaxAge = 30.minutes

        /** The `source_surface` of a prompt on a route with no screen name. */
        const val SURFACE_UNKNOWN = "other"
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
