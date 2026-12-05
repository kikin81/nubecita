package net.kikin.nubecita.core.auth

import androidx.datastore.core.DataStoreFactory
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * Pure-JVM round trip against a real DataStoreFactory file, without Tink or Keystore
 * (those require an Android runtime). Exercises the same spec scenarios that the
 * encrypted store will satisfy on-device; instrumented coverage lives under nubecita-16a.
 */
class AuthModuleGraphTest {
    @TempDir
    lateinit var tempFolder: File

    @Test
    fun `round trip through a real file-backed DataStore`() =
        runTest {
            val file = File(tempFolder, "oauth_session.pb")
            // DataStore creates the file itself; ensure it starts missing.
            file.delete()
            val dataStore =
                DataStoreFactory.create(
                    serializer = OAuthSessionSerializer,
                    produceFile = { file },
                )
            val store = EncryptedOAuthSessionStore(dataStore, mockk(relaxed = true))

            assertNull(store.load())

            val session = sampleSession()
            store.save(session)
            assertEquals(session, store.load())

            store.clear()
            assertNull(store.load())

            val replacement = sampleSession(accessToken = "second")
            store.save(replacement)
            assertEquals(replacement, store.load())
        }

    @Test
    fun `same-token saves land in a real DataStore - sign-up identity and refresh-in-doubt`() =
        runTest {
            // DataStore writes only when the new value != the stored one. These are
            // the two saves the SDK makes without new tokens; with an OAuthSession
            // equality over did + accessToken only, both were silently dropped and
            // a new account stayed without identity (stuck on Loading).
            val file = File(tempFolder, "oauth_session_same_token.pb")
            file.delete()
            val dataStore = DataStoreFactory.create(serializer = OAuthSessionSerializer, produceFile = { file })
            val store = EncryptedOAuthSessionStore(dataStore, mockk(relaxed = true))

            // Sign-up: tokens + DID first, identity hydrated in a second save.
            val minted = sampleSession(handle = null, pdsUrl = null)
            store.save(minted)
            store.save(minted.copy(handle = "newuser.bsky.social", pdsUrl = "https://pds.example"))
            assertEquals("newuser.bsky.social", store.load()?.handle)
            assertEquals("https://pds.example", store.load()?.pdsUrl)

            // Refresh-in-doubt mark, with rotated nonces, same tokens.
            store.save(store.load()!!.copy(refreshInDoubt = true, authServerNonce = "server-nonce-2"))
            assertEquals(true, store.load()?.refreshInDoubt)
            assertEquals("server-nonce-2", store.load()?.authServerNonce)
        }
}
