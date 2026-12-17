package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject

internal class DefaultUserPreferencesRepository
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : UserPreferencesRepository {
        /**
         * Set by [markOnboardingSeen] before it writes, so the intro counts as seen for
         * the rest of the process even if the write fails. The router moves on from the
         * intro only when this flow turns true; without it a failed write would leave
         * the person on the intro with buttons that do nothing.
         */
        private val seenThisProcess = MutableStateFlow(false)

        // `DataStore.data` cancels its downstream on read failure. `MainActivity`'s
        // bootstrap collector depends on this flow, so a transient IOException
        // (disk full, corruption, etc.) would otherwise leave the app stuck on
        // Splash. Recover to `emptyPreferences()` (which `map`s to `false`),
        // logging the cause; rethrow non-IO errors so genuine bugs aren't masked.
        override val hasSeenOnboarding: Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting hasSeenOnboarding to false")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> prefs[Keys.HAS_SEEN_ONBOARDING] == true }
                .combine(seenThisProcess) { stored, inMemory -> stored || inMemory }
                .distinctUntilChanged()

        override suspend fun markOnboardingSeen() {
            seenThisProcess.value = true
            dataStore.edit { prefs -> prefs[Keys.HAS_SEEN_ONBOARDING] = true }
        }

        // Mirrors `hasSeenOnboarding`'s IOException recovery: this flow feeds UI
        // that should degrade to the default feed rather than crash on a
        // transient read failure.
        override val lastSelectedFeedUri: Flow<String?> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting lastSelectedFeedUri to null")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> prefs[Keys.LAST_SELECTED_FEED_URI] }

        override suspend fun setLastSelectedFeedUri(uri: String) {
            dataStore.edit { prefs -> prefs[Keys.LAST_SELECTED_FEED_URI] = uri }
        }

        // Same IOException recovery as above. Stored as the enum name; an absent
        // or unrecognized value maps to DYNAMIC (Material You following the OS —
        // the app's behavior before a picker existed). That name lookup is load-
        // bearing, not defensive padding: it is what lets this build read a value
        // written by a newer one (a future custom theme) and degrade to DYNAMIC
        // instead of throwing. Covered by DefaultUserPreferencesRepositoryTest.
        //
        // Matched against `entries` rather than `valueOf` in a runCatching: an
        // unknown string is an expected input here, not an exception-worthy one,
        // and runCatching would also swallow a CancellationException inside this
        // Flow operator if valueOf ever grew a suspension point.
        override val themePreference: Flow<ThemePreference> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting themePreference to DYNAMIC")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs ->
                    prefs[Keys.THEME_PREFERENCE]
                        ?.let { stored -> ThemePreference.entries.find { it.name == stored } }
                        ?: ThemePreference.DYNAMIC
                }

        override suspend fun setThemePreference(preference: ThemePreference) {
            dataStore.edit { prefs -> prefs[Keys.THEME_PREFERENCE] = preference.name }
        }

        // Same shape as themePreference above, and for the same reason: an
        // unrecognized stored value is an expected input (a value written by a
        // newer build), so it is matched against `entries` and degrades to
        // ALWAYS rather than throwing out of a Flow operator.
        override val autoplayPreference: Flow<AutoplayPreference> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting autoplayPreference to ALWAYS")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs ->
                    prefs[Keys.AUTOPLAY_PREFERENCE]
                        ?.let { stored -> AutoplayPreference.entries.find { it.name == stored } }
                        ?: AutoplayPreference.ALWAYS
                }

        override suspend fun setAutoplayPreference(preference: AutoplayPreference) {
            dataStore.edit { prefs -> prefs[Keys.AUTOPLAY_PREFERENCE] = preference.name }
        }

        override val autoplayGifs: Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting autoplayGifs to true")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> prefs[Keys.AUTOPLAY_GIFS] ?: true }

        override suspend fun setAutoplayGifs(enabled: Boolean) {
            dataStore.edit { prefs -> prefs[Keys.AUTOPLAY_GIFS] = enabled }
        }

        override val pipEnabled: Flow<Boolean> =
            dataStore.data
                .catch { error ->
                    if (error is IOException) {
                        Timber.w(error, "Failed to read user preferences; defaulting pipEnabled to true")
                        emit(emptyPreferences())
                    } else {
                        throw error
                    }
                }.map { prefs -> prefs[Keys.PIP_ENABLED] ?: true }

        override suspend fun setPipEnabled(enabled: Boolean) {
            dataStore.edit { prefs -> prefs[Keys.PIP_ENABLED] = enabled }
        }

        private object Keys {
            val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
            val LAST_SELECTED_FEED_URI = stringPreferencesKey("last_selected_feed_uri")
            val THEME_PREFERENCE = stringPreferencesKey("theme_preference")
            val AUTOPLAY_PREFERENCE = stringPreferencesKey("autoplay_preference")
            val AUTOPLAY_GIFS = booleanPreferencesKey("autoplay_gifs")
            val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        }
    }
