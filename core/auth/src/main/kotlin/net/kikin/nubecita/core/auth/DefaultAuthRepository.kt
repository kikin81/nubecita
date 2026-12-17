package net.kikin.nubecita.core.auth

import io.github.kikin81.atproto.oauth.AtOAuth
import kotlinx.coroutines.CancellationException
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.session.SessionClearable
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.Clock

internal class DefaultAuthRepository
    @Inject
    constructor(
        private val atOAuth: AtOAuth,
        private val sessionStateProvider: SessionStateProvider,
        private val sessionClearables: Set<@JvmSuppressWildcards SessionClearable>,
        private val loginTimestamps: LoginTimestampStore,
        private val clock: Clock,
        private val sessionEndNotice: SessionEndNotice,
    ) : AuthRepository {
        override suspend fun beginLogin(handle: String): Result<String> =
            runCatchingCancellable { atOAuth.beginLogin(handle) }
                .onFailure {
                    // The handle is user-provided PII; log only the throwable identity,
                    // matching the redaction discipline in the profile/actor repos.
                    Timber.tag(TAG).w(it, "beginLogin failed")
                }

        override suspend fun beginSignup(): Result<String> =
            // Pin the auth server and the prompt=create capability gate explicitly
            // rather than leaning on the library defaults: signup is only wired for
            // bsky.social today, and requiring the server to advertise `create` in
            // `prompt_values_supported` keeps us from opening a Custom Tab onto an
            // entryway that can't honor the flow. Matches these to the AtOAuth
            // defaults so an upstream default change can't silently drift behavior.
            runCatchingCancellable {
                atOAuth.beginSignup(
                    authServer = "bsky.social",
                    requirePromptCreateSupport = true,
                )
            }.onFailure { Timber.tag(TAG).w(it, "beginSignup failed") }

        override suspend fun completeLogin(redirectUri: String): Result<Unit> =
            runCatchingCancellable {
                atOAuth.completeLogin(redirectUri)
                sessionStateProvider.refresh()
                recordLoginTimestamp()
            }.onFailure {
                // Strip the query string before logging — the redirect URI
                // carries the one-time-use OAuth `code` and the CSRF `state`
                // value, neither of which belong in any log surface (logcat
                // today, hypothetical future remote crash reporter tomorrow).
                Timber.tag(TAG).w(it, "completeLogin('%s') failed", redirectUri.substringBefore('?'))
            }

        override suspend fun signOut(): Result<Unit> =
            runCatchingCancellable {
                // Said before anything clears the session: the store's observer can
                // publish SignedOut as soon as logout() runs, before refresh() below.
                sessionEndNotice.onSignOutRequested()
                // Drop session-scoped in-memory state before revocation.
                // Even if the network logout fails below, each clearable stays
                // cleared — there's no value in retaining optimistic state
                // across a sign-out attempt (the user has indicated they want out).
                sessionClearables.forEach { it.clearSession() }
                atOAuth.logout()
                sessionStateProvider.refresh()
            }.onFailure {
                Timber.tag(TAG).w(it, "signOut() failed")
                // Still signed in, so the next ending is not this sign-out's.
                if (sessionStateProvider.state.value is SessionState.SignedIn) sessionEndNotice.onSignOutAbandoned()
            }

        /**
         * Best-effort: the timestamp only feeds session-loss telemetry
         * (`days_since_login`), so a failed write must never fail the login
         * that just succeeded.
         */
        private suspend fun recordLoginTimestamp() {
            try {
                loginTimestamps.record(clock.now().toEpochMilliseconds())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "recording login timestamp failed")
            }
        }

        private companion object {
            // Logcat tag stays under 23 chars (Android Log API ceiling) so it shows up
            // unmangled in `adb logcat` and Studio's Logcat panel. Filter via:
            //   adb logcat -s AuthRepository
            const val TAG = "AuthRepository"
        }
    }
