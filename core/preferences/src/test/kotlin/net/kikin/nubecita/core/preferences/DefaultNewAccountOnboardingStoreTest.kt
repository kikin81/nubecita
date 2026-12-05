package net.kikin.nubecita.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException

internal class DefaultNewAccountOnboardingStoreTest {
    @TempDir
    var tempDir: File = File("")

    @Test
    fun `unknown DID is not done`() =
        runTest {
            val store = DefaultNewAccountOnboardingStore(newDataStore(this))

            assertFalse(store.isDone("did:plc:alice").first())
        }

    @Test
    fun `markDone marks only that DID`() =
        runTest {
            val store = DefaultNewAccountOnboardingStore(newDataStore(this))

            store.markDone("did:plc:alice")

            assertTrue(store.isDone("did:plc:alice").first())
            assertFalse(store.isDone("did:plc:bob").first())
        }

    @Test
    fun `markDone is idempotent`() =
        runTest {
            val store = DefaultNewAccountOnboardingStore(newDataStore(this))

            store.markDone("did:plc:alice")
            store.markDone("did:plc:alice")

            assertTrue(store.isDone("did:plc:alice").first())
        }

    @Test
    fun `read IOException reads as not done`() =
        runTest {
            val store = DefaultNewAccountOnboardingStore(UnreadableDataStore())

            assertFalse(store.isDone("did:plc:alice").first())
        }

    @Test
    fun `write IOException is swallowed`() =
        runTest {
            val store = DefaultNewAccountOnboardingStore(UnreadableDataStore())

            // A full disk must not crash the shell that collects the gate.
            store.markDone("did:plc:alice")
        }

    private fun newDataStore(scope: TestScope): DataStore<Preferences> {
        val file = tempDir.resolve("onboarding_${System.nanoTime()}.preferences_pb")
        return PreferenceDataStoreFactory.create(scope = scope.backgroundScope, produceFile = { file })
    }

    private class UnreadableDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("corrupt") }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("corrupt")
    }
}
