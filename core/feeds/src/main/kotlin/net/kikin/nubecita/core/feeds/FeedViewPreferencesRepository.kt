package net.kikin.nubecita.core.feeds

import io.github.kikin81.atproto.app.bsky.actor.ActorService
import io.github.kikin81.atproto.app.bsky.actor.GetPreferencesRequest
import io.github.kikin81.atproto.app.bsky.actor.GetPreferencesResponsePreferencesUnion
import io.github.kikin81.atproto.app.bsky.actor.PutPreferencesRequest
import io.github.kikin81.atproto.app.bsky.actor.PutPreferencesRequestPreferencesUnion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.preferences.AccountSettingsStore
import net.kikin.nubecita.core.preferences.LastKnownSetting
import net.kikin.nubecita.data.models.FeedViewPrefs
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The viewer's feed-view preferences (`app.bsky.actor.defs#feedViewPref`) as a
 * single reactive source of truth, read by the Following and List feeds.
 *
 * [prefs] seeds at [FeedViewPrefs.DEFAULT], which has
 * `hideRepliesByUnfollowed = true` — so a reader observing before anything is
 * known about the account ([restore], then [refresh]) behaves like the official client rather than showing an unfiltered
 * timeline. That default is the fail-safe direction here: briefly hiding a few
 * replies is recoverable, briefly flooding the feed with stranger threads is the
 * exact bug this exists to fix (nubecita-1fmx).
 *
 * Read-only for now. The Settings screen that mutates these lands in
 * `nubecita-1fmx.2` and will add the read-modify-write mutators, mirroring
 * `ModerationPreferencesRepository`.
 */
interface FeedViewPreferencesRepository {
    /** Hot stream of the resolved preferences, seeded with [FeedViewPrefs.DEFAULT]. */
    val prefs: StateFlow<FeedViewPrefs>

    /**
     * Starts [prefs] from the values this device last saw for [accountDid],
     * without the network. A no-op once anything is known for that account.
     *
     * @return whether [prefs] is known for [accountDid]. False means [prefs]
     *   may still be the default, so nothing lasting should be decided from it.
     */
    suspend fun restore(accountDid: String): Boolean

    /** Re-read `app.bsky.actor.getPreferences` and publish to [prefs]. */
    suspend fun refresh()

    /**
     * Reset [prefs] back to [FeedViewPrefs.DEFAULT]. Called on sign-out so the
     * next account never reads the previous account's preferences in the window
     * before its own [refresh] lands — the repository is an app-scoped singleton
     * that outlives the session.
     */
    fun resetToDefault()

    /**
     * Set how replies appear. One call rather than two booleans — see
     * [ReplyVisibility] for why the pair is collapsed.
     */
    suspend fun setReplyVisibility(visibility: ReplyVisibility)

    /** Toggle whether reposted entries are hidden. */
    suspend fun setHideReposts(hide: Boolean)

    /** Toggle whether posts quoting another post are hidden. */
    suspend fun setHideQuotePosts(hide: Boolean)
}

