package net.kikin.nubecita.core.preferences

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class LastKnownSettingTest {
    private val store = MapStore()
    private var signedIn: String? = A

    @Test
    fun `the next run starts from what the server last said`() =
        runTest {
            setting().publish(A, "from server")

            val nextRun = setting()
            assertEquals(DEFAULT, nextRun.value.value)
            assertTrue(nextRun.restore(A))

            assertEquals("from server", nextRun.value.value)
        }

    @Test
    fun `with nothing stored the value stays the default and is not known`() =
        runTest {
            val setting = setting()

            assertFalse(setting.restore(A))
            assertEquals(DEFAULT, setting.value.value)
        }

    @Test
    fun `an unreadable copy counts as nothing stored`() =
        runTest {
            store.values["s" to A] = UNREADABLE
            val setting = setting()

            assertFalse(setting.restore(A))
            assertEquals(DEFAULT, setting.value.value)
        }

    @Test
    fun `a server answer that lands during the read is not overwritten`() =
        runTest {
            store.values["s" to A] = "old"
            val gate = CompletableDeferred<Unit>()
            store.duringRead = { gate.await() }
            val setting = setting()
            val restored = async { setting.restore(A) }
            runCurrent()

            setting.publish(A, "new")
            gate.complete(Unit)

            assertTrue(restored.await())
            assertEquals("new", setting.value.value)
        }

    @Test
    fun `a sign-out during the read leaves the default`() =
        runTest {
            store.values["s" to A] = "a's"
            val gate = CompletableDeferred<Unit>()
            store.duringRead = { gate.await() }
            val setting = setting()
            val restored = async { setting.restore(A) }
            runCurrent()

            signedIn = null
            setting.reset()
            gate.complete(Unit)

            assertFalse(restored.await())
            assertEquals(DEFAULT, setting.value.value)
        }

    @Test
    fun `switching account without a sign-out does not show the previous one's value`() =
        runTest {
            val setting = setting()
            setting.publish(A, "a's")

            signedIn = B

            assertFalse(setting.restore(B))
            assertEquals(DEFAULT, setting.value.value)
        }

    @Test
    fun `an answer for an account that has since signed out is dropped`() =
        runTest {
            val setting = setting()
            signedIn = B

            setting.publish(A, "a's")

            assertEquals(DEFAULT, setting.value.value)
            assertTrue(store.values.isEmpty())
        }

    @Test
    fun `an optimistic value is not stored, and rolls back`() =
        runTest {
            val setting = setting()
            setting.publish(A, "saved")

            setting.showOptimistic("tapped")
            assertEquals("tapped", setting.value.value)
            assertEquals("saved", store.values["s" to A])

            setting.rollBack(optimistic = "tapped", previous = "saved")
            assertEquals("saved", setting.value.value)
        }

    private fun setting() =
        LastKnownSetting(
            name = "s",
            default = DEFAULT,
            store = store,
            encode = { it },
            decode = { stored -> stored.takeIf { it != UNREADABLE } },
            currentAccountDid = { signedIn },
        )

    private class MapStore : AccountSettingsStore {
        val values = mutableMapOf<Pair<String, String>, String>()
        var duringRead: suspend () -> Unit = {}

        override suspend fun read(
            name: String,
            accountDid: String,
        ): String? {
            // What was on disk when the read began, even if it is replaced meanwhile.
            val stored = values[name to accountDid]
            duringRead()
            return stored
        }

        override suspend fun write(
            name: String,
            accountDid: String,
            value: String,
        ) {
            values[name to accountDid] = value
        }
    }

    private companion object {
        const val A = "did:plc:a"
        const val B = "did:plc:b"
        const val DEFAULT = "default"
        const val UNREADABLE = "unreadable"
    }
}
