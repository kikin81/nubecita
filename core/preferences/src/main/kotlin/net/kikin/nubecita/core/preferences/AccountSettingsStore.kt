package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import net.kikin.nubecita.core.common.session.SessionClearable
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Device copies of settings whose source of truth is the account on the
 * server, so the app can start from the last known values instead of the
 * defaults. Every entry belongs to one account, and all of them are removed on
 * sign-out.
 */
interface AccountSettingsStore {
    /** The value stored under [name] for [accountDid], or null when there is none or it cannot be read. */
    suspend fun read(
        name: String,
        accountDid: String,
    ): String?

    /** Stores [value] under [name] for [accountDid]. A failed write is logged, never thrown: this is only a copy. */
    suspend fun write(
        name: String,
        accountDid: String,
        value: String,
    )
}

@Singleton
internal class DefaultAccountSettingsStore
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : AccountSettingsStore,
        SessionClearable {
        override suspend fun read(
            name: String,
            accountDid: String,
        ): String? =
            try {
                dataStore.data.first()[key(name, accountDid)]
            } catch (e: IOException) {
                Timber.tag(TAG).w("reading %s failed: %s", name, e.javaClass.name)
                null
            }

        override suspend fun write(
            name: String,
            accountDid: String,
            value: String,
        ) = editOrLog("writing $name") { it[key(name, accountDid)] = value }

        override suspend fun clearSession() =
            editOrLog("clearing") { preferences ->
                preferences
                    .asMap()
                    .keys
                    .filter { it.name.startsWith(KEY_PREFIX) }
                    .forEach { preferences.remove(it) }
            }

        private suspend fun editOrLog(
            what: String,
            transform: (MutablePreferences) -> Unit,
        ) {
            try {
                dataStore.edit { transform(it) }
            } catch (e: IOException) {
                Timber.tag(TAG).w("%s failed: %s", what, e.javaClass.name)
            }
        }

        private fun key(
            name: String,
            accountDid: String,
        ) = stringPreferencesKey("$KEY_PREFIX$name/$accountDid")

        private companion object {
            const val TAG = "AccountSettings"
            const val KEY_PREFIX = "account_settings/"
        }
    }
