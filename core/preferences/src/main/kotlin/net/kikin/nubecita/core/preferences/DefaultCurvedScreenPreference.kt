package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

internal class DefaultCurvedScreenPreference
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : CurvedScreenPreference {
        override val isCurved: Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read the curved-screen pref; showing the flat one")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> prefs[KEY] ?: false }

        override suspend fun setCurved(curved: Boolean) {
            dataStore.edit { prefs -> prefs[KEY] = curved }
        }

        private companion object {
            val KEY = booleanPreferencesKey("curved_video_screen")
        }
    }
