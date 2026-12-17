package net.kikin.nubecita.core.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class SignInsTest {
    private val signedIn = SessionState.SignedIn(handle = "reader.test", did = "did:plc:reader")

    @Test
    fun `a guest signing in emits once`() =
        runTest(UnconfinedTestDispatcher()) {
            val state = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val count = countSignIns(state)

            state.value = SessionState.Loading
            state.value = signedIn

            assertEquals(1, count())
        }

    @Test
    fun `a signed-in cold start does not emit`() =
        runTest(UnconfinedTestDispatcher()) {
            val state = MutableStateFlow<SessionState>(SessionState.Loading)
            val count = countSignIns(state)

            state.value = signedIn

            assertEquals(0, count())
        }

    @Test
    fun `a sign-out does not emit, and the next sign-in does`() =
        runTest(UnconfinedTestDispatcher()) {
            val state = MutableStateFlow<SessionState>(signedIn)
            val count = countSignIns(state)

            state.value = SessionState.SignedOut
            assertEquals(0, count())
            state.value = signedIn
            assertEquals(1, count())
        }

    private fun TestScope.countSignIns(state: StateFlow<SessionState>): () -> Int {
        var count = 0
        val provider =
            object : SessionStateProvider {
                override val state: StateFlow<SessionState> = state

                override suspend fun refresh() = Unit
            }
        backgroundScope.launch { provider.signIns().collect { count++ } }
        return { count }
    }
}
