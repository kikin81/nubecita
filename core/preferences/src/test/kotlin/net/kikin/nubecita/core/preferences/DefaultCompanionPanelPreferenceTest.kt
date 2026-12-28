package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

internal class DefaultCompanionPanelPreferenceTest {
    @TempDir
    var tempDir: File = File("")

    @Test
    fun `off on a fresh store`() =
        runTest {
            assertEquals(CompanionPanelSelection.Off, DefaultCompanionPanelPreference(newDataStore(this)).selection.first())
        }

    @Test
    fun `every choice round-trips`() =
        runTest {
            val pref = DefaultCompanionPanelPreference(newDataStore(this))

            listOf(CompanionPanelSelection.Notifications, CompanionPanelSelection.Feed(CATS), CompanionPanelSelection.Off).forEach {
                pref.setSelection(it)
                assertEquals(it, pref.selection.first())
            }
        }

    @Test
    fun `a feed that is no longer pinned counts as off`() {
        val feed = CompanionPanelSelection.Feed(CATS)

        assertEquals(feed, feed.ifAvailable(setOf(CATS)))
        assertEquals(CompanionPanelSelection.Off, feed.ifAvailable(emptySet()))
        assertEquals(CompanionPanelSelection.Notifications, CompanionPanelSelection.Notifications.ifAvailable(emptySet()))
    }

    private fun newDataStore(scope: TestScope): DataStore<Preferences> {
        val file = tempDir.resolve("companion_panel_${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(scope = scope.backgroundScope, produceFile = { file })
    }

    private companion object {
        const val CATS = "at://did:plc:x/app.bsky.feed.generator/cats"
    }
}
