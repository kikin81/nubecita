package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

internal class DefaultAccountSettingsStoreTest {
    @TempDir
    var tempDir: File = File("")

    @Test
    fun `a value round-trips for its own account and name only`() =
        runTest {
            val store = DefaultAccountSettingsStore(newDataStore(this))

            store.write("moderation", "did:plc:a", "one")

            assertEquals("one", store.read("moderation", "did:plc:a"))
            assertNull(store.read("moderation", "did:plc:b"))
            assertNull(store.read("feed_view", "did:plc:a"))
        }

    @Test
    fun `signing out removes every account setting and nothing else`() =
        runTest {
            val dataStore = newDataStore(this)
            val deviceSetting = booleanPreferencesKey("has_seen_onboarding")
            dataStore.edit { it[deviceSetting] = true }
            val store = DefaultAccountSettingsStore(dataStore)
            store.write("moderation", "did:plc:a", "one")
            store.write("feed_view", "did:plc:b", "two")

            store.clearSession()

            assertNull(store.read("moderation", "did:plc:a"))
            assertNull(store.read("feed_view", "did:plc:b"))
            assertEquals(true, dataStore.data.first()[deviceSetting])
        }

    @Test
    fun `a disk failure reads as nothing stored and never throws`() =
        runTest {
            val store =
                DefaultAccountSettingsStore(
                    object : DataStore<Preferences> {
                        override val data: Flow<Preferences> = flow { throw IOException("disk") }

                        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("disk")
                    },
                )

            store.write("moderation", "did:plc:a", "one")
            store.clearSession()

            assertNull(store.read("moderation", "did:plc:a"))
        }

    private fun newDataStore(scope: TestScope): DataStore<Preferences> {
        val file = tempDir.resolve("account_settings_${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(
            scope = scope.backgroundScope,
            produceFile = { file },
        )
    }
}
