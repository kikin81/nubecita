package net.kikin.nubecita.core.auth

import kotlinx.coroutines.CancellationException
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
import timber.log.Timber
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import kotlin.time.Clock

/**
 * Marker non-fatal recorded on every session `clear()`. Constructed at the top
 * of [EncryptedOAuthSessionStore.clear] — before any suspension point — so its
 * stack still carries the caller frames (the SDK's `DpopAuthProvider.failRefresh`
 * on `invalid_grant`, `AtOAuth.logout` on user sign-out). The message is static;
 * no token, handle, or DID ever rides on it.
 */
internal class SessionClearedException : RuntimeException("OAuth session cleared")

/**
 * Wrapper non-fatal for session read failures, so Crashlytics groups all
 * read-path degradations under one issue while preserving the real [cause].
 */
internal class SessionReadFailedException(
    cause: Throwable,
) : RuntimeException("OAuth session read failed (degraded to no-session)", cause)

/**
 * Wrapper non-fatal for a read failure that survived every bounded retry —
 * the user was routed to Login with a session still on disk. The
 * user-impacting subset of [SessionReadFailedException]'s per-attempt count.
 */
internal class SessionReadTerminalException(
    cause: Throwable,
) : RuntimeException("OAuth session read failed after all retries — routed to Login", cause)

/**
 * Wrapper non-fatal for a destructive Tink keyset regeneration — every fire is
 * a guaranteed silent logout (the old session ciphertext becomes undecryptable).
 */
internal class AuthKeysetRegeneratedException(
    cause: GeneralSecurityException,
) : RuntimeException("Tink session keyset regenerated — persisted session lost", cause)

/**
 * Recovery non-fatal for a clear that wiped the session and then died before
 * recording itself. Reconstructed at next launch from the durable marker, so
 * it has no caller stack and no per-clear forensics — only the bucketed
 * reason. Its existence is the point: without it this clear is invisible.
 */
internal class SessionClearTelemetryLostException(
    reason: SessionClearReason,
) : RuntimeException("OAuth session cleared — telemetry lost before it was recorded (reason: ${reason.wire})")

/**
 * Non-fatal for a stored session that stayed without its DID or handle long
 * enough to be stuck rather than loading: the app sits on its splash (or
 * wherever it was) with no way forward. The message is static; which parts
 * are present rides on custom keys, never their values.
 */
internal class SessionIdentityMissingException : RuntimeException("Stored OAuth session has no identity — app stuck on Loading")

/**
 * Session-loss telemetry (epic nubecita-09xt): every persisted-session wipe and
 * every read-path degradation becomes a Crashlytics non-fatal + a GA4 event, so
 * spurious-logout mechanisms are measurable in the wild. Purely observational —
 * never throws into the store paths it instruments.
 */
