package net.kikin.nubecita.core.suggestions

import io.github.kikin81.atproto.app.bsky.actor.ProfileView
import io.github.kikin81.atproto.app.bsky.feed.GeneratorView
import io.github.kikin81.atproto.runtime.XrpcClient
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.auth.viewerDidOrNull
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.feedmapping.asksForSignedInViewers
import net.kikin.nubecita.core.feedmapping.toModerationLabels
import net.kikin.nubecita.core.moderation.ContentModerator
import net.kikin.nubecita.core.moderation.MediaModerationDecision
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.core.profile.NubecitaAccount
import timber.log.Timber
import javax.inject.Inject

/** The reader's content languages, for `Accept-Language`. */
fun interface ContentLanguages {
    suspend fun current(): List<String>
}

/** The viewer's current content-filter preferences. */
fun interface CurrentModerationPrefs {
    fun current(): ModerationPrefs
}

/**
 * Public (not `internal`) so dependent modules' tests can build the real one
 * against a Ktor `MockEngine` rather than faking the endpoints' mapping.
 */
class DefaultSuggestionsRepository
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        private val sessionStateProvider: SessionStateProvider,
        private val contentLanguages: ContentLanguages,
        private val moderationPrefs: CurrentModerationPrefs,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : SuggestionsRepository {
        override suspend fun onboardingAccounts(
            topics: List<String>,
            limit: Int,
        ): Result<ImmutableList<SuggestedAccount>> =
            // Needs the session: the public AppView answers it with 422.
            request("getSuggestedOnboardingUsers") { client ->
                val headers =
                    buildMap {
                        if (topics.isNotEmpty()) put(TOPICS_HEADER, topics.joinToString(","))
                        val languages = contentLanguages.current()
                        if (languages.isNotEmpty()) put("Accept-Language", languages.joinToString(","))
                    }
                val viewerDid = sessionStateProvider.viewerDidOrNull
                val viewerIsGuest = sessionStateProvider.viewerIsGuest
                val prefs = moderationPrefs.current()
                client
                    .query(
                        nsid = NSID_ONBOARDING_USERS,
                        params = LimitRequest(limit = limit.toLong()),
                        paramsSerializer = LimitRequest.serializer(),
                        responseSerializer = SuggestedUsersResponse.serializer(),
                        headers = headers,
                    ).actors
                    .filter { it.isSuggestable(viewerDid, prefs, viewerIsGuest) }
                    .distinctBy { it.did.raw }
                    .map { it.toSuggestedAccount() }
                    .toImmutableList()
            }

        override suspend fun suggestedFeeds(limit: Int): Result<ImmutableList<SuggestedFeed>> =
            // Public: a guest reads suggested feeds from the public AppView.
            request("getSuggestedFeeds", client = { reader() }) { client ->
                client
                    .query(
                        nsid = NSID_SUGGESTED_FEEDS,
                        params = LimitRequest(limit = limit.toLong()),
                        paramsSerializer = LimitRequest.serializer(),
                        responseSerializer = SuggestedFeedsResponse.serializer(),
                    ).feeds
                    .distinctBy { it.uri.raw }
                    .map { it.toSuggestedFeed() }
                    .toImmutableList()
            }

        private suspend fun <T> request(
            what: String,
            client: suspend XrpcClientProvider.() -> XrpcClient = { authenticated() },
            block: suspend (XrpcClient) -> T,
        ): Result<T> =
            withContext(dispatcher) {
                try {
                    Result.success(block(xrpcClientProvider.client()))
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (t: Throwable) {
                    Timber.tag(TAG).w(t, "%s failed: %s", what, t.javaClass.name)
                    Result.failure(t)
                }
            }

        private companion object {
            const val TAG = "SuggestionsRepo"
            const val TOPICS_HEADER = "x-atproto-bsky-topics"
            const val NSID_ONBOARDING_USERS = "app.bsky.unspecced.getSuggestedOnboardingUsers"
            const val NSID_SUGGESTED_FEEDS = "app.bsky.unspecced.getSuggestedFeeds"
        }
    }

/** Moderation-system labels that hide or warn on an account regardless of the viewer's category prefs. */
private val SYSTEM_LABELS = setOf("!hide", "!warn", "!takedown", "!suspend")

private fun ProfileView.isSuggestable(
    viewerDid: String?,
    prefs: ModerationPrefs,
    viewerIsGuest: Boolean,
): Boolean {
    if (viewerIsGuest && labels.asksForSignedInViewers()) return false
    if (did.raw == viewerDid || did.raw == NubecitaAccount.DID) return false
    viewer?.let { v ->
        if (v.following != null || v.muted == true || v.blocking != null || v.blockedBy == true) return false
    }
    val moderationLabels = labels.toModerationLabels()
    if (moderationLabels.any { !it.isNegated && it.value in SYSTEM_LABELS }) return false
    return ContentModerator.decide(moderationLabels, authorDid = did.raw, viewerDid = viewerDid, prefs = prefs) ==
        MediaModerationDecision.Show
}

private fun ProfileView.toSuggestedAccount() =
    SuggestedAccount(
        did = did.raw,
        handle = handle.raw,
        displayName = displayName?.takeUnless { it.isBlank() },
        avatarUrl = avatar?.raw,
        description = description?.takeUnless { it.isBlank() },
    )

private fun GeneratorView.toSuggestedFeed() =
    SuggestedFeed(
        uri = uri.raw,
        displayName = displayName,
        description = description?.takeUnless { it.isBlank() },
        avatarUrl = avatar?.raw,
        creatorHandle = creator.handle.raw,
    )

/** `limit` only; `category` is never sent (topics go in the header). */
@Serializable
private data class LimitRequest(
    val limit: Long? = null,
)

/** The lexicon marks the list `required`, so a response without it fails to decode. */
@Serializable
private data class SuggestedUsersResponse(
    val actors: List<ProfileView>,
    val recIdStr: String? = null,
)

@Serializable
private data class SuggestedFeedsResponse(
    val feeds: List<GeneratorView>,
)
