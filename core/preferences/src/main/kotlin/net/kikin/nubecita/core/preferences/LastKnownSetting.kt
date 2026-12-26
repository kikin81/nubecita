package net.kikin.nubecita.core.preferences

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One account setting that lives on the server, held in memory with a copy on
 * the device ([AccountSettingsStore]).
 *
 * [value] is [default] until something is known about the signed-in account:
 * either the copy from the last run ([restore]) or the server's answer
 * ([publish]). The server's answer always wins, whichever arrives first, and a
 * value read for one account is never shown to another.
 */
class LastKnownSetting<T : Any>(
    private val name: String,
    private val default: T,
    private val store: AccountSettingsStore,
    private val encode: (T) -> String,
    private val decode: (String) -> T?,
    private val currentAccountDid: () -> String?,
) {
    private val lock = Any()

    /** The account [value] is known for; null while it is only [default]. Guarded by [lock]. */
    private var knownFor: String? = null

    private val _value = MutableStateFlow(default)
    val value: StateFlow<T> = _value.asStateFlow()

    /**
     * Makes [value] the last known one for [accountDid], from the device only.
     * A no-op once anything is known for that account.
     *
     * @return whether [value] is known for [accountDid]. False means it may
     *   still be the default, so nothing lasting should be decided from it.
     */
    suspend fun restore(accountDid: String): Boolean {
        synchronized(lock) {
            if (knownFor == accountDid) return true
            if (currentAccountDid() != accountDid) return false
            // Another account's value, when the switch had no sign-out between.
            if (knownFor != null) clear()
        }
        val stored = store.read(name, accountDid)?.let(decode) ?: return synchronized(lock) { knownFor == accountDid }
        return synchronized(lock) {
            when {
                // The server answered while the copy was being read.
                knownFor == accountDid -> true
                currentAccountDid() != accountDid -> false
                else -> {
                    _value.value = stored
                    knownFor = accountDid
                    true
                }
            }
        }
    }

    /**
     * Publishes the server's [newValue] and keeps a copy for the next run.
     * [accountDid] is the account that was signed in when it was requested; the
     * answer is dropped if that is no longer the one signed in.
     */
    suspend fun publish(
        accountDid: String?,
        newValue: T,
    ) {
        synchronized(lock) {
            if (currentAccountDid() != accountDid) return
            _value.value = newValue
            knownFor = accountDid
        }
        if (accountDid != null) store.write(name, accountDid, encode(newValue))
    }

    /** Shows [newValue] before the server has accepted it. Nothing is stored. */
    fun showOptimistic(newValue: T) {
        _value.value = newValue
    }

    /** Undoes [showOptimistic], unless something newer has been published since. */
    fun rollBack(
        optimistic: T,
        previous: T,
    ) {
        _value.compareAndSet(optimistic, previous)
    }

    /** Back to [default], for sign-out. */
    fun reset() = synchronized(lock) { clear() }

    private fun clear() {
        _value.value = default
        knownFor = null
    }
}
