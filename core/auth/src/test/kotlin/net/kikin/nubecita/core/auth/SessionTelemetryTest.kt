package net.kikin.nubecita.core.auth

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.AuthKeysetRegenerated
import net.kikin.nubecita.core.analytics.ClientAuthRegime
import net.kikin.nubecita.core.analytics.RefreshErrorDetail
import net.kikin.nubecita.core.analytics.SessionClearReason
import net.kikin.nubecita.core.analytics.SessionClearTelemetryLost
import net.kikin.nubecita.core.analytics.SessionCleared
import net.kikin.nubecita.core.analytics.SessionIdentityMissing
import net.kikin.nubecita.core.analytics.SessionReadError
import net.kikin.nubecita.core.analytics.SessionReadErrorCause
import net.kikin.nubecita.core.analytics.SessionReadErrorTerminal
import net.kikin.nubecita.core.analytics.TokenRequestPath
import net.kikin.nubecita.core.logging.CrashReporter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.security.GeneralSecurityException
import kotlin.time.Clock
import kotlin.time.Instant

class SessionTelemetryTest {
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val analytics = mockk<AnalyticsClient>(relaxed = true)

    private val nowMillis = 1_720_000_000_000L
    private val fixedClock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(nowMillis)
        }

    private val pendingStore = FakeSessionClearPendingStore()

    private fun telemetry(
        lastLoginEpochMillis: Long? = null,
        forensics: RefreshForensics = FakeRefreshForensics(emptyMap()),
        clearPending: SessionClearPendingStore = pendingStore,
    ) = SessionTelemetry(
        crashReporter = crashReporter,
        analytics = analytics,
        loginTimestamps = FakeLoginTimestampStore(lastLoginEpochMillis),
        clock = fixedClock,
        refreshForensics = forensics,
        clearPending = clearPending,
    )

    @Test
    fun `onSessionClearing marks the clear as pending so process death still leaves a trace`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")

            telemetry().onSessionClearing(marker)

            assertEquals(SessionClearReason.InvalidGrant, pendingStore.pendingReason())
        }

    @Test
    fun `onSessionCleared drops the pending marker once the loss is recorded`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val telemetry = telemetry()
            telemetry.onSessionClearing(marker)

            telemetry.onSessionCleared(marker)

            assertNull(pendingStore.pendingReason(), "a recorded clear must not be re-reported on the next launch")
        }

    @Test
    fun `onSessionClearAborted drops the marker so an uncommitted wipe is never reported`() =
        runTest {
            val telemetry = telemetry()
            telemetry.onSessionClearing(
                markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh"),
            )

            telemetry.onSessionClearAborted()

            assertNull(pendingStore.pendingReason(), "a wipe that never committed must not look like a logout")
        }

    @Test
    fun `onSessionClearAborted survives an unwritable marker store`() =
        runTest {
            telemetry(clearPending = ThrowingSessionClearPendingStore).onSessionClearAborted()
        }

    @Test
    fun `reportLostClearTelemetry recovers a clear whose telemetry never ran`() =
        runTest {
            // The process died between the wipe and recordException: the session
            // is gone and nothing was reported. The marker is the only evidence.
            val telemetry = telemetry()
            telemetry.onSessionClearing(
                markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh"),
            )

            telemetry.reportLostClearTelemetry()

            verify { crashReporter.setCustomKey("session_clear_reason", "invalid_grant") }
            verify { crashReporter.recordException(ofType(SessionClearTelemetryLostException::class)) }
            verify { analytics.log(SessionClearTelemetryLost(reason = SessionClearReason.InvalidGrant)) }
        }

    @Test
    fun `reportLostClearTelemetry consumes the marker so it reports exactly once`() =
        runTest {
            val telemetry = telemetry()
            telemetry.onSessionClearing(
                markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh"),
            )

            telemetry.reportLostClearTelemetry()
            telemetry.reportLostClearTelemetry()

            verify(exactly = 1) { crashReporter.recordException(ofType(SessionClearTelemetryLostException::class)) }
        }

    @Test
    fun `reportLostClearTelemetry reports nothing when no clear is pending`() =
        runTest {
            telemetry().reportLostClearTelemetry()

            verify(exactly = 0) { crashReporter.recordException(any()) }
            verify(exactly = 0) { analytics.log(any()) }
        }

    @Test
    fun `reportLostClearTelemetry survives an unreadable marker store`() =
        runTest {
            val telemetry = telemetry(clearPending = ThrowingSessionClearPendingStore)

            telemetry.reportLostClearTelemetry()

            verify(exactly = 0) { crashReporter.recordException(any()) }
        }

    @Test
    fun `clear from the SDK refresh path buckets as invalid_grant with days_since_login`() =
        runTest {
            val twoDaysMillis = 2L * 24 * 60 * 60 * 1000
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")

            telemetry(lastLoginEpochMillis = nowMillis - twoDaysMillis).onSessionCleared(marker)

            verify { crashReporter.setCustomKey("session_clear_reason", "invalid_grant") }
            verify { crashReporter.recordException(marker) }
            verify { analytics.log(SessionCleared(reason = SessionClearReason.InvalidGrant, daysSinceLogin = 2)) }
        }

    @Test
    fun `clear attaches exact days_since_login and the refresh forensics before recording`() =
        runTest {
            val twoDaysMillis = 2L * 24 * 60 * 60 * 1000
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val forensics = FakeRefreshForensics(mapOf("last_lost_refresh_caller" to "dm_poll"))

            telemetry(lastLoginEpochMillis = nowMillis - twoDaysMillis, forensics = forensics).onSessionCleared(marker)

            verifyOrder {
                crashReporter.setCustomKey("days_since_login", "2")
                crashReporter.setCustomKey("last_lost_refresh_caller", "dm_poll")
                crashReporter.recordException(marker)
            }
        }

    @Test
    fun `the session_cleared event says which route the clearing refresh took and how the client was registered`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val forensics =
                FakeRefreshForensics(
                    mapOf("clearing_refresh_path" to "mediated", "clearing_client_auth" to "confidential"),
                )

            telemetry(forensics = forensics).onSessionCleared(marker)

            verify {
                analytics.log(
                    SessionCleared(
                        reason = SessionClearReason.InvalidGrant,
                        daysSinceLogin = null,
                        tokenPath = TokenRequestPath.Mediated,
                        clientAuth = ClientAuthRegime.Confidential,
                    ),
                )
            }
        }

    @Test
    fun `the session_cleared event says why the server ended the session`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val forensics = FakeRefreshForensics(mapOf("clearing_refresh_detail" to "refresh_token_replayed"))

            telemetry(forensics = forensics).onSessionCleared(marker)

            verify {
                analytics.log(
                    SessionCleared(
                        reason = SessionClearReason.InvalidGrant,
                        daysSinceLogin = null,
                        errorDetail = RefreshErrorDetail.RefreshTokenReplayed,
                    ),
                )
            }
        }

    @Test
    fun `a clear with no clearing refresh carries neither`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val forensics = FakeRefreshForensics(mapOf("clearing_refresh_path" to "none", "clearing_client_auth" to "none"))

            telemetry(forensics = forensics).onSessionCleared(marker)

            verify { analytics.log(SessionCleared(reason = SessionClearReason.InvalidGrant, daysSinceLogin = null)) }
        }

    @Test
    fun `a throwing refresh forensics read still records the clear`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.DpopAuthProvider", "failRefresh")
            val forensics =
                object : RefreshForensics {
                    override suspend fun clearKeys(): Map<String, String> = throw IllegalStateException("prefs unreadable")
                }

            telemetry(forensics = forensics).onSessionCleared(marker)

            verify { crashReporter.setCustomKey("days_since_login", "unknown") }
            verify { crashReporter.recordException(marker) }
        }

    @Test
    fun `clear from AtOAuth logout buckets as user_sign_out`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.AtOAuth", "logout")

            telemetry(lastLoginEpochMillis = nowMillis).onSessionCleared(marker)

            verify { analytics.log(SessionCleared(reason = SessionClearReason.UserSignOut, daysSinceLogin = 0)) }
        }

    @Test
    fun `clear from an unrecognized call site buckets as unknown and omits days when no timestamp`() =
        runTest {
            val marker = markerWithStack("com.example.SomethingElse", "run")

            telemetry(lastLoginEpochMillis = null).onSessionCleared(marker)

            verify { analytics.log(SessionCleared(reason = SessionClearReason.Unknown, daysSinceLogin = null)) }
        }

    @Test
    fun `future login timestamp clamps days_since_login to zero`() =
        runTest {
            val marker = markerWithStack("io.github.kikin81.atproto.oauth.AtOAuth", "logout")

            telemetry(lastLoginEpochMillis = nowMillis + 60_000).onSessionCleared(marker)

            verify { analytics.log(SessionCleared(reason = SessionClearReason.UserSignOut, daysSinceLogin = 0)) }
        }

    @Test
    fun `read error maps IOException to io and preserves the cause for the non-fatal`() {
        val cause = IOException("simulated")

        telemetry().onSessionReadError(cause)

        verify { analytics.log(SessionReadError(cause = SessionReadErrorCause.Io)) }
        verify { crashReporter.recordException(match { it is SessionReadFailedException && it.cause === cause }) }
    }

    @Test
    fun `read error maps GeneralSecurityException to security`() {
        telemetry().onSessionReadError(GeneralSecurityException("simulated"))

        verify { analytics.log(SessionReadError(cause = SessionReadErrorCause.Security)) }
    }

    @Test
    fun `read error maps SerializationException to serialization`() {
        telemetry().onSessionReadError(SerializationException("simulated"))

        verify { analytics.log(SessionReadError(cause = SessionReadErrorCause.Serialization)) }
    }

    @Test
    fun `a throwing crash reporter never propagates out of any telemetry method`() =
        runTest {
            every { crashReporter.recordException(any()) } throws RuntimeException("crashlytics not initialized")

            telemetry().onSessionCleared(markerWithStack("com.example.X", "run"))
            telemetry().onSessionReadError(IOException("simulated"))
            telemetry().onKeysetRegenerated(GeneralSecurityException("simulated"))
        }

    @Test
    fun `a throwing analytics client never propagates`() =
        runTest {
            every { analytics.log(any()) } throws IllegalStateException("analytics backend down")

            telemetry().onSessionCleared(markerWithStack("com.example.X", "run"))
            telemetry().onSessionReadError(IOException("simulated"))
            telemetry().onKeysetRegenerated(GeneralSecurityException("simulated"))
        }

    @Test
    fun `a throwing login-timestamp read never propagates out of onSessionCleared`() =
        runTest {
            val telemetry =
                SessionTelemetry(
                    crashReporter = crashReporter,
                    analytics = analytics,
                    loginTimestamps = ThrowingLoginTimestampStore,
                    clock = fixedClock,
                    refreshForensics = FakeRefreshForensics(emptyMap()),
                    clearPending = pendingStore,
                )

            telemetry.onSessionCleared(markerWithStack("com.example.X", "run"))
        }

    @Test
    fun `cancellation propagates out of onSessionCleared untouched`() =
        runTest {
            val telemetry =
                SessionTelemetry(
                    crashReporter = crashReporter,
                    analytics = analytics,
                    loginTimestamps = CancellingLoginTimestampStore,
                    clock = fixedClock,
                    refreshForensics = FakeRefreshForensics(emptyMap()),
                    clearPending = pendingStore,
                )

            val thrown =
                runCatching { telemetry.onSessionCleared(markerWithStack("com.example.X", "run")) }
                    .exceptionOrNull()
            assertTrue(thrown is CancellationException, "expected CancellationException, got $thrown")
        }

    @Test
    fun `terminal read-error exhaustion records a grouped non-fatal and the terminal event`() {
        val cause = GeneralSecurityException("keystore still unavailable")

        telemetry().onSessionReadErrorTerminal(cause)

        verify {
            crashReporter.recordException(
                match { it is SessionReadTerminalException && it.cause === cause },
            )
        }
        verify { analytics.log(SessionReadErrorTerminal(cause = SessionReadErrorCause.Security)) }
    }

    @Test
    fun `keyset regeneration records a grouped non-fatal and the analytics event`() {
        val cause = GeneralSecurityException("corrupted keyset")

        telemetry().onKeysetRegenerated(cause)

        verify { crashReporter.recordException(match { it is AuthKeysetRegeneratedException && it.cause === cause }) }
        verify { analytics.log(AuthKeysetRegenerated) }
    }

    @Test
    fun `a session stuck without identity records a grouped non-fatal and the event`() {
        telemetry().onSessionIdentityMissing(didPresent = true, handlePresent = false, pdsPresent = false)

        verify { crashReporter.setCustomKey("session_identity_did_present", "true") }
        verify { crashReporter.setCustomKey("session_identity_handle_present", "false") }
        verify { crashReporter.recordException(match { it is SessionIdentityMissingException }) }
        verify { analytics.log(SessionIdentityMissing(didPresent = true, handlePresent = false, pdsPresent = false)) }
    }

    private fun markerWithStack(
        className: String,
        methodName: String,
    ): SessionClearedException =
        SessionClearedException().apply {
            stackTrace =
                arrayOf(
                    StackTraceElement(
                        "net.kikin.nubecita.core.auth.EncryptedOAuthSessionStore",
                        "clear",
                        "EncryptedOAuthSessionStore.kt",
                        1,
                    ),
                    StackTraceElement(className, methodName, "${className.substringAfterLast('.')}.kt", 1),
                )
        }
}

