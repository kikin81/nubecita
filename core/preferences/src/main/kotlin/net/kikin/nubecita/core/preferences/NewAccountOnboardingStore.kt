package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

/**
 * Which accounts (by DID) are done with new-account onboarding, so the welcome
 * is offered at most once per account on this install. Kept across sign-out:
 * keying by DID keeps it right when accounts switch.
 */
interface NewAccountOnboardingStore {
    fun isDone(did: String): Flow<Boolean>

    suspend fun markDone(did: String)
}

internal class DefaultNewAccountOnboardingStore
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : NewAccountOnboardingStore {
        override fun isDone(did: String): Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read onboarding-done set; treating as not done")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> did in prefs[KEY].orEmpty() }
                .distinctUntilChanged()

        override suspend fun markDone(did: String) {
            try {
                dataStore.edit { prefs -> prefs[KEY] = prefs[KEY].orEmpty() + did }
            } catch (error: IOException) {
                // Not fatal: the account may see the welcome again on a later launch.
                Timber.w(error, "Failed to record onboarding done for an account")
            }
        }

        private companion object {
            val KEY = stringSetPreferencesKey("new_account_onboarding_done_dids")
        }
    }
