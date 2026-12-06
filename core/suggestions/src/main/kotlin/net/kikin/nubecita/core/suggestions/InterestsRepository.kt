package net.kikin.nubecita.core.suggestions

import io.github.kikin81.atproto.app.bsky.actor.ActorService
import io.github.kikin81.atproto.app.bsky.actor.GetPreferencesRequest
import io.github.kikin81.atproto.app.bsky.actor.GetPreferencesResponsePreferencesUnion
import io.github.kikin81.atproto.app.bsky.actor.InterestsPref
import io.github.kikin81.atproto.app.bsky.actor.PutPreferencesRequest
import io.github.kikin81.atproto.app.bsky.actor.PutPreferencesRequestPreferencesUnion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import timber.log.Timber
import javax.inject.Inject

/** The account's `app.bsky.actor.defs#interestsPref`. */
interface InterestsRepository {
    /**
     * Saves [tags] as the account's interests: reads the whole preference list,
     * replaces (or adds) the interests entry and writes the list back, keeping
     * every other entry. Empty [tags] write nothing.
     */
    suspend fun saveInterests(tags: List<String>): Result<Unit>
}

internal class DefaultInterestsRepository
    @Inject
    constructor(
        private val xrpcClientProvider: XrpcClientProvider,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : InterestsRepository {
        override suspend fun saveInterests(tags: List<String>): Result<Unit> {
            if (tags.isEmpty()) return Result.success(Unit)
            return withContext(dispatcher) { save(tags) }
        }

        private suspend fun save(tags: List<String>): Result<Unit> =
            try {
                val service = ActorService(xrpcClientProvider.authenticated())
                val current = service.getPreferences(GetPreferencesRequest()).preferences
                service.putPreferences(PutPreferencesRequest(mergeInterests(current, tags)))
                Result.success(Unit)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (t: Throwable) {
                Timber.tag(TAG).w(t, "saveInterests failed: %s", t.javaClass.name)
                Result.failure(t)
            }

        private companion object {
            const val TAG = "InterestsRepo"
        }
    }

internal fun mergeInterests(
    original: List<GetPreferencesResponsePreferencesUnion>,
    tags: List<String>,
): List<PutPreferencesRequestPreferencesUnion> {
    val interests = InterestsPref(tags = tags)
    var replaced = false
    val merged =
        original.map { member ->
            if (member is InterestsPref) {
                replaced = true
                interests
            } else {
                member.asPutPreference()
            }
        }
    return if (replaced) merged else merged + interests
}

private fun GetPreferencesResponsePreferencesUnion.asPutPreference(): PutPreferencesRequestPreferencesUnion =
    when (this) {
        is GetPreferencesResponsePreferencesUnion.Unknown -> PutPreferencesRequestPreferencesUnion.Unknown(type, raw)
        else -> this as PutPreferencesRequestPreferencesUnion
    }
