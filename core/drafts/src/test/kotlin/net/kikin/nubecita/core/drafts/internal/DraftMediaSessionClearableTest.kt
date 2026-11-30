package net.kikin.nubecita.core.drafts.internal

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

internal class DraftMediaSessionClearableTest {
    private val images = mockk<DraftImageStore>(relaxed = true)
    private val repository = mockk<DefaultDraftRepository>(relaxed = true)
    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.test", did = "did:plc:me"))

    private fun clearable() =
        DraftMediaSessionClearable(
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state = session

                    override suspend fun refresh() = Unit
                },
            imageStore = images,
            repository = repository,
        )

    @Test
    fun `sign-out removes the account's draft images and what was listed`() =
        runTest {
            clearable().clearSession()

            coVerify(exactly = 1) { images.clearAccount("did:plc:me") }
            verify(exactly = 1) { repository.forget() }
        }

    @Test
    fun `with nobody signed in only the listing is forgotten`() =
        runTest {
            session.value = SessionState.SignedOut

            clearable().clearSession()

            coVerify(exactly = 0) { images.clearAccount(any()) }
            verify(exactly = 1) { repository.forget() }
        }

    @Test
    fun `a store failure doesn't stop the sign-out`() =
        runTest {
            coEvery { images.clearAccount(any()) } throws IOException("disk")

            clearable().clearSession()

            verify(exactly = 1) { repository.forget() }
        }

    @Test
    fun `cancellation is not swallowed`() =
        runTest {
            coEvery { images.clearAccount(any()) } throws CancellationException("cancelled")

            assertThrows<CancellationException> { clearable().clearSession() }
        }
}
