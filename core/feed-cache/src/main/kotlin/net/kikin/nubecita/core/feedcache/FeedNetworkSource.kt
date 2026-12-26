package net.kikin.nubecita.core.feedcache

import io.github.kikin81.atproto.app.bsky.feed.FeedService
import io.github.kikin81.atproto.app.bsky.feed.FeedViewPost
import io.github.kikin81.atproto.app.bsky.feed.GetFeedRequest
import io.github.kikin81.atproto.app.bsky.feed.GetListFeedRequest
import io.github.kikin81.atproto.app.bsky.feed.GetTimelineRequest
import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.XrpcClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.feedmapping.toPostUiCore
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import timber.log.Timber
import javax.inject.Inject

/**
 * A fetched feed page.
 *
 * A named type rather than a `Pair` because it carries three values, two of
 * them nullable cursors pointing in opposite directions. Named access is the
 * point: `page.startCursor` says which end of the feed it describes where a
 * third tuple slot would not. (Destructuring still works positionally, so this
 * is readability rather than a guarantee.)
 */
data class FeedNetworkPage(
    val posts: List<FeedViewPost>,
    /** Cursor for the next page *older* than this one, or null at the end. */
    val nextCursor: String?,
    /**
     * Cursor identifying the **newest** item in this page, to pass as `since`
     * on a later catch-up fetch. Null for a method that does not provide one —
     * `app.bsky.feed.getFeed` has no `since`, so a generator feed cannot bound
     * a catch-up range at all.
     */
    val startCursor: String? = null,
)

/**
 * Cursor-based feed fetch for `:core:feed-cache`, ported from
 * `:feature:feed:impl`'s `DefaultFeedRepository`. Unlike that repository this
 * source does NOT map to `PostUi` — the RemoteMediator (a later PR) writes the
 * wire posts straight to the cache via [FeedViewPost.toFeedPostEntity], and the
 * read path maps to `PostUi`. So this returns the raw `(wire posts, nextCursor)`
 * pair.
 *
 * One entry per [FeedType]:
 * - [FeedType.FOLLOWING] → `getTimeline`
 * - [FeedType.DISCOVER] / [FeedType.CUSTOM] → `getFeed(feedUri)`
 * - [FeedType.LIST] → `getListFeed(feedUri)`
 *
 * All calls run on [IoDispatcher] and surface failures as `Result.failure`
 * (network error, 5xx, `NoSessionException`). `getTimeline` and `getListFeed`
 * use the authenticated client from [XrpcClientProvider] (the refresh-mutex
 * path); `getFeed` uses [XrpcClientProvider.reader], so a signed-out reader
 * gets the public AppView.
 */
