package net.kikin.nubecita.core.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether to tell a reader that their session ended without them asking.
 *
 * A session can end two ways: the person signs out, or the session is cleared
 * under them (the server revoked it, a refresh failed). Both reach the app as
 * the same `SignedIn → SignedOut` change, so the sign-out path says so first
 * ([onSignOutRequested]) and whoever sees the change reports it
 * ([onSessionEnded]). Only a session that ended without a sign-out raises
 * [pending], which the guest feed shows once as "Your session ended".
 *
 * In memory only: a session that ends while the process is dead is noticed at
 * the next cold start as plain `SignedOut`, with no change to report.
 */
@Singleton
class SessionEndNotice
    @Inject
    constructor() {
        private val _pending = MutableStateFlow(false)

        /** True from a session ending unexpectedly until it is [dismiss]ed or a session starts. */
        val pending: StateFlow<Boolean> = _pending.asStateFlow()

        @Volatile private var signOutRequested = false

        /** Every window reports the same ending; only the first report since a session started counts. */
        @Volatile private var endingReported = false

        /** The person asked to sign out; the session ending next is expected. */
        fun onSignOutRequested() {
            signOutRequested = true
        }

        /** A requested sign-out failed and the session is still there. */
        fun onSignOutAbandoned() {
            signOutRequested = false
        }

        /** The session went from signed in to signed out. */
        fun onSessionEnded() {
            if (endingReported) return
            endingReported = true
            _pending.value = !signOutRequested
            signOutRequested = false
        }

        /** A session started; nothing from an earlier one is worth saying. */
        fun onSignedIn() {
            _pending.value = false
            signOutRequested = false
            endingReported = false
        }

        /** The reader saw the notice. */
        fun dismiss() {
            _pending.value = false
        }
    }
