package net.kikin.nubecita.core.auth

import io.github.kikin81.atproto.oauth.AtOAuth
import io.github.kikin81.atproto.oauth.OAuthSignupNotSupportedException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.common.session.SessionClearable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Unit tests for [DefaultAuthRepository] focused on the sign-out
 * lifecycle hook into [SessionClearable] consumers.
 */
internal class DefaultAuthRepositoryTest {
    @Test
    fun `signOut calls clearSession on every session-clearable before atOAuth logout`() =
        runTest {
            val clearableA = CountingClearable()
            val clearableB = CountingClearable()
            val atOAuth =
                mockk<AtOAuth>(relaxed = true) {
                    // Snapshot the clearable call counts at the moment logout() executes
                    // so we can assert clearSession() was called BEFORE atOAuth.logout().
                    coEvery { logout() } answers {
                        clearableA.logoutInvokedAtCount = clearableA.callCount.get()
                        clearableB.logoutInvokedAtCount = clearableB.callCount.get()
                    }
                }
            val sessionStateProvider = mockk<SessionStateProvider>(relaxed = true)
            val repo =
                repository(
                    atOAuth = atOAuth,
                    sessionStateProvider = sessionStateProvider,
                    sessionClearables = setOf(clearableA, clearableB),
                )

            val result = repo.signOut()

            assertTrue(result.isSuccess, "signOut MUST surface success when atOAuth.logout succeeds")
            assertEquals(
                1,
                clearableA.callCount.get(),
                "Each SessionClearable MUST be cleared exactly once",
            )
            assertEquals(1, clearableB.callCount.get())
            // logoutInvokedAtCount captures callCount at the moment logout() ran.
            // A value of 1 means clearSession() had already been called before logout.
            assertEquals(
                1,
                clearableA.logoutInvokedAtCount,
                "clearSession MUST be called BEFORE atOAuth.logout",
            )
            assertEquals(1, clearableB.logoutInvokedAtCount)
            coVerify(exactly = 1) { atOAuth.logout() }
        }

    @Test
    fun `signOut surfaces failure from atOAuth logout but still clears sessions`() =
        runTest {
            val clearable = CountingClearable()
            val failure = IllegalStateException("revocation rejected")
            val atOAuth =
                mockk<AtOAuth> {
                    coEvery { logout() } throws failure
                }
            val sessionStateProvider = mockk<SessionStateProvider>(relaxed = true)
            val repo =
                repository(
                    atOAuth = atOAuth,
                    sessionStateProvider = sessionStateProvider,
                    sessionClearables = setOf(clearable),
                )

            val result = repo.signOut()

            assertTrue(result.isFailure, "atOAuth.logout failure MUST surface as Result.failure")
            assertEquals(failure, result.exceptionOrNull())
            assertEquals(
                1,
                clearable.callCount.get(),
                "SessionClearable MUST still be cleared even when logout fails — " +
                    "the user signaled intent to sign out",
            )
        }

    @Test
    fun `a sign-out ends the session without the session-ended notice`() =
        runTest {
            val notice = SessionEndNotice()
            // The notice is told before logout(), which is when the store can publish SignedOut.
            val atOAuth = mockk<AtOAuth> { coEvery { logout() } answers { notice.onSessionEnded() } }

            repository(atOAuth = atOAuth, sessionEndNotice = notice).signOut()

            assertFalse(notice.pending.value)
        }

    @Test
    fun `a failed sign-out still signed in leaves the next ending unexplained`() =
        runTest {
            val notice = SessionEndNotice()
            val atOAuth = mockk<AtOAuth> { coEvery { logout() } throws IllegalStateException("offline") }
            val signedIn = mockk<SessionStateProvider>(relaxed = true)
            every { signedIn.state } returns MutableStateFlow(SessionState.SignedIn(handle = "alice.test", did = "did:plc:alice"))

            repository(atOAuth = atOAuth, sessionStateProvider = signedIn, sessionEndNotice = notice).signOut()
            notice.onSessionEnded()

            assertTrue(notice.pending.value, "an expiry after a failed sign-out is still an expiry")
        }