private class FakeLoginTimestampStore(
    private val value: Long?,
) : LoginTimestampStore {
    override suspend fun record(epochMillis: Long) = Unit

    override suspend fun lastLoginEpochMillis(): Long? = value
}

private object ThrowingLoginTimestampStore : LoginTimestampStore {
    override suspend fun record(epochMillis: Long) = Unit

    override suspend fun lastLoginEpochMillis(): Long? = throw IllegalStateException("prefs unreadable")
}

private object CancellingLoginTimestampStore : LoginTimestampStore {
    override suspend fun record(epochMillis: Long) = Unit

    override suspend fun lastLoginEpochMillis(): Long? = throw CancellationException("scope cancelled")
}

private class FakeRefreshForensics(
    private val keys: Map<String, String>,
) : RefreshForensics {
    override suspend fun clearKeys(): Map<String, String> = keys
}

private class FakeSessionClearPendingStore : SessionClearPendingStore {
    private var pending: SessionClearReason? = null

    override suspend fun markPending(reason: SessionClearReason) {
        pending = reason
    }

    override suspend fun pendingReason(): SessionClearReason? = pending

    override suspend fun clearPending() {
        pending = null
    }
}

private object ThrowingSessionClearPendingStore : SessionClearPendingStore {
    override suspend fun markPending(reason: SessionClearReason) = throw IllegalStateException("prefs unwritable")

    override suspend fun pendingReason(): SessionClearReason = throw IllegalStateException("prefs unreadable")

    override suspend fun clearPending() = throw IllegalStateException("prefs unwritable")
}
