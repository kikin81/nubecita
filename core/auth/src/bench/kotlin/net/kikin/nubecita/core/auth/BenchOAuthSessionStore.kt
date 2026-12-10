package net.kikin.nubecita.core.auth

import io.github.kikin81.atproto.oauth.DpopSigner
import io.github.kikin81.atproto.oauth.OAuthSession
import io.github.kikin81.atproto.oauth.OAuthSessionStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench-flavor [OAuthSessionStore]: the production [EncryptedOAuthSessionStore]
 * (Tink AEAD over DataStore, master key in the Android Keystore), seeded with a
 * bench session the first time one is asked for.
 *
 * The bench build never signs in, so nothing would ever write a session. The
 * first [load] on a fresh install therefore creates one and saves it through
 * the encrypted store; every later process start reads and decrypts it exactly
 * as production does. That read is part of a real cold start, and it is why the
 * benchmarks launch the app once before they measure or profile (see
 * `primeBenchSession` in `:benchmark`): the one launch that writes is kept out
 * of the numbers and the profile.
 *
 * The seeded session:
 *
 * - has a real P-256 DPoP keypair, so every request carries a signed proof;
 * - has an opaque access token (not a JWT), which is never read as expired, so
 *   no refresh is attempted;
 * - points at a host that does not resolve. The bench engine answers before DNS
 *   would matter (see `environmentHttpClientEngine`).
 *
 * Its identity matches [FakeSessionStateProvider]'s fixed account. [clear] is a
 * no-op: bench sign-out only flips [FakeSessionStateProvider], and signing back
 * in must find the same account.
 */
@Singleton
internal class BenchOAuthSessionStore
    @Inject
    constructor(
        private val encrypted: EncryptedOAuthSessionStore,
    ) : OAuthSessionStore {
        private val seedLock = Mutex()

        override suspend fun load(): OAuthSession =
            encrypted.load() ?: seedLock.withLock {
                encrypted.load() ?: newSession().also { encrypted.save(it) }
            }

        // The SDK re-saves the session when a response rotates a DPoP nonce.
        override suspend fun save(session: OAuthSession) = encrypted.save(session)

        override suspend fun clear() = Unit

        private fun newSession(): OAuthSession {
            val keys = DpopSigner.generate().exportKeyPair()
            return OAuthSession(
                accessToken = "bench-opaque-access-token",
                refreshToken = "bench-opaque-refresh-token",
                did = BENCH_DID,
                handle = BENCH_HANDLE,
                pdsUrl = BENCH_PDS_URL,
                tokenEndpoint = "$BENCH_PDS_URL/oauth/token",
                dpopPrivateKey = keys.privateKeyEncoded,
                dpopPublicKey = keys.publicKeyEncoded,
            )
        }

        private companion object {
            const val BENCH_HANDLE = "bench.nubecita.app"
            const val BENCH_DID = "did:plc:benchnubecita0000000000000"

            // `.invalid` is reserved and never resolves.
            const val BENCH_PDS_URL = "https://bench.nubecita.invalid"
        }
    }
