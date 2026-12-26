package net.kikin.nubecita.core.auth

import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench-flavor [AuthRepository]. Returns deterministic happy-path
 * results so any code path that constructs the repository compiles and
 * the Hilt graph builds cleanly under `assembleBenchDebug`.
 *
 * Not expected to be called during the bench journey — the bench starts
 * with [FakeSessionStateProvider] reporting [SessionState.SignedIn] at
 * boot, so the Login screen never composes until `signOut` flips the
 * session to [SessionState.SignedOut]; `completeLogin` flips it back.
 *
 * Scoped `@Singleton` to match the production binding.
 */
@Singleton
internal class FakeAuthRepository
    @Inject
    constructor(
        private val sessionStateProvider: FakeSessionStateProvider,
        private val sessionEndNotice: SessionEndNotice,
    ) : AuthRepository {
        override suspend fun beginLogin(handle: String): Result<String> = Result.success("https://bench.invalid/oauth/authorize?bench=true")

        override suspend fun completeLogin(redirectUri: String): Result<Unit> {
            // Same order and rough timing as production. The token exchange outlasts the return
            // from the browser, so the login screen is composed when the session is published
            // and closes at once, with storage work still to do. Without the pauses bench
            // hides bugs in that window (nubecita-4vz7).
            delay(TOKEN_EXCHANGE_MILLIS)
            sessionStateProvider.setSignedIn(true)
            delay(POST_PUBLISH_WORK_MILLIS)
            return Result.success(Unit)
        }

        override suspend fun beginSignup(): Result<String> = Result.success("https://bench.invalid/oauth/authorize?bench=true&signup=true")

        override suspend fun signOut(): Result<Unit> {
            // As in production: a sign-out the reader asked for is not an
            // unexplained session end, so no "session ended" notice follows.
            sessionEndNotice.onSignOutRequested()
            sessionStateProvider.setSignedIn(false)
            return Result.success(Unit)
        }

        private companion object {
            const val TOKEN_EXCHANGE_MILLIS = 1_000L
            const val POST_PUBLISH_WORK_MILLIS = 100L
        }
    }
