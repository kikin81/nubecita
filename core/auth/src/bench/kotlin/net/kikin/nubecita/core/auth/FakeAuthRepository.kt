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
            sessionStateProvider.setSignedIn(true)
            // Production still has a write to do after it publishes the session, and the login
            // screen closes meanwhile. Without a pause here bench hides bugs in that window.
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
            const val POST_PUBLISH_WORK_MILLIS = 100L
        }
    }
