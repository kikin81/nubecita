package net.kikin.nubecita.core.postinteractions.internal

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.data.models.PostUi

/**
 * Test double for [PostInteractionsCache] used by
 * [DefaultPostInteractionHandlerTest]. Tracks call counts and supports a
 * [CompletableDeferred] latch so tests can hold toggleLike / toggleRepost
 * suspended to exercise the per-URI double-tap guard.
 */
internal class FakePostInteractionsCacheForHandler : PostInteractionsCache {
    var toggleLikeCalls: Int = 0
    var toggleRepostCalls: Int = 0

    val lastToggleLikeArgs: MutableList<Pair<String, String>> = mutableListOf()
    val lastToggleRepostArgs: MutableList<Pair<String, String>> = mutableListOf()

    var nextToggleLikeResult: Result<Unit> = Result.success(Unit)
    var nextToggleRepostResult: Result<Unit> = Result.success(Unit)

    /**
     * When non-null, [toggleLike] awaits this deferred before returning,
     * allowing the test to hold the call suspended so a second [onLike]
     * tap arrives while the first is in flight.
     */
    var toggleLikeLatch: CompletableDeferred<Unit>? = null
    var toggleRepostLatch: CompletableDeferred<Unit>? = null

    private val _state = MutableStateFlow<PersistentMap<String, PostInteractionState>>(persistentMapOf())
    override val state: StateFlow<PersistentMap<String, PostInteractionState>> = _state.asStateFlow()

    val seeded: MutableList<PostUi> = mutableListOf()

    override fun seed(posts: List<PostUi>) {
        seeded += posts
    }

    override suspend fun toggleLike(
        postUri: String,
        postCid: String,
    ): Result<Unit> {
        toggleLikeLatch?.await()
        toggleLikeCalls++
        lastToggleLikeArgs += postUri to postCid
        return nextToggleLikeResult
    }

    override suspend fun toggleRepost(
        postUri: String,
        postCid: String,
    ): Result<Unit> {
        toggleRepostLatch?.await()
        toggleRepostCalls++
        lastToggleRepostArgs += postUri to postCid
        return nextToggleRepostResult
    }

    val togglePinArgs: MutableList<Pair<String, String>> = mutableListOf()
    var nextTogglePinResult: Result<Boolean?> = Result.success(true)

    val togglePinTargets: MutableList<Boolean?> = mutableListOf()

    override suspend fun togglePin(
        postUri: String,
        postCid: String,
        target: Boolean?,
    ): Result<Boolean?> {
        togglePinArgs += postUri to postCid
        togglePinTargets += target
        return nextTogglePinResult
    }

    val toggleThreadMuteArgs: MutableList<String> = mutableListOf()
    var nextToggleThreadMuteResult: Result<Boolean> = Result.success(true)

    override suspend fun toggleThreadMute(
        postUri: String,
        threadRootUri: String?,
        target: Boolean?,
    ): Result<Boolean> {
        toggleThreadMuteArgs += postUri
        return nextToggleThreadMuteResult
    }

    var toggleBookmarkCalls: Int = 0
    val lastToggleBookmarkArgs: MutableList<Pair<String, String>> = mutableListOf()
    var nextToggleBookmarkResult: Result<Unit> = Result.success(Unit)
    var toggleBookmarkLatch: CompletableDeferred<Unit>? = null

    override suspend fun toggleBookmark(
        postUri: String,
        postCid: String,
    ): Result<Unit> {
        toggleBookmarkLatch?.await()
        toggleBookmarkCalls++
        lastToggleBookmarkArgs += postUri to postCid
        return nextToggleBookmarkResult
    }

    val setSubscribedArgs: MutableList<Pair<String, Boolean>> = mutableListOf()
    var nextSetSubscribedResult: Result<Unit> = Result.success(Unit)
    var setSubscribedLatch: CompletableDeferred<Unit>? = null

    override suspend fun setSubscribed(
        postUri: String,
        subscribed: Boolean,
    ): Result<Unit> {
        setSubscribedLatch?.await()
        setSubscribedArgs += postUri to subscribed
        return nextSetSubscribedResult
    }

    /** Marks the post deleted so surfaces filtering on `isDeleted` drop it. */
    override fun markDeleted(postUri: String) {
        _state.value = _state.value.put(postUri, (_state.value[postUri] ?: PostInteractionState()).copy(isDeleted = true))
    }

    override fun clear() {
        _state.value = persistentMapOf()
    }
}
