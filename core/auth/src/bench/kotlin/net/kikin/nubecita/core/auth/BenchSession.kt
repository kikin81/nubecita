package net.kikin.nubecita.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet

/**
 * Bench only: the offline build's session, held outside Hilt so a launch
 * scenario can set it before the activity is created, after the singletons
 * that read it already exist. [FakeSessionStateProvider] exposes it; the fake
 * sign-in and sign-out flows change it.
 */
public object BenchSession {
    internal const val HANDLE: String = "bench.nubecita.app"
    internal const val DID: String = "did:plc:benchnubecita0000000000000"

    internal val state = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = HANDLE, did = DID))

    /**
     * Starts this launch signed out and reading the public responses
     * ([BenchFixtureSet.Guest]), as a reader who installed the app and has
     * not signed in. A sign-in returns to the bench account and the default
     * set ([setSignedIn]).
     */
    public fun startAsGuest() {
        BenchFixtureSet.current = BenchFixtureSet.Guest
        state.value = SessionState.SignedOut
    }

    internal fun setSignedIn(signedIn: Boolean) {
        if (signedIn && BenchFixtureSet.current == BenchFixtureSet.Guest) BenchFixtureSet.current = BenchFixtureSet.Default
        state.value = if (signedIn) SessionState.SignedIn(handle = HANDLE, did = DID) else SessionState.SignedOut
    }
}
