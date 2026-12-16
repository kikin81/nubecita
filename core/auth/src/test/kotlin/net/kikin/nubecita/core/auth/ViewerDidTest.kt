package net.kikin.nubecita.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the two projection helpers against all three session states.
 *
 * The case that matters is [SessionState.Loading]: it has no viewer DID, like
 * a signed-out reader, but it is what a signed-in reader's cold start looks
 * like, so it must not count as a guest.
 */
internal class ViewerDidTest {
    @Test
    fun `a signed-out reader is a guest with no did`() {
        val provider = provider(SessionState.SignedOut)

        assertTrue(provider.viewerIsGuest)
        assertNull(provider.viewerDidOrNull)
    }

    @Test
    fun `a loading session is not a guest even though it has no did`() {
        val provider = provider(SessionState.Loading)

        assertFalse(provider.viewerIsGuest)
        assertNull(provider.viewerDidOrNull)
    }

    @Test
    fun `a signed-in reader is not a guest and has a did`() {
        val provider = provider(SessionState.SignedIn(handle = "reader.test", did = "did:plc:reader"))

        assertFalse(provider.viewerIsGuest)
        assertEquals("did:plc:reader", provider.viewerDidOrNull)
    }

    private fun provider(initial: SessionState): SessionStateProvider =
        object : SessionStateProvider {
            override val state: StateFlow<SessionState> = MutableStateFlow(initial)

            override suspend fun refresh() = Unit
        }
}
