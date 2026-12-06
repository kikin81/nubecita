package net.kikin.nubecita.core.profile

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import javax.inject.Inject

/**
 * The signed-in account's identity, as shown wherever the app says "you"
 * (the composer's posting identity, the outgoing-post card, a future account
 * switcher). [displayName] is never blank: it falls back to [handle].
 *
 * [followsCount] is `null` until a profile fetch has returned it (the seed, a
 * failed fetch, a response without the field); it is never guessed as 0.
 */
data class CurrentAccount(
    val did: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val followsCount: Long? = null,
)

/**
 * Shared, cached source of the signed-in account. One app-scoped instance, so
 * every consumer reads the same identity and the profile is fetched once per
 * session rather than once per screen. The future multi-account switcher is the
 * place that will change which account this emits.
 */
interface CurrentAccountRepository {
    /** The signed-in account, or `null` while signed out or still loading the session. */
    val account: StateFlow<CurrentAccount?>

    /**
     * Re-reads the signed-in account's profile and updates [account], e.g. after
     * the user followed someone. A failure keeps the current value.
     */
    suspend fun refresh()
}

/**
 * Seeds the account from the session the moment it signs in (display name =
 * handle, no avatar), then enriches it from `app.bsky.actor.getProfile` once per
 * session. Right after sign-up the AppView may not have indexed the account yet,
 * so a failure, or a response without `followsCount`, is retried
 * ([RETRY_DELAYS_MS], about 10 s in all) before the seed is kept. Token refreshes re-emit the same
 * signed-in account, which [distinctUntilChanged] collapses so they don't
 * refetch.
 */
internal class DefaultCurrentAccountRepository
    @Inject
    constructor(
        private val sessionStateProvider: SessionStateProvider,
        private val actorProfileRepository: ActorProfileRepository,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) : CurrentAccountRepository {
        // Seeded synchronously, so a screen created while already signed in reads the
        // account straight away instead of a null until the collector first runs.
        private val _account = MutableStateFlow((sessionStateProvider.state.value as? SessionState.SignedIn)?.toSeed())
        override val account: StateFlow<CurrentAccount?> = _account.asStateFlow()

        init {
            scope.launch {
                sessionStateProvider.state
                    .map { state -> (state as? SessionState.SignedIn)?.let { SignedInAccount(it.did, it.handle) } }
                    .distinctUntilChanged()
                    .collectLatest { signedIn ->
                        if (signedIn == null) {
                            _account.value = null
                            return@collectLatest
                        }
                        _account.value = seed(signedIn.did, signedIn.handle)
                        if (fetchInto(signedIn.did)) return@collectLatest
                        for (wait in RETRY_DELAYS_MS) {
                            delay(wait)
                            // A refresh() during the wait may already have loaded the count.
                            if (_account.value?.followsCount != null || fetchInto(signedIn.did)) break
                        }
                    }
            }
        }

        override suspend fun refresh() {
            val did = _account.value?.did ?: return
            fetchInto(did)
        }

        /** Fetches [did]'s profile into [_account]; true once `followsCount` is known. */
        private suspend fun fetchInto(did: String): Boolean {
            val profile = actorProfileRepository.fetchProfile(did).getOrNull() ?: return false
            // The account may have changed while the request was in flight.
            if (_account.value?.did != did) return false
            _account.value =
                CurrentAccount(
                    did = did,
                    handle = profile.handle,
                    displayName = profile.displayName ?: profile.handle,
                    avatarUrl = profile.avatarUrl,
                    followsCount = profile.followsCount,
                )
            return profile.followsCount != null
        }

        private data class SignedInAccount(
            val did: String,
            val handle: String,
        )

        private companion object {
            /** Waits before the 2nd and 3rd attempts: three attempts over about 10 s. */
            val RETRY_DELAYS_MS = longArrayOf(3_000L, 6_000L)
        }
    }

/** The account before its profile loads: the handle stands in for the display name. */
private fun seed(
    did: String,
    handle: String,
) = CurrentAccount(did = did, handle = handle, displayName = handle, avatarUrl = null)

private fun SessionState.SignedIn.toSeed() = seed(did, handle)
