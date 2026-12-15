package net.kikin.nubecita.core.database.dao

import kotlinx.coroutines.runBlocking
import net.kikin.nubecita.core.database.model.CachedPostEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for how [CachedPostDao.byUris] splits a lookup into statements.
 *
 * The limit that matters is Android 11's: 999 bound variables per statement.
 * The instrumented `CachedPostDaoTest` proves a long list works against a real
 * SQLite, but on a current device it only fails past 32,766 variables, so it
 * cannot hold the chunk size under 999. This one can, on the JVM, because the
 * splitting is plain Kotlin on the interface and needs no database.
 */
class CachedPostDaoByUrisTest {
    @Test
    fun anEmptyList_runsNoQuery() =
        runBlocking {
            val dao = RecordingDao()

            val got = dao.byUris(ACCOUNT, emptyList())

            assertTrue(dao.statements.isEmpty())
            assertTrue(got.isEmpty())
        }

    @Test
    fun aListThatFitsInOneStatement_isOneQuery() =
        runBlocking {
            val dao = RecordingDao()
            val uris = uris(CACHED_POST_URIS_PER_STATEMENT)

            val got = dao.byUris(ACCOUNT, uris)

            assertEquals(listOf(uris), dao.statements)
            assertEquals(uris, got.map { it.uri })
        }

    @Test
    fun aLongList_neverBindsMoreVariablesThanAndroid11Allows() =
        runBlocking {
            val dao = RecordingDao()
            val uris = uris(2_500)

            val got = dao.byUris(ACCOUNT, uris)

            assertTrue(dao.statements.size > 1)
            // Each statement binds its URIs and the account.
            dao.statements.forEach { assertTrue(it.size + 1 <= ANDROID_11_VARIABLE_LIMIT, "bound ${it.size + 1}") }
            assertEquals(uris, dao.statements.flatten())
            assertEquals(uris.toSet(), got.map { it.uri }.toSet())
        }

    @Test
    fun aRepeatedUriInALongList_comesBackOnce() =
        runBlocking {
            val dao = RecordingDao()
            // The repeat is far enough along to land in a later statement.
            val uris = uris(2_000) + "at://post/0"

            val got = dao.byUris(ACCOUNT, uris)

            assertEquals(1, got.count { it.uri == "at://post/0" })
            assertEquals(2_000, got.size)
        }

    private fun uris(count: Int): List<String> = (0 until count).map { "at://post/$it" }

    /** Answers every requested URI with a row, and records what each statement was asked for. */
    private class RecordingDao : CachedPostDao {
        val statements = mutableListOf<List<String>>()

        override suspend fun byUrisInOneStatement(
            accountDid: String,
            uris: List<String>,
        ): List<CachedPostEntity> {
            statements += uris
            return uris.map { uri ->
                CachedPostEntity(
                    accountDid = accountDid,
                    uri = uri,
                    cid = null,
                    authorDid = null,
                    indexedAt = null,
                    text = null,
                    postBlob = null,
                    unavailable = null,
                )
            }
        }

        override suspend fun upsert(posts: List<CachedPostEntity>) = error("not used")

        override suspend fun byUri(
            accountDid: String,
            uri: String,
        ): CachedPostEntity? = error("not used")

        override suspend fun countForAccount(accountDid: String): Int = error("not used")

        override suspend fun deleteUnreferenced(accountDid: String) = error("not used")

        override suspend fun markUnavailable(
            accountDid: String,
            uri: String,
            reason: String,
        ) = error("not used")

        override suspend fun clearAccount(accountDid: String) = error("not used")
    }

    private companion object {
        const val ACCOUNT = "did:plc:me"
        const val ANDROID_11_VARIABLE_LIMIT = 999
    }
}
