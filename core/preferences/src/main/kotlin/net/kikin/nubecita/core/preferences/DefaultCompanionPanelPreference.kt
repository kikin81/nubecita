package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

internal class DefaultCompanionPanelPreference
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : CompanionPanelPreference {
        override val selection: Flow<CompanionPanelSelection> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read the third-panel pref; leaving it off")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs ->
                    when (val stored = prefs[KEY]) {
                        null -> CompanionPanelSelection.Off
                        NOTIFICATIONS -> CompanionPanelSelection.Notifications
                        else -> CompanionPanelSelection.Feed(stored)
                    }
                }

        override suspend fun setSelection(selection: CompanionPanelSelection) {
            dataStore.edit { prefs ->
                when (selection) {
                    CompanionPanelSelection.Off -> prefs -= KEY
                    CompanionPanelSelection.Notifications -> prefs[KEY] = NOTIFICATIONS
                    is CompanionPanelSelection.Feed -> prefs[KEY] = selection.uri
                }
            }
        }

        private companion object {
            /** Not a feed URI, which always starts with `at://`. */
            const val NOTIFICATIONS = "notifications"
            val KEY = stringPreferencesKey("companion_panel")
        }
    }
