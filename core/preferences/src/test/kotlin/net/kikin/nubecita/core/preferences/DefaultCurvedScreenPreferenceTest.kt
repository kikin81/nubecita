package net.kikin.nubecita.core.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

internal class DefaultCurvedScreenPreferenceTest {
    @TempDir
    var tempDir: File = File("")

    @Test
    fun `flat on a fresh store`() =
        runTest {
            assertFalse(newPreference(this).isCurved.first())
        }

    @Test
    fun `the choice is remembered`() =
        runTest {
            val preference = newPreference(this)

            preference.setCurved(true)
            assertTrue(preference.isCurved.first())

            preference.setCurved(false)
            assertFalse(preference.isCurved.first())
        }

    private fun newPreference(scope: TestScope): CurvedScreenPreference {
        val file = tempDir.resolve("curved_screen_${System.nanoTime()}.preferences_pb")
        return DefaultCurvedScreenPreference(PreferenceDataStoreFactory.create(scope = scope.backgroundScope, produceFile = { file }))
    }
}
