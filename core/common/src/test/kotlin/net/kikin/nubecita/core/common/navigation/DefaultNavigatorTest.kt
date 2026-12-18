package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class DefaultNavigatorTest {
    private val router = DefaultDeepLinkRouter()

    @Test
    fun `closeAndOpenInMainShell pops the outer screen`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.goTo(TestProfile)

        navigator.closeAndOpenInMainShell(TestStart)

        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
    }

    /** With nothing above Main, or after replaceTo(Login), MainShell won't appear: the route would outlive the session. */
    @Test
    fun `closeAndOpenInMainShell at the root holds nothing`() =
        runTest {
            val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)

            navigator.closeAndOpenInMainShell(TestProfile)

            assertNull(withTimeoutOrNull(1) { router.pendingDeepLinks.first() })
        }

    /** MainShell may not be composed while an outer screen covers it, so the route has to wait. */
    @Test
    fun `closeAndOpenInMainShell holds the route for the shell`() =
        runTest {
            val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
            navigator.goTo(TestProfile)

            navigator.closeAndOpenInMainShell(TestProfile)

            assertSame(TestProfile, router.pendingDeepLinks.first())
        }

    @Test
    fun `goTo pushes nothing the push guard refuses`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        val asked = mutableListOf<Pair<NavKey, TargetStack>>()
        navigator.setPushGuard { key, stack ->
            asked += key to stack
            false
        }

        navigator.goTo(TestProfile)

        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
        assertEquals(listOf<Pair<NavKey, TargetStack>>(TestProfile to TargetStack.Outer), asked)
    }

    @Test
    fun `goTo pushes again once the push guard is removed`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.setPushGuard { _, _ -> false }

        navigator.setPushGuard(null)
        navigator.goTo(TestProfile)

        assertEquals(listOf<NavKey>(TestStart, TestProfile), navigator.backStack.toList())
    }

    @Test
    fun `back stack starts with the injected start destination`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)

        assertEquals(1, navigator.backStack.size)
        assertSame(TestStart, navigator.backStack.first())
    }

    @Test
    fun `goTo appends to the top of the stack`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)

        navigator.goTo(TestProfile)

        assertEquals(listOf<NavKey>(TestStart, TestProfile), navigator.backStack.toList())
    }

    @Test
    fun `goBack pops the top of the stack`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.goTo(TestProfile)

        navigator.goBack()

        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
    }

    @Test
    fun `goBack never empties the stack`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)

        // Single-entry stack: goBack must NOT pop the last entry. The outer
        // NavDisplay requires >= 1 entry, and a double-pop (an effect-driven
        // goBack racing the NavDisplay back handler, or a rapid double back)
        // would otherwise crash it with "NavDisplay backstack cannot be empty"
        // (nubecita-yqva). At the root, the platform's back handling takes over.
        navigator.goBack()
        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())

        // A second (racing) goBack is still a safe no-op — the stack stays put.
        navigator.goBack()
        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
    }

    @Test
    fun `replaceTo clears the stack and pushes the key`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.goTo(TestProfile)
        navigator.goTo(TestSettings)

        navigator.replaceTo(TestStart)

        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
    }

    @Test
    fun `replaceTo is idempotent when the same key is already the sole entry`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.replaceTo(TestProfile)
        val firstReference = navigator.backStack.toList()

        navigator.replaceTo(TestProfile)

        // Same key; the no-op guard prevents the clear+re-add cycle so any
        // destination-scoped state (rememberSaveable, ViewModel) is preserved.
        assertEquals(firstReference, navigator.backStack.toList())
    }

    @Test
    fun `replaceTo with a different key still clears even if the previous top matches`() {
        val navigator = DefaultNavigator(start = TestStart, deepLinkRouter = router)
        navigator.goTo(TestProfile) // stack: [TestStart, TestProfile]

        navigator.replaceTo(TestStart)

        // The guard only fires when the back stack is a SINGLE entry equal to
        // the target — a multi-entry stack with the target on top must still
        // reset down to a single entry. Verifies the guard isn't over-eager.
        assertEquals(listOf<NavKey>(TestStart), navigator.backStack.toList())
    }
}

private data object TestStart : NavKey

private data object TestProfile : NavKey

private data object TestSettings : NavKey
