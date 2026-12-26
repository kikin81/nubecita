package net.kikin.nubecita.navigation

import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.Main
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.onboarding.api.Onboarding

/**
 * Decides the outer back stack from the session state and whether the intro
 * has been seen. `MainActivity` feeds it every change and does what
 * [onState] returns; the stack edits themselves happen here.
 *
 * | Change | Outer stack |
 * |---|---|
 * | `Loading` | unchanged |
 * | `SignedOut` on first launch | `[Onboarding]` |
 * | `SignedOut` with the intro seen | `[Main]`, keeping a `Login` already there |
 * | `SignedOut` with `Main` already on the stack | unchanged (a guest on `[Main, Login]` stays) |
 * | `SignedIn → SignedOut` (sign-out or expiry) | a **fresh** `[Main(session + 1)]` |
 * | `SignedIn` with `Main` on the stack | `Login` and `Onboarding` removed, everything else kept |
 * | `SignedIn` without `Main` | `[Main]` |
 *
 * Every rule is idempotent: a repeated state changes nothing.
 *
 * Guest → signed-in keeps the shell; signed-in → guest replaces it. The
 * asymmetry is deliberate: a guest's tabs hold nothing private, while the
 * ended session's tabs may hold a chat thread that Back must never reach.
 */
internal class SessionRouter(
    private val backStack: MutableList<NavKey>,
) {
    /** The last state that was not `Loading`; null until the first one. */
    private var lastResolved: SessionState? = null

    fun onState(
        session: SessionState,
        introSeen: Boolean,
    ): SessionChange {
        if (session is SessionState.Loading) return SessionChange.None
        val previous = lastResolved
        lastResolved = session
        return when (session) {
            SessionState.SignedOut -> {
                if (previous is SessionState.SignedIn) {
                    val current = backStack.firstNotNullOfOrNull { it as? Main }
                    replaceWith(listOf(Main(session = (current?.session ?: 0) + 1)))
                    SessionChange.Ended
                } else {
                    routeSignedOut(introSeen)
                    SessionChange.None
                }
            }
            is SessionState.SignedIn -> {
                routeSignedIn()
                when (previous) {
                    is SessionState.SignedIn -> SessionChange.None
                    SessionState.SignedOut -> SessionChange.SignedIn
                    else -> SessionChange.Restored
                }
            }
            SessionState.Loading -> SessionChange.None
        }
    }

    private fun routeSignedOut(introSeen: Boolean) {
        if (backStack.any { it is Main }) return
        replaceWith(
            if (introSeen) {
                // A Login already on the stack is the intro's "Sign in" (or a redirect
                // arriving first); keep it above the shell so Back from it is browsing.
                listOf(Main()) + backStack.filterIsInstance<Login>().take(1)
            } else {
                listOf(Onboarding)
            },
        )
    }

    private fun routeSignedIn() {
        if (backStack.none { it is Main }) {
            replaceWith(listOf(Main()))
        } else {
            replaceWith(backStack.filterNot { it == Login || it == Onboarding })
        }
    }

    /**
     * Makes the stack equal [target] while touching only what differs: the
     * entries both share at the bottom stay the same entries, so `Main` keeps
     * its state when only screens above it go.
     */
    private fun replaceWith(target: List<NavKey>) {
        if (backStack == target) return
        val keep = backStack.zip(target).takeWhile { (a, b) -> a == b }.size
        // Add before removing, so the stack is never empty in between (the outer
        // NavDisplay rejects an empty stack).
        backStack.addAll(target.drop(keep))
        repeat(backStack.size - target.size) { backStack.removeAt(keep) }
    }
}

/** What a session change means beyond the stack, for the caller's side effects. */
internal enum class SessionChange {
    None,

    /** The app started with a session already there. */
    Restored,

    /** A guest signed in. */
    SignedIn,

    /** A session ended (sign-out or expiry). */
    Ended,
}
