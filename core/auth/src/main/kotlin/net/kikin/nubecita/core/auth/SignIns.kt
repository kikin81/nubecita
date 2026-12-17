package net.kikin.nubecita.core.auth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan

/**
 * Emits once each time a guest signs in: the session goes from
 * [SessionState.SignedOut] to [SessionState.SignedIn], with any
 * [SessionState.Loading] between them ignored.
 *
 * For a screen that was open while the reader browsed as a guest and should
 * re-read what it shows as the account, so viewer state (likes, follows, pins)
 * appears. A signed-in cold start (`Loading → SignedIn`) is not a sign-in to
 * react to: the screen's first load already ran as the account.
 */
fun SessionStateProvider.signIns(): Flow<Unit> =
    state
        .filter { it !is SessionState.Loading }
        .map { it is SessionState.SignedOut }
        .distinctUntilChanged()
        .scan(false to false) { (_, wasGuest), guest -> wasGuest to guest }
        .filter { (wasGuest, guest) -> wasGuest && !guest }
        .map { }
