package net.kikin.nubecita.feature.onboarding.impl.welcome

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.OnboardingWelcomeShown
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.preferences.NewAccountOnboardingStore
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.feature.onboarding.api.NewAccountWelcome
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides when an account sees [NewAccountWelcome]: once its profile has loaded
 * with `followsCount == 0`, it is not marked done on this install, and it has
 * not been shown in this process. `MainShell` collects [pushRequests] while the
 * logged-in shell is composed and pushes the route; ViewModels never hold the
 * nav state.
 *
 * The account is marked done at push time (one write covers Skip, Finish, Back
 * and process death, so the welcome never loops), and as soon as a loaded
 * profile shows it follows anyone. Pushing also seeds the default saved feeds.
 */
@Singleton
class NewAccountOnboardingGate
    @Inject
    internal constructor(
        private val currentAccountRepository: CurrentAccountRepository,
        private val store: NewAccountOnboardingStore,
        private val pinnedFeedsRepository: PinnedFeedsRepository,
        private val analytics: AnalyticsClient,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) {
        private val shownThisProcess = ConcurrentHashMap.newKeySet<String>()

        @Volatile
        private var skippedThisProcess = false

        /**
         * Keeps the welcome off for the rest of this process: a sign-in that
         * finishes what a guest tapped must land where it was promised. Nothing
         * is marked done, so the next cold start evaluates the account again. A
         * follow still marks it done, as any follow does.
         */
        fun skipThisSession() {
            skippedThisProcess = true
        }

        /**
         * False for a welcome restored from saved state after process death: the
         * account is already marked done, so the restored route closes itself
         * instead of reopening the flow at its first step.
         */
        val wasPushedThisProcess: Boolean
            get() = shownThisProcess.isNotEmpty()

        /** Emits [NewAccountWelcome] each time the welcome should be pushed. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val pushRequests: Flow<NewAccountWelcome> =
            currentAccountRepository.account
                .map { account -> account?.let { it.did to it.followsCount } }
                .distinctUntilChanged()
                // Latest: an account switch cancels the evaluation for the previous DID.
                .transformLatest { current ->
                    val (did, followsCount) = current ?: return@transformLatest
                    when {
                        followsCount == null -> Unit
                        followsCount > 0 -> store.markDone(did)
                        did in shownThisProcess || store.isDone(did).first() -> Unit
                        skippedThisProcess -> Unit
                        shownThisProcess.add(did) -> {
                            store.markDone(did)
                            scope.launch {
                                pinnedFeedsRepository
                                    .seedDefaultFeedsIfEmpty()
                                    .onFailure { Timber.tag(TAG).w(it, "seeding default feeds failed: %s", it.javaClass.name) }
                            }
                            analytics.log(OnboardingWelcomeShown)
                            emit(NewAccountWelcome)
                        }
                    }
                }

        private companion object {
            const val TAG = "NewAccountGate"
        }
    }