class FeedNetworkSource
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        private val postInteractionsCache: PostInteractionsCache,
        private val sessionStateProvider: SessionStateProvider,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) {
        /**
         * Fetch one page of [feedKey]'s feed starting at [cursor] (null for the
         * first page).
         *
         * [since] bounds the fetch to items *newer* than that position, for the
         * catch-up a prepend performs. Only `getTimeline` and `getListFeed`
         * accept it; passing it for a generator feed is a caller error, and it
         * is logged and dropped rather than silently ignored — a dropped `since`
         * turns a bounded catch-up into an unbounded walk backwards through the
         * whole feed.
         *
         * A fetched page also goes to [PostInteractionsCache], whose counts are
         * overlaid on every row it knows. This is the only place that can hand
         * it the server's numbers: rows read back from disk may predate a like
         * made since, and rows on screen already carry the overlay itself.
         */
        suspend fun fetchPage(
            feedKey: FeedKey,
            cursor: String?,
            since: String? = null,
            limit: Int = DEFAULT_LIMIT,
        ): Result<FeedNetworkPage> {
            val effectiveSince =
                if (since != null && !feedKey.feedType.supportsSince) {
                    Timber.tag(TAG).w(
                        "since passed for %s, which has no `since` parameter — dropping it",
                        feedKey.feedType,
                    )
                    null
                } else {
                    since
                }
            return fetchFrom(feedKey, cursor, effectiveSince, limit).onSuccess { seedInteractions(feedKey, it.posts) }
        }

        private suspend fun fetchFrom(
            feedKey: FeedKey,
            cursor: String?,
            since: String?,
            limit: Int,
        ): Result<FeedNetworkPage> =
            when (feedKey.feedType) {
                FeedType.FOLLOWING ->
                    fetch("getTimeline", cursor) { client ->
                        FeedService(client)
                            .getTimeline(
                                GetTimelineRequest(
                                    cursor = cursor,
                                    since = since,
                                    limit = limit.toLong(),
                                ),
                            ).let { FeedNetworkPage(it.feed, it.cursor, it.startCursor) }
                    }

                // The one read here the public AppView serves, so a guest's
                // Discover and generator feeds work. A generator that needs a
                // viewer answers 401 `AuthRequired`, which the screen shows as
                // the sign-in prompt.
                FeedType.DISCOVER, FeedType.CUSTOM ->
                    fetch("getFeed", cursor, client = { reader() }) { client ->
                        FeedService(client)
                            .getFeed(
                                GetFeedRequest(
                                    feed = AtUri(feedKey.feedUri),
                                    cursor = cursor,
                                    limit = limit.toLong(),
                                ),
                                // No `since`: getFeed does not accept one.
                            ).let { FeedNetworkPage(it.feed, it.cursor) }
                    }

                FeedType.LIST ->
                    fetch("getListFeed", cursor) { client ->
                        FeedService(client)
                            .getListFeed(
                                GetListFeedRequest(
                                    list = AtUri(feedKey.feedUri),
                                    cursor = cursor,
                                    since = since,
                                    limit = limit.toLong(),
                                ),
                            ).let { FeedNetworkPage(it.feed, it.cursor, it.startCursor) }
                    }
            }

        /**
         * Hands the server's counts and viewer state for [entries], reply
         * context included, to the interactions cache.
         *
         * Skipped when [feedKey]'s account is not the current one: a background
         * fetch can outlive a sign-out, and its likes would then show up as the
         * next account's.
         */
        private suspend fun seedInteractions(
            feedKey: FeedKey,
            entries: List<FeedViewPost>,
        ) {
            val session = sessionStateProvider.state.value
            val isCurrentReader =
                if (feedKey.isGuest) session is SessionState.SignedOut else (session as? SessionState.SignedIn)?.did == feedKey.accountDid
            if (!isCurrentReader) return
            val posts =
                withContext(dispatcher) {
                    entries
                        .flatMap { listOfNotNull(it.post, it.reply?.root as? PostView, it.reply?.parent as? PostView) }
                        .distinctBy { it.uri.raw }
                        .mapNotNull { it.toPostUiCore(viewerDid = feedKey.accountDid) }
                }
            if (posts.isNotEmpty()) postInteractionsCache.seed(posts)
        }

        /**
         * Runs [block] against the client [client] picks: the authenticated one
         * unless the caller says otherwise. `getTimeline` and `getListFeed` are
         * personal and keep that default; the public AppView refuses
         * `getTimeline` outright.
         */
        private suspend fun fetch(
            operation: String,
            cursor: String?,
            client: suspend XrpcClientProvider.() -> XrpcClient = { authenticated() },
            block: suspend (client: XrpcClient) -> FeedNetworkPage,
        ): Result<FeedNetworkPage> =
            withContext(dispatcher) {
                try {
                    Result.success(block(xrpcClientProvider.client()))
                } catch (cancellation: CancellationException) {
                    // Cooperative cancellation (feed refresh / navigating away
                    // cancels the in-flight load) must propagate — not be logged
                    // as an error or collapsed into Result.failure. runCatching
                    // would swallow it, so catch + rethrow explicitly.
                    throw cancellation
                } catch (throwable: Throwable) {
                    // Same diagnostic shape as DefaultFeedRepository: log the
                    // throwable's concrete class so cold-start failures are
                    // attributable. javaClass.name (not qualifiedName) so
                    // anonymous/local classes still produce a non-null id.
                    Timber.tag(TAG).w(
                        throwable,
                        "%s(cursor=%s) failed: %s",
                        operation,
                        cursor,
                        throwable.javaClass.name,
                    )
                    Result.failure(throwable)
                }
            }

        internal companion object {
            private const val TAG = "FeedNetworkSource"

            /**
             * Entries one fetch asks for. Visible to the mediator because the
             * catch-up budget is denominated in *fetched entries* (D19), so the
             * window arithmetic has to be derived from this rather than from
             * `PagingConfig.pageSize`, which is a different number.
             */
            const val DEFAULT_LIMIT = 50
        }
    }