@Singleton
internal class DefaultFeedViewPreferencesRepository
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        private val sessionStateProvider: SessionStateProvider,
        accountSettingsStore: AccountSettingsStore,
    ) : FeedViewPreferencesRepository {
        // Serializes the read-modify-write in [update] (and [refresh]'s publish)
        // so concurrent setters can't clobber each other with a stale read.
        private val writeMutex = Mutex()

        private val setting =
            LastKnownSetting(
                name = "feed_view",
                default = FeedViewPrefs.DEFAULT,
                store = accountSettingsStore,
                encode = ::encodeFeedViewPrefs,
                decode = ::decodeFeedViewPrefs,
                currentAccountDid = ::accountDid,
            )
        override val prefs: StateFlow<FeedViewPrefs> = setting.value

        override suspend fun restore(accountDid: String): Boolean = setting.restore(accountDid)

        /**
         * The fetch happens INSIDE [writeMutex], not before it. Fetching outside
         * the lock allows a stale clobber: this refresh reads state A, a
         * concurrent [update] then writes B to the server and publishes B, and
         * this refresh finally takes the lock and overwrites the cache with A —
         * leaving the UI showing A while the account holds B. Holding the lock
         * across the round-trip costs nothing user-visible, because [update]
         * publishes its optimistic value BEFORE contending for the lock.
         */
        override suspend fun refresh() {
            writeMutex.withLock {
                val accountDid = accountDid()
                setting.publish(accountDid, parseFeedViewPrefs(fetchPreferences()))
            }
        }

        override fun resetToDefault() = setting.reset()

        private fun accountDid(): String? = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did

        override suspend fun setReplyVisibility(visibility: ReplyVisibility) = update { it.withReplyVisibility(visibility) }

        override suspend fun setHideReposts(hide: Boolean) = update { it.copy(hideReposts = hide) }

        override suspend fun setHideQuotePosts(hide: Boolean) = update { it.copy(hideQuotePosts = hide) }

        /**
         * Optimistic read-modify-write, mirroring
         * `DefaultModerationPreferencesRepository.update`.
         *
         * Publishes the transformed value to [prefs] IMMEDIATELY — before any
         * network — so the Feed preferences screen (a pure projection of [prefs])
         * reacts on the next frame instead of waiting on the `putPreferences`
         * round-trip. Then, under [writeMutex], re-reads the live array so a
         * change made elsewhere since the last refresh isn't clobbered, applies
         * [transform] to the authoritative server state, writes the merged array
         * back, and republishes the reconciled value.
         *
         * On failure it rolls [prefs] back — unless a later optimistic change
         * already superseded ours — and rethrows so the VM can surface a
         * save-error snackbar over a UI that has already snapped back.
         * Cancellation leaves the optimistic value; the next [refresh]
         * reconciles.
         */
        private suspend fun update(transform: (FeedViewPrefs) -> FeedViewPrefs) {
            val accountDid = accountDid()
            val previous = prefs.value
            val optimistic = transform(previous)
            setting.showOptimistic(optimistic)
            try {
                writeMutex.withLock {
                    val original = fetchPreferences()
                    val reconciled = transform(parseFeedViewPrefs(original))
                    writePreferences(mergeFeedViewPrefs(original, reconciled))
                    setting.publish(accountDid, reconciled)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                setting.rollBack(optimistic, previous)
                throw throwable
            }
        }

        private suspend fun fetchPreferences(): List<GetPreferencesResponsePreferencesUnion> = ActorService(xrpcClientProvider.authenticated()).getPreferences(GetPreferencesRequest()).preferences

        private suspend fun writePreferences(preferences: List<PutPreferencesRequestPreferencesUnion>) {
            ActorService(xrpcClientProvider.authenticated()).putPreferences(PutPreferencesRequest(preferences))
        }
    }

/** [prefs] as text for the device's own copy. Read back by [decodeFeedViewPrefs]. */
internal fun encodeFeedViewPrefs(prefs: FeedViewPrefs): String =
    buildJsonObject {
        put(KEY_HIDE_REPLIES, prefs.hideReplies)
        put(KEY_HIDE_REPLIES_BY_UNFOLLOWED, prefs.hideRepliesByUnfollowed)
        put(KEY_HIDE_REPOSTS, prefs.hideReposts)
        put(KEY_HIDE_QUOTE_POSTS, prefs.hideQuotePosts)
    }.toString()

/** Reads [encodeFeedViewPrefs]'s text, or null if any of it is missing or not understood. */
internal fun decodeFeedViewPrefs(text: String): FeedViewPrefs? =
    try {
        val json = Json.parseToJsonElement(text).jsonObject

        fun flag(key: String): Boolean = requireNotNull(json[key]?.jsonPrimitive?.booleanOrNull) { key }
        FeedViewPrefs(
            hideReplies = flag(KEY_HIDE_REPLIES),
            hideRepliesByUnfollowed = flag(KEY_HIDE_REPLIES_BY_UNFOLLOWED),
            hideReposts = flag(KEY_HIDE_REPOSTS),
            hideQuotePosts = flag(KEY_HIDE_QUOTE_POSTS),
        )
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        // A missing member, or one of the wrong JSON kind.
        null
    }

private const val KEY_HIDE_REPLIES = "hideReplies"
private const val KEY_HIDE_REPLIES_BY_UNFOLLOWED = "hideRepliesByUnfollowed"
private const val KEY_HIDE_REPOSTS = "hideReposts"
private const val KEY_HIDE_QUOTE_POSTS = "hideQuotePosts"
