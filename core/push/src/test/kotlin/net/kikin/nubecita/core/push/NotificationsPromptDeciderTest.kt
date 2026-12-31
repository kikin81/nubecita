package net.kikin.nubecita.core.push

import android.os.Build
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class NotificationsPromptDeciderTest {
    @Test
    fun `the first claim on API 33 prompts and later ones do not`() =
        runTest {
            val store = FakeStore()
            val decider = NotificationsPromptDecider(store, sdkInt = Build.VERSION_CODES.TIRAMISU)

            assertTrue(decider.claimPrompt(alreadyDeclined = false))
            assertFalse(decider.claimPrompt(alreadyDeclined = false), "a declined prompt must not come back on the next sign-in")
            assertEquals(1, store.markShownCalls)
        }

    @Test
    fun `someone who already declined is not asked, now or later`() =
        runTest {
            val store = FakeStore()
            val decider = NotificationsPromptDecider(store, sdkInt = Build.VERSION_CODES.TIRAMISU)

            assertFalse(decider.claimPrompt(alreadyDeclined = true))
            assertFalse(decider.claimPrompt(alreadyDeclined = false))
        }

    @Test
    fun `below API 33 there is no prompt and the gate stays unset for a later OS upgrade`() =
        runTest {
            val store = FakeStore()

            assertFalse(NotificationsPromptDecider(store, sdkInt = Build.VERSION_CODES.S_V2).claimPrompt(alreadyDeclined = false))
            assertFalse(store.shown)
        }

    @Test
    fun `a failed write means no prompt this time, not a crash`() =
        runTest {
            val store = FakeStore(failOnMarkShown = true)

            assertFalse(NotificationsPromptDecider(store, sdkInt = Build.VERSION_CODES.TIRAMISU).claimPrompt(alreadyDeclined = false))
            assertFalse(store.shown, "the next sign-in must get another chance")
        }

    private class FakeStore(
        private val failOnMarkShown: Boolean = false,
    ) : NotificationsPromptShownStore {
        var shown = false
            private set
        var markShownCalls = 0
            private set

        override suspend fun read(): Boolean = shown

        override suspend fun markShown() {
            markShownCalls++
            if (failOnMarkShown) throw IOException("disk full")
            shown = true
        }
    }
}
