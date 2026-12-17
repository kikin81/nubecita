package net.kikin.nubecita.core.auth

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench-flavor [SessionStateProvider]. Reports a deterministic
 * [SessionState.SignedIn] at construction so `MainActivity`'s splash-
 * routing predicate resolves on the first frame and the bench's setup
 * phase never has to wait for an OAuth handshake.
 *
 * Backed by a `MutableStateFlow` (matching the production impl's contract
 * comment on `SessionStateProvider.state`) so the synchronous
 * `state.value` read used by `setKeepOnScreenCondition` works from the
 * platform's frame callback.
 *
 * [refresh] is a no-op: the bench session reads no underlying store. It
 * starts signed in (or signed out in the `guest` scenario, see
 * [BenchSession.startAsGuest]), and [setSignedIn] (driven by the fake
 * sign-out / sign-in flows) toggles it between that fixed account and signed
 * out. The state lives in [BenchSession].
 *
 * Scoped `@Singleton` to match the production binding.
 */
@Singleton
internal class FakeSessionStateProvider
    @Inject
    constructor() : SessionStateProvider {
        override val state: StateFlow<SessionState> = BenchSession.state.asStateFlow()

        override suspend fun refresh() = Unit

        /**
         * Flips the bench session so the fake sign-out / sign-in flows
         * reach the same `SessionState` transitions as production.
         */
        fun setSignedIn(signedIn: Boolean) = BenchSession.setSignedIn(signedIn)
    }
