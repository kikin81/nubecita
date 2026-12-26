package net.kikin.nubecita.navigation

import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.Main
import net.kikin.nubecita.Splash
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.onboarding.api.Onboarding
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * The `app-splash-routing` table, one row per scenario, including the redirect
 * that arrives after the app was killed in the browser: `MainActivity` adds a
 * `Login` before publishing it, and the router keeps that `Login` above the
 * shell it establishes.
 */
internal class SessionRouterTest {
    private val signedIn = SessionState.SignedIn(handle = "alice.test", did = "did:plc:alice")
    private val viewer = MediaViewerRoute(postUri = "at://did:plc:x/app.bsky.feed.post/1", imageIndex = 0)

    private class Row(
        val name: String,
        val start: List<NavKey>,
        /** Earlier states fed first (with the intro seen), to set the router's memory. */
        val before: List<SessionState> = emptyList(),
        val state: SessionState,
        val introSeen: Boolean = true,
        val expected: List<NavKey>,
        val change: SessionChange = SessionChange.None,
    )

    private val table =
        listOf(
            Row("Loading takes no action", listOf(Splash), state = SessionState.Loading, expected = listOf(Splash)),
            Row("SignedIn on cold start", listOf(Splash), state = signedIn, expected = listOf(Main()), change = SessionChange.Restored),
            Row("SignedOut on cold start with the intro seen", listOf(Splash), state = SessionState.SignedOut, expected = listOf(Main())),
            Row(
                "SignedOut on first launch",
                listOf(Splash),
                state = SessionState.SignedOut,
                introSeen = false,
                expected = listOf(Onboarding),
            ),
            Row(
                "intro's Browse first / Skip: the flag flips",
                listOf(Onboarding),
                before = listOf(SessionState.SignedOut),
                state = SessionState.SignedOut,
                expected = listOf(Main()),
            ),
            Row(
                "intro's Sign in: Login pushed above the intro, then the flag flips",
                listOf(Onboarding, Login),
                before = listOf(SessionState.SignedOut),
                state = SessionState.SignedOut,
                expected = listOf(Main(), Login),
            ),
            Row(
                "a redirect after the app was killed: Login added during Loading, kept above the new shell",
                listOf(Splash, Login),
                state = SessionState.SignedOut,
                expected = listOf(Main(), Login),
            ),
            Row(
                "a redirect after the app was killed, then the sign-in it finishes",
                listOf(Main(), Login),
                before = listOf(SessionState.SignedOut),
                state = signedIn,
                expected = listOf(Main()),
                change = SessionChange.SignedIn,
            ),
            Row(
                "a redirect for a reader who turns out signed in: no login screen",
                listOf(Splash, Login),
                state = signedIn,
                expected = listOf(Main()),
                change = SessionChange.Restored,
            ),
            Row(
                "a guest sitting on the login screen",
                listOf(Main(), Login),
                before = listOf(SessionState.SignedOut),
                state = SessionState.SignedOut,
                expected = listOf(Main(), Login),
            ),
            Row(
                "sign-in from the login screen over the shell",
                listOf(Main(), Login),
                before = listOf(SessionState.SignedOut),
                state = signedIn,
                expected = listOf(Main()),
                change = SessionChange.SignedIn,
            ),
            Row(
                "sign-in with other screens above the shell",
                listOf(Main(), viewer, Login),
                before = listOf(SessionState.SignedOut),
                state = signedIn,
                expected = listOf(Main(), viewer),
                change = SessionChange.SignedIn,
            ),
            Row(
                "a repeated SignedIn emission",
                listOf(Main(), viewer),
                before = listOf(signedIn),
                state = signedIn,
                expected = listOf(Main(), viewer),
            ),
            Row(
                "sign-out mid-session: a fresh shell",
                listOf(Main()),
                before = listOf(signedIn),
                state = SessionState.SignedOut,
                expected = listOf(Main(session = 1)),
                change = SessionChange.Ended,
            ),
            Row(
                "expiry with a screen above the shell",
                listOf(Main(session = 3), viewer),
                before = listOf(signedIn),
                state = SessionState.SignedOut,
                expected = listOf(Main(session = 4)),
                change = SessionChange.Ended,
            ),
            Row(
                "a Loading between SignedIn and SignedOut still ends the session",
                listOf(Main()),
                before = listOf(signedIn, SessionState.Loading),
                state = SessionState.SignedOut,
                expected = listOf(Main(session = 1)),
                change = SessionChange.Ended,
            ),
        )

    @TestFactory
    fun routingTable(): List<DynamicTest> =
        table.map { row ->
            DynamicTest.dynamicTest(row.name) {
                val stack = row.start.toMutableList()
                val router = SessionRouter(stack)
                row.before.forEach { router.onState(it, introSeen = true) }

                val change = router.onState(row.state, row.introSeen)

                assertEquals(row.expected, stack, "stack")
                assertEquals(row.change, change, "change")
            }
        }

    @Test
    fun signingInKeepsTheSameShellEntry() {
        val shell = Main()
        val stack = mutableListOf<NavKey>(shell, Login)
        val router = SessionRouter(stack)
        router.onState(SessionState.SignedOut, introSeen = true)

        router.onState(signedIn, introSeen = true)

        // Only Login went; the Main entry was never removed and re-added.
        assertSame(shell, stack.single())
    }

    @Test
    fun theStackIsNeverEmptiedMidChange() {
        val sizes = mutableListOf<Int>()
        val stack =
            object : java.util.ArrayList<NavKey>(listOf(Main(), viewer)) {
                override fun removeAt(index: Int): NavKey = super.removeAt(index).also { sizes += size }
            }
        val router = SessionRouter(stack)
        router.onState(signedIn, introSeen = true)

        router.onState(SessionState.SignedOut, introSeen = true)

        // The outer NavDisplay throws on an empty stack, so the new shell goes in first.
        assert(sizes.none { it == 0 }) { "stack emptied during the reset: $sizes" }
        assertEquals(listOf<NavKey>(Main(session = 1)), stack)
    }
}