    @Test
    fun `completeLogin records the login timestamp for session-loss telemetry`() =
        runTest {
            val timestamps = RecordingLoginTimestampStore()
            val repo =
                repository(
                    atOAuth = mockk(relaxed = true),
                    loginTimestamps = timestamps,
                )

            val result = repo.completeLogin("app.nubecita:/oauth-redirect?code=x")

            assertTrue(result.isSuccess)
            assertEquals(listOf(NOW_MILLIS), timestamps.recorded)
        }

    @Test
    fun `completeLogin failure records no login timestamp`() =
        runTest {
            val timestamps = RecordingLoginTimestampStore()
            val atOAuth =
                mockk<AtOAuth> {
                    coEvery { completeLogin(any()) } throws IllegalStateException("exchange failed")
                }
            val repo = repository(atOAuth = atOAuth, loginTimestamps = timestamps)

            val result = repo.completeLogin("app.nubecita:/oauth-redirect?code=x")

            assertTrue(result.isFailure)
            assertTrue(timestamps.recorded.isEmpty())
        }

    @Test
    fun `a failing timestamp write must not fail an otherwise successful login`() =
        runTest {
            val timestamps =
                RecordingLoginTimestampStore(onRecord = { throw IOException("disk full") })
            val repo = repository(atOAuth = mockk(relaxed = true), loginTimestamps = timestamps)

            val result = repo.completeLogin("app.nubecita:/oauth-redirect?code=x")

            assertTrue(result.isSuccess, "telemetry persistence is best-effort — login MUST still succeed")
        }

    @Test
    fun `beginSignup pins bsky_social with the prompt=create gate and returns its URL`() =
        runTest {
            val url = "https://bsky.social/oauth/authorize?client_id=x&request_uri=urn:x"
            val atOAuth =
                mockk<AtOAuth> {
                    coEvery { beginSignup(authServer = "bsky.social", requirePromptCreateSupport = true) } returns url
                }

            val result = repository(atOAuth = atOAuth).beginSignup()

            assertEquals(url, result.getOrNull())
            coVerify(exactly = 1) { atOAuth.beginSignup(authServer = "bsky.social", requirePromptCreateSupport = true) }
        }

    @Test
    fun `beginSignup network failure is returned as a failure`() =
        runTest {
            val atOAuth = mockk<AtOAuth> { coEvery { beginSignup(any(), any()) } throws IOException("offline") }

            val result = repository(atOAuth = atOAuth).beginSignup()

            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun `beginSignup keeps OAuthSignupNotSupportedException intact`() =
        runTest {
            val notSupported =
                OAuthSignupNotSupportedException(
                    authServerUrl = "https://bsky.social",
                    advertisedPromptValues = listOf("login"),
                )
            val atOAuth = mockk<AtOAuth> { coEvery { beginSignup(any(), any()) } throws notSupported }

            val result = repository(atOAuth = atOAuth).beginSignup()

            assertSame(notSupported, result.exceptionOrNull())
        }

    private fun repository(
        atOAuth: AtOAuth,
        sessionStateProvider: SessionStateProvider = mockk(relaxed = true),
        sessionClearables: Set<SessionClearable> = emptySet(),
        loginTimestamps: LoginTimestampStore = RecordingLoginTimestampStore(),
        sessionEndNotice: SessionEndNotice = SessionEndNotice(),
    ) = DefaultAuthRepository(
        atOAuth = atOAuth,
        sessionStateProvider = sessionStateProvider,
        sessionClearables = sessionClearables,
        loginTimestamps = loginTimestamps,
        clock =
            object : Clock {
                override fun now(): Instant = Instant.fromEpochMilliseconds(NOW_MILLIS)
            },
        sessionEndNotice = sessionEndNotice,
    )

    private class RecordingLoginTimestampStore(
        private val onRecord: () -> Unit = {},
    ) : LoginTimestampStore {
        val recorded = mutableListOf<Long>()

        override suspend fun record(epochMillis: Long) {
            onRecord()
            recorded += epochMillis
        }

        override suspend fun lastLoginEpochMillis(): Long? = recorded.lastOrNull()
    }

    private companion object {
        const val NOW_MILLIS = 1_720_000_000_000L
    }

    private class CountingClearable : SessionClearable {
        val callCount = AtomicInteger(0)

        @Volatile
        var logoutInvokedAtCount: Int = 0

        override suspend fun clearSession() {
            callCount.incrementAndGet()
        }
    }
}
