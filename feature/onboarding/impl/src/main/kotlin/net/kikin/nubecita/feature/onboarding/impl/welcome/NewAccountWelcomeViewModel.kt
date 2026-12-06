package net.kikin.nubecita.feature.onboarding.impl.welcome

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.OnboardingStep
import net.kikin.nubecita.core.analytics.OnboardingWelcomeCompleted
import net.kikin.nubecita.core.analytics.OnboardingWelcomeSkipped
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.profile.NubecitaAccount
import net.kikin.nubecita.core.suggestions.InterestTags
import net.kikin.nubecita.core.suggestions.InterestsRepository
import net.kikin.nubecita.core.suggestions.SuggestedAccount
import net.kikin.nubecita.core.suggestions.SuggestedFeed
import net.kikin.nubecita.core.suggestions.SuggestionsRepository
import javax.inject.Inject

/**
 * The new-account welcome: Welcome → Interests → Follow people → Pick feeds.
 * Follows and pins are real writes as they happen; Skip leaves from any step
 * without rolling anything back. A failure never strands the user on a step.
 */
@HiltViewModel
class NewAccountWelcomeViewModel
    @Inject
    constructor(
        private val currentAccountRepository: CurrentAccountRepository,
        private val suggestionsRepository: SuggestionsRepository,
        private val interestsRepository: InterestsRepository,
        private val followRepository: FollowRepository,
        private val pinnedFeedsRepository: PinnedFeedsRepository,
        private val analytics: AnalyticsClient,
    ) : MviViewModel<NewAccountWelcomeState, NewAccountWelcomeEvent, NewAccountWelcomeEffect>(NewAccountWelcomeState()) {
        private var nubecitaFollowUri: String? = null
        private var followedCount = 0

        /** Set by the first Skip or Done, so a double tap closes and logs once. */
        private var closed = false

        init {
            viewModelScope.launch {
                currentAccountRepository.account.filterNotNull().collect { account ->
                    setState {
                        copy(
                            handle = account.handle,
                            displayName = account.displayName.takeUnless { it == account.handle },
                        )
                    }
                }
            }
        }

        override fun handleEvent(event: NewAccountWelcomeEvent) {
            when (event) {
                NewAccountWelcomeEvent.ToggleNubecitaFollow -> toggleNubecitaFollow()
                is NewAccountWelcomeEvent.ToggleTag -> setState { copy(selectedTags = selectedTags.toggle(event.tag)) }
                is NewAccountWelcomeEvent.ToggleAccount -> setState { copy(selectedAccountDids = selectedAccountDids.toggle(event.did)) }
                is NewAccountWelcomeEvent.ToggleFeed -> toggleFeed(event.uri)
                NewAccountWelcomeEvent.Next -> next()
                NewAccountWelcomeEvent.FollowSelected -> followSelected()
                NewAccountWelcomeEvent.Skip -> {
                    if (closed) return
                    closed = true
                    analytics.log(OnboardingWelcomeSkipped(uiState.value.step.toAnalytics()))
                    sendEffect(NewAccountWelcomeEffect.Close)
                }
                NewAccountWelcomeEvent.Done -> {
                    if (closed) return
                    closed = true
                    val state = uiState.value
                    analytics.log(
                        OnboardingWelcomeCompleted(
                            interestsCount = state.selectedTags.size,
                            followedCount = followedCount,
                            pinnedCount = state.pinnedFeedUris.size,
                            followedNubecita = state.nubecitaFollowed,
                        ),
                    )
                    sendEffect(NewAccountWelcomeEffect.Close)
                }
            }
        }

        private fun next() {
            when (uiState.value.step) {
                WelcomeStep.Welcome -> setState { copy(step = WelcomeStep.Interests) }
                WelcomeStep.Interests -> {
                    // Bluesky's order, whatever order the chips were tapped in.
                    val topics = InterestTags.ALL.filter { it in uiState.value.selectedTags }
                    setState { copy(step = WelcomeStep.Follow, accountsLoading = true) }
                    // A failed save is not fatal: the suggestions below use the selection itself.
                    if (topics.isNotEmpty()) viewModelScope.launch { interestsRepository.saveInterests(topics) }
                    viewModelScope.launch {
                        val accounts = suggestionsRepository.onboardingAccounts(topics, ACCOUNTS_LIMIT).getOrNull().orEmpty()
                        setState {
                            copy(
                                accounts = accounts.map { it.toUi() }.toImmutableList(),
                                selectedAccountDids = accounts.map { it.did }.toImmutableSet(),
                                accountsLoading = false,
                            )
                        }
                    }
                }
                WelcomeStep.Follow, WelcomeStep.Feeds -> Unit
            }
        }

        private fun followSelected() {
            val state = uiState.value
            if (state.step != WelcomeStep.Follow || state.followInFlight) return
            val selected = state.accounts.map { it.did }.filter { it in state.selectedAccountDids }
            setState { copy(followInFlight = true) }
            viewModelScope.launch {
                val results = selected.map { did -> async { followRepository.follow(did) } }.awaitAll()
                val succeeded = results.count { it.isSuccess }
                val failed = results.size - succeeded
                followedCount += succeeded
                if (succeeded > 0) currentAccountRepository.refresh()
                if (failed > 0) sendEffect(NewAccountWelcomeEffect.ShowFollowPartialFailure(failed))
                setState { copy(followInFlight = false, step = WelcomeStep.Feeds, feedsLoading = true) }
                val feeds = suggestionsRepository.suggestedFeeds(FEEDS_LIMIT).getOrNull().orEmpty()
                setState { copy(feeds = feeds.map { it.toUi() }.toImmutableList(), feedsLoading = false) }
            }
        }

        private fun toggleNubecitaFollow() {
            val state = uiState.value
            if (state.nubecitaFollowInFlight) return
            setState { copy(nubecitaFollowInFlight = true) }
            viewModelScope.launch {
                val followUri = nubecitaFollowUri
                if (followUri == null) {
                    followRepository
                        .follow(NubecitaAccount.DID)
                        .onSuccess { uri ->
                            nubecitaFollowUri = uri
                            setState { copy(nubecitaFollowed = true) }
                            currentAccountRepository.refresh()
                        }.onFailure { sendEffect(NewAccountWelcomeEffect.ShowError) }
                } else {
                    followRepository
                        .unfollow(followUri)
                        .onSuccess {
                            nubecitaFollowUri = null
                            setState { copy(nubecitaFollowed = false) }
                            currentAccountRepository.refresh()
                        }.onFailure { sendEffect(NewAccountWelcomeEffect.ShowError) }
                }
                setState { copy(nubecitaFollowInFlight = false) }
            }
        }

        private fun toggleFeed(uri: String) {
            val pin = uri !in uiState.value.pinnedFeedUris
            setState { copy(pinnedFeedUris = pinnedFeedUris.toggle(uri)) }
            viewModelScope.launch {
                val result = if (pin) pinnedFeedsRepository.pinFeed(uri) else pinnedFeedsRepository.unpinFeed(uri)
                result.onFailure {
                    setState {
                        copy(pinnedFeedUris = if (pin) (pinnedFeedUris - uri).toImmutableSet() else (pinnedFeedUris + uri).toImmutableSet())
                    }
                    sendEffect(NewAccountWelcomeEffect.ShowError)
                }
            }
        }

        private companion object {
            const val ACCOUNTS_LIMIT = 8
            const val FEEDS_LIMIT = 6
        }
    }

private fun <T> Set<T>.toggle(item: T) = (if (item in this) this - item else this + item).toImmutableSet()

private fun WelcomeStep.toAnalytics(): OnboardingStep =
    when (this) {
        WelcomeStep.Welcome -> OnboardingStep.Welcome
        WelcomeStep.Interests -> OnboardingStep.Interests
        WelcomeStep.Follow -> OnboardingStep.Follow
        WelcomeStep.Feeds -> OnboardingStep.Feeds
    }

private fun SuggestedAccount.toUi() = WelcomeAccountUi(did = did, handle = handle, displayName = displayName, avatarUrl = avatarUrl, description = description)

private fun SuggestedFeed.toUi() = WelcomeFeedUi(uri = uri, displayName = displayName, creatorHandle = creatorHandle, avatarUrl = avatarUrl, description = description)
