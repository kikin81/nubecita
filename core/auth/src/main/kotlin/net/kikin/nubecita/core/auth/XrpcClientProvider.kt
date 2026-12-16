package net.kikin.nubecita.core.auth

import io.github.kikin81.atproto.runtime.XrpcClient

/**
 * Canonical injection surface for an [XrpcClient].
 *
 * Feature modules and cross-feature data layers that need to make
 * authenticated XRPC calls inject this interface and call
 * [authenticated] — they MUST NOT inject `AtOAuth` directly to call
 * `createClient()` themselves. The default implementation caches the
 * client across calls keyed by the active session DID and invalidates
 * the cache on session change.
 *
 * A read that the public AppView also serves with no session calls
 * [reader] instead, so it works for a signed-out reader too. Writes, and
 * reads that are personal (timeline, preferences, notifications, chat),
 * keep calling [authenticated].
 *
 * If no session is persisted when [authenticated] is called, the
 * implementation throws [NoSessionException]. Callers can choose to
 * handle this as an "unauthenticated" error mode (e.g., route to login,
 * show an account-required state) without coupling to the OAuth library
 * directly.
 */
interface XrpcClientProvider {
    /**
     * Returns an authenticated [XrpcClient] for the currently-persisted
     * session. The first call constructs a fresh DPoP-signed client via
     * `AtOAuth.createClient()`; subsequent calls return the cached
     * instance until the active session DID changes (sign-out, refresh
     * failure, sign-in as a different account), at which point a fresh
     * client is created.
     *
     * @throws NoSessionException when no session is persisted.
     */
    suspend fun authenticated(): XrpcClient

    /**
     * Returns the client for a read that works with or without a session:
     *
     * - signed in: the same client as [authenticated], so the response
     *   carries the reader's own viewer state;
     * - signed out: the unauthenticated public AppView client
     *   ([AnonymousXrpcClient]);
     * - session still loading: suspends until it resolves to one of the two.
     *   It never falls back to the public client meanwhile — a signed-in
     *   reader's cold start would otherwise be answered with no viewer state.
     *
     * The choice is made per call, so call it for each request rather than
     * holding on to the result across a sign-in or sign-out.
     *
     * The default body delegates to [authenticated]. It exists so a test
     * double that only models a signed-in session need not implement it; the
     * production implementation overrides it.
     *
     * @throws NoSessionException only if the session ends between the state
     *   being read and the authenticated client being fetched.
     */
    suspend fun reader(): XrpcClient = authenticated()
}

/**
 * Thrown by [XrpcClientProvider.authenticated] when no session is
 * persisted. Subclass of [IllegalStateException] so callers using
 * `runCatchingCancellable { ... }` patterns observe it as a typed `Result.failure`
 * without forcing every call site to wrap a `try / catch`.
 */
class NoSessionException(
    message: String = "No authenticated session",
) : IllegalStateException(message)
