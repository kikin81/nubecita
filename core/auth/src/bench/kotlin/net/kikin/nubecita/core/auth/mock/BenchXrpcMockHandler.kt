package net.kikin.nubecita.core.auth.mock

import android.content.res.AssetManager
import android.util.Log
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.FileNotFoundException

/**
 * Answers the bench flavor's XRPC requests from wire-format fixtures bundled
 * under `assets/xrpc/`, so the production client stack runs with no network.
 * A launch in the marketing scenario reads `assets/xrpc-marketing/` instead
 * (see [BenchFixtureSet]); the paths below are relative to whichever is active.
 * A set with a fallback (the guest set) answers what it has and leaves the rest
 * to its fallback, looked up the same way.
 *
 * A request for `/xrpc/<nsid>` is answered with the first of these that exists:
 *
 * 1. `xrpc/<nsid>/<key>.json`, for each [VARIANT_PARAMS] query parameter the
 *    request carries, in that order. `<key>` is the parameter's last path
 *    segment with every character outside `[A-Za-z0-9._-]` replaced by `_`: a
 *    thread's anchor rkey, a post's rkey, a generator's rkey, an author-feed
 *    filter, a record key, an actor's DID or handle, a page cursor. A request with a `since`
 *    bound (a feed catch-up) uses the literal key `since` instead.
 * 2. `xrpc/<nsid>.json`, the endpoint's default.
 * 3. A `501 MethodNotImplemented` XRPC error, logged as a warning: the endpoint
 *    has no fixture, and the feature that asked needs one or a bench fake.
 *
 * Procedures (`POST`) are looked up the same way, by NSID alone; their fixtures
 * are fixed acknowledgements.
 *
 * Bodies go back as the bytes on disk. Nothing here parses or builds JSON, so
 * the code a request runs through is the production client's and nothing else.
 *
 * The fixtures are generated: see `scripts/benchmark/bench_fixtures_to_wire.py`.
 */
internal class BenchXrpcMockHandler(
    private val assets: AssetManager,
) {
    fun handle(
        scope: MockRequestHandleScope,
        request: HttpRequestData,
    ): HttpResponseData {
        val nsid = request.url.encodedPath.substringAfter(XRPC_PREFIX, missingDelimiterValue = "")
        val keys = variantKeys(request)
        val body =
            if (nsid.isNsid()) {
                generateSequence(BenchFixtureSet.current) { it.fallback }.firstNotNullOfOrNull { set ->
                    val dir = set.xrpcAssetDir
                    keys.firstNotNullOfOrNull { read("$dir/$nsid/$it.json") } ?: read("$dir/$nsid.json")
                }
            } else {
                null
            }
        if (body == null) {
            Log.w(TAG, "no fixture: ${request.method.value} ${request.url.encodedPath} keys=$keys")
            return scope.respond(
                content = """{"error":"MethodNotImplemented","message":"the bench build has no fixture for this endpoint"}""",
                status = HttpStatusCode.NotImplemented,
                headers = JSON_HEADERS,
            )
        }
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "served: ${request.method.value} $nsid keys=$keys bytes=${body.size}")
        }
        return scope.respond(content = body, status = HttpStatusCode.OK, headers = JSON_HEADERS)
    }

    private fun variantKeys(request: HttpRequestData): List<String> {
        val parameters = request.url.parameters
        if (SINCE_PARAM in parameters) return listOf(SINCE_PARAM)
        return VARIANT_PARAMS.mapNotNull { name ->
            parameters[name]
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotEmpty() }
                ?.map { if (it.isSafeKeyChar()) it else '_' }
                ?.joinToString("")
        }
    }

    private fun read(path: String): ByteArray? =
        try {
            assets.open(path).use { it.readBytes() }
        } catch (_: FileNotFoundException) {
            null
        }

    private fun String.isNsid(): Boolean = isNotEmpty() && all { it.isAsciiLetterOrDigit() || it == '.' } && ".." !in this

    private fun Char.isSafeKeyChar(): Boolean = isAsciiLetterOrDigit() || this in SAFE_KEY_CHARS

    private fun Char.isAsciiLetterOrDigit(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    private companion object {
        const val TAG = "BenchXrpcMock"
        const val XRPC_PREFIX = "/xrpc/"
        const val SAFE_KEY_CHARS = "._-"
        const val SINCE_PARAM = "since"

        // Most specific first: an author feed carries both `filter` and `actor`,
        // and its fixtures are per filter. `cursor` is last: a request carrying
        // one of the keys above is answered by that key's fixture whatever its
        // cursor, so only an endpoint without them (the timeline) can have pages.
        val VARIANT_PARAMS = listOf("anchor", "uri", "feed", "filter", "rkey", "actor", "cursor")
        val JSON_HEADERS = headersOf(HttpHeaders.ContentType, "application/json")
    }
}
