package net.kikin.nubecita.navigation

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.postinteractions.FollowOutcome
import net.kikin.nubecita.core.postinteractions.FollowToggle
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.feature.onboarding.impl.welcome.NewAccountOnboardingGate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Finishes what a guest tapped before signing in, once the account is signed in.
 * Used by [AppSignInGate].
 */
interface ResumedActionRunner {
    /**
     * One value for each resumed action that failed. The shell shows it as a
     * snackbar; the like, repost or bookmark it tried is already rolled back.
     */
    val failures: Flow<Unit>

    /**
     * Keeps the new-account welcome from covering the screen the reader was
     * promised, then writes [action] in the background. [PendingAction.None]
     * and [PendingAction.Open] have nothing to write.
     */
    fun resume(action: PendingAction)
}

@Singleton
internal class DefaultResumedActionRunner
    @Inject
    constructor(
        private val postRepository: PostRepository,
        private val actorProfileRepository: ActorProfileRepository,
        private val cache: PostInteractionsCache,
        private val followToggle: FollowToggle,
        private val newAccountOnboardingGate: NewAccountOnboardingGate,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) : ResumedActionRunner {
        private val failureChannel = Channel<Unit>(Channel.BUFFERED)

        override val failures: Flow<Unit> = failureChannel.receiveAsFlow()

        override fun resume(action: PendingAction) {
            newAccountOnboardingGate.skipThisSession()
            scope.launch {
                // A throw here would crash the app from the application scope.
                val result = runCatchingCancellable { run(action) }.getOrElse { Result.failure(it) }
                if (result.isFailure) failureChannel.send(Unit)
            }
        }

        /**
         * Sets, never toggles: reads the post or profile as the signed-in
         * account first and does nothing when the account already liked,
         * reposted, bookmarked, followed or subscribed.
         */
        internal suspend fun run(action: PendingAction): Result<Unit> =
            when (action) {
                is PendingAction.Like -> onPost(action.uri) { cache.setLiked(it.id, it.cid, liked = true) }
                is PendingAction.Repost -> onPost(action.uri) { cache.setReposted(it.id, it.cid, reposted = true) }
                is PendingAction.Bookmark -> onPost(action.uri) { cache.setBookmarked(it.id, it.cid, bookmarked = true) }
                is PendingAction.Follow -> follow(action.did)
                is PendingAction.Subscribe -> onPost(action.uri) { cache.setSubscribed(it.id, subscribed = true) }
                PendingAction.None,
                is PendingAction.Open,
                -> Result.success(Unit)
            }

        /**
         * Seeds the cache with [uri] as the account sees it, so the set that
         * follows starts from the account's own like, repost, bookmark or subscription.
         */
        private suspend fun onPost(
            uri: String,
            set: suspend (PostUi) -> Result<Unit>,
        ): Result<Unit> =
            postRepository.getPost(uri).fold(
                onSuccess = { post ->
                    cache.seed(listOf(post))
                    set(post)
                },
                onFailure = { Result.failure(it) },
            )

        private suspend fun follow(did: String): Result<Unit> =
            actorProfileRepository.fetchProfile(did).fold(
                onSuccess = { profile -> if (profile.viewerFollowingUri != null) Result.success(Unit) else startFollow(did) },
                onFailure = { Result.failure(it) },
            )

        /** Follows through [FollowToggle], so every screen showing [did] sees it at once. */
        private suspend fun startFollow(did: String): Result<Unit> =
            coroutineScope {
                val outcome = CompletableDeferred<FollowOutcome>()
                val started =
                    followToggle.toggle(scope = this, did = did, isFollowing = false, followUri = null) { outcome.complete(it) }
                // Not started: a follow of the same account is already in flight.
                if (!started || outcome.await() == FollowOutcome.Followed) {
                    Result.success(Unit)
                } else {
                    Result.failure(ResumedFollowFailedException())
                }
            }
    }

/** The follow a guest tapped before signing in was refused or could not be sent. */
internal class ResumedFollowFailedException : RuntimeException("resumed follow failed")

@Module
@InstallIn(SingletonComponent::class)
internal interface ResumedActionRunnerModule {
    @Binds
    fun bindResumedActionRunner(impl: DefaultResumedActionRunner): ResumedActionRunner
}