internal class SessionTelemetry
    @Inject
    constructor(
        private val crashReporter: CrashReporter,
        private val analytics: AnalyticsClient,
        private val loginTimestamps: LoginTimestampStore,
        private val clock: Clock,
        private val refreshForensics: RefreshForensics,
        private val clearPending: SessionClearPendingStore,
    ) {
        /**
         * Persists "a clear is in flight" BEFORE the session is destroyed, so a
         * process death between the wipe and [onSessionCleared] still leaves
         * evidence for [reportLostClearTelemetry] to find. Exception-isolated
         * like every other method here: a telemetry store that won't write must
         * never stop the user being signed out.
         */
        suspend fun onSessionClearing(marker: SessionClearedException) {
            try {
                clearPending.markPending(bucketClearReason(marker))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "could not mark the pending session clear")
            }
        }

        /**
         * Drops the marker when the wipe it was written for never committed.
         * Without this, a failed `updateData` leaves the session on disk next
         * to a marker claiming it was cleared, and the next launch reports a
         * logout that never happened — noise in the one metric this whole
         * mechanism exists to make trustworthy.
         */
        suspend fun onSessionClearAborted() {
            try {
                clearPending.clearPending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "could not drop the pending session clear after an aborted wipe")
            }
        }

        /**
         * Converts a marker left behind by a clear that never reported itself
         * into a non-fatal, then consumes it so it fires exactly once. Called
         * once per app start; a no-op in the overwhelming majority of launches.
         */
        suspend fun reportLostClearTelemetry() {
            try {
                val reason = clearPending.pendingReason() ?: return
                crashReporter.setCustomKey("session_clear_reason", reason.wire)
                crashReporter.recordException(SessionClearTelemetryLostException(reason))
                analytics.log(SessionClearTelemetryLost(reason = reason))
                clearPending.clearPending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "lost-clear telemetry recovery failed")
            }
        }

        // Each method is exception-isolated: a broken telemetry backend (or an
        // unreadable timestamp store) must never disrupt the auth path it
        // observes — load()'s degrade-to-null guarantee, clear()/sign-out, and
        // the keyset recovery would all otherwise inherit the throw.

        suspend fun onSessionCleared(marker: SessionClearedException) {
            try {
                val reason = bucketClearReason(marker)
                val daysSinceLogin = daysSinceLogin()
                crashReporter.setCustomKey("session_clear_reason", reason.wire)
                // GA4 only gets this bucketed; the non-fatal gets the exact
                // age, so a premature loss is visible next to its stack.
                crashReporter.setCustomKey("days_since_login", daysSinceLogin?.toString() ?: "unknown")
                // The refreshes before this clear — the one that consumed the
                // token usually ran earlier, often in a since-dead process.
                // Isolated so a forensics failure never costs the non-fatal.
                var forensics: Map<String, String> = emptyMap()
                try {
                    forensics = refreshForensics.clearKeys()
                    forensics.forEach { (key, value) -> crashReporter.setCustomKey(key, value) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag(TAG).w(e, "refresh forensics unavailable")
                }
                crashReporter.recordException(marker)
                // Which route the clearing refresh took, and whether the client
                // was confidential by then: what separates a public client's
                // two-week expiry from a loss a confidential session should
                // not have had.
                val clearingPath = forensics[TokenRefreshTelemetry.KEY_CLEARING_REFRESH_PATH]
                val clearingAuth = forensics[TokenRefreshTelemetry.KEY_CLEARING_CLIENT_AUTH]
                val clearingDetail = forensics[TokenRefreshTelemetry.KEY_CLEARING_ERROR_DETAIL]
                analytics.log(
                    SessionCleared(
                        reason = reason,
                        daysSinceLogin = daysSinceLogin,
                        tokenPath = TokenRequestPath.entries.firstOrNull { it.wire == clearingPath },
                        clientAuth = ClientAuthRegime.entries.firstOrNull { it.wire == clearingAuth },
                        errorDetail = RefreshErrorDetail.entries.firstOrNull { it.wire == clearingDetail },
                    ),
                )
                // The loss is on the record now, so the durable marker has done
                // its job; leaving it would re-report this clear at next launch.
                clearPending.clearPending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "session-cleared telemetry failed")
            }
        }

        fun onSessionReadError(cause: Throwable) {
            try {
                crashReporter.recordException(SessionReadFailedException(cause))
                analytics.log(SessionReadError(cause = bucketReadErrorCause(cause)))
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "session-read-error telemetry failed")
            }
        }

        fun onSessionReadErrorTerminal(cause: Throwable) {
            try {
                crashReporter.recordException(SessionReadTerminalException(cause))
                analytics.log(SessionReadErrorTerminal(cause = bucketReadErrorCause(cause)))
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "terminal session-read-error telemetry failed")
            }
        }

        fun onSessionIdentityMissing(
            didPresent: Boolean,
            handlePresent: Boolean,
            pdsPresent: Boolean,
        ) {
            try {
                crashReporter.setCustomKey("session_identity_did_present", didPresent.toString())
                crashReporter.setCustomKey("session_identity_handle_present", handlePresent.toString())
                crashReporter.setCustomKey("session_identity_pds_present", pdsPresent.toString())
                crashReporter.recordException(SessionIdentityMissingException())
                analytics.log(SessionIdentityMissing(didPresent = didPresent, handlePresent = handlePresent, pdsPresent = pdsPresent))
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "session-identity-missing telemetry failed")
            }
        }

        fun onKeysetRegenerated(cause: GeneralSecurityException) {
            try {
                crashReporter.recordException(AuthKeysetRegeneratedException(cause))
                analytics.log(AuthKeysetRegenerated)
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "keyset-regenerated telemetry failed")
            }
        }

        private suspend fun daysSinceLogin(): Long? {
            val lastLogin = loginTimestamps.lastLoginEpochMillis() ?: return null
            val elapsedMillis = clock.now().toEpochMilliseconds() - lastLogin
            return (elapsedMillis / MILLIS_PER_DAY).coerceAtLeast(0)
        }

        /**
         * Bucket by the frames on the marker's stack. The two known callers of
         * `clear()` are the SDK's `DpopAuthProvider.failRefresh` (refresh token
         * rejected with `invalid_grant`) and `AtOAuth.logout` (user sign-out via
         * `DefaultAuthRepository.signOut`). The full stack rides on the recorded
         * non-fatal regardless, so a mis-bucket is recoverable in Crashlytics.
         */
        private fun bucketClearReason(marker: SessionClearedException): SessionClearReason {
            val classNames = marker.stackTrace.map { it.className }
            return when {
                classNames.any { it.contains("DpopAuthProvider") } -> SessionClearReason.InvalidGrant
                classNames.any { it.contains("AtOAuth") } -> SessionClearReason.UserSignOut
                else -> SessionClearReason.Unknown
            }
        }

        private fun bucketReadErrorCause(cause: Throwable): SessionReadErrorCause =
            when (cause) {
                is IOException -> SessionReadErrorCause.Io
                is GeneralSecurityException -> SessionReadErrorCause.Security
                is SerializationException -> SessionReadErrorCause.Serialization
                // The read path only swallows the three types above; anything else
                // propagates before telemetry runs. Io is the conservative bucket.
                else -> SessionReadErrorCause.Io
            }

        private companion object {
            const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
            const val TAG = "SessionTelemetry"
        }
    }
