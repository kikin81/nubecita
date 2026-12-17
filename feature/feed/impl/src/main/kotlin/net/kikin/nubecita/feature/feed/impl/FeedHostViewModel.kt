package net.kikin.nubecita.feature.feed.impl

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.auth.SessionEndNotice
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.feeds.PinnedFeedsResult
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.profile.NubecitaAccount
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import timber.log.Timber
import javax.inject.Inject

/**
 * Thin host presenter for the feed switcher. Owns the pinned-feed chip
 * list and the current selection only — it MUST NOT own per-feed timeline
 * state (that lives on each retained [FeedViewModel] keyed by `feedUri`).
 *
 * On init it starts observing the Room-cached pinned-feed directory
 * ([PinnedFeedsRepository.observePinnedFeeds]) and kicks off a network
 * refresh ([PinnedFeedsRepository.refresh]) to keep the cache warm.
 * [FeedHostEvent.SelectFeed] / [FeedHostEvent.SelectList] switch the
 * active feed and persist the choice so it survives relaunch.
 * [FeedHostEvent.Retry] triggers a new refresh.
 *
 * A signed-out reader gets Discover and nothing else: there is no Following
 * timeline to show them, and the pinned-feed cache is not read at all. That
 * table is not keyed by account and can still hold the last account's pins.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FeedHostViewModel
    @Inject
    constructor(
        private val pinnedFeedsRepository: PinnedFeedsRepository,
        private val userPreferencesRepository: UserPreferencesRepository,
        private val currentAccountRepository: CurrentAccountRepository,
        private val actorProfileRepository: ActorProfileRepository,
        private val sessionStateProvider: SessionStateProvider,
        private val sessionEndNotice: SessionEndNotice,
    ) : MviViewModel<FeedHostState, FeedHostEvent, FeedHostEffect>(FeedHostState()) {
        // Declared before init: Kotlin runs initializers and init blocks in order,
        // and observeAndRefresh() reads them.
        private var lastResult: PinnedFeedsResult? = null
        private var lastRefreshFailed = false

        /** The persisted selection, read once before the first pinned-feed emission. */
        private var persistedUri: String? = null

        /** The latest pinned feeds, so a fallback change can re-resolve the selection. */
        private var latestFeeds: List<PinnedFeedUi>? = null

        /** True once the user taps a feed this session; their choice then always wins. */
        private var userSelected = false

        /**
         * True while the account follows nobody, or only @nubecita.app: its
         * Following timeline is empty or nearly so, so the host opens Discover.
         */
        private var discoverFallback = false

        /** True while the reader is signed out and the host shows Discover only. */
        private var guest = false

        init {
            sessionEndNotice.pending
                .onEach { pending -> setState { copy(showSessionEnded = pending) } }
                .launchIn(viewModelScope)
            viewModelScope.launch {
                // Wait for the session first: a signed-in reader at cold start
                // is Loading before it is SignedIn, and reading the account's
                // pinned feeds is only right once that is known.
                if (sessionStateProvider.state.first { it !is SessionState.Loading } is SessionState.SignedOut) {
                    showGuestFeeds()
                    sessionStateProvider.state.first { it is SessionState.SignedIn }
                    // Signed in from here. Keep the reader on the feed they
                    // were reading while the account's own feeds load beside
                    // it, rather than jumping to a choice persisted earlier.
                    guest = false
                    userSelected = true
                    setState { copy(isGuest = false) }
                }
                observeAndRefresh()
                observeDiscoverFallback()
            }
        }

        override fun handleEvent(event: FeedHostEvent) {
            when (event) {
                // Nothing to load for a guest: the refresh reads the account's
                // preferences, which needs a session and would only fail.
                FeedHostEvent.Load, FeedHostEvent.Retry -> if (!guest) triggerRefresh()
                is FeedHostEvent.SelectFeed -> select(event.uri)
                is FeedHostEvent.SelectList -> select(event.uri)
                FeedHostEvent.DismissSessionEnded -> sessionEndNotice.dismiss()
            }
        }

        /** Discover as the only chip, selected, without reading the pinned-feed cache or the network. */
        private fun showGuestFeeds() {
            guest = true
            setState {
                copy(
                    status = FeedHostStatus.Ready,
                    feedChips = persistentListOf(GUEST_DISCOVER_CHIP),
                    pinnedLists = persistentListOf(),
                    selectedFeedUri = PinnedFeedsRepository.DISCOVER_FEED_URI,
                    isGuest = true,
                )
            }
        }

        /**
         * Reads the persisted feed selection once, then sets up a perpetual
         * observer on the Room cache and concurrently fires the first network
         * refresh. The observer is the single source of truth for [FeedHostState]
         * updates; [refresh] just keeps the cache warm.
         */
        private fun observeAndRefresh() {
            viewModelScope.launch {
                // Read the persisted selection BEFORE starting the flow
                // collector so the first emission can validate against it. A
                // DataStore IOException here is non-fatal — we simply skip
                // restoring the selection (Following is the implicit default).
                persistedUri =
                    runCatching {
                        userPreferencesRepository.lastSelectedFeedUri.first()
                    }.getOrNull()

                // Fire the first network refresh concurrently. The DB update it
                // produces will drive a new emission from observePinnedFeeds().
                // On failure emit ShowError — the cache (or fallback) keeps the Feed usable.
                launch { refreshPinnedFeeds() }

                pinnedFeedsRepository
                    .observePinnedFeeds()
                    .onEach { result -> applyResult(result) }
                    .catch { throwable ->
                        // observePinnedFeeds() should never throw (Room errors
                        // surface as terminal DB errors — extremely rare). Guard
                        // anyway so the host never stays stuck in Loading.
                        Timber.tag(TAG).e(throwable, "observePinnedFeeds collector failed")
                        applyUnexpectedFailure()
                    }.collect()
            }
        }

        /** Kicks off a background refresh without blocking the UI. */
        private fun triggerRefresh() {
            viewModelScope.launch { refreshPinnedFeeds() }
        }

        /**
         * Refresh from the network and remember whether it worked: the fallback
         * chips are an error only when they are there because the pinned feeds
         * could not be read, not when the account simply has nothing pinned.
         */
        private suspend fun refreshPinnedFeeds() {
            pinnedFeedsRepository
                .refresh()
                .onSuccess {
                    lastRefreshFailed = false
                    updateStatus()
                }.onFailure {
                    lastRefreshFailed = true
                    updateStatus()
                    sendEffect(FeedHostEffect.ShowError)
                }
        }

        /**
         * Re-derive [FeedHostStatus] after a refresh outcome. A no-op until the
         * first result arrives: [lastResult] is set only by [applyResult], which
         * leaves Loading in the same step.
         */
        private fun updateStatus() {
            val result = lastResult ?: return
            setState { copy(status = statusFor(result)) }
        }

        // ErrorFallback means "we couldn't read your pinned feeds, showing
        // defaults" (see FeedHostStatus). The defaults alone are not that: an
        // account with nothing pinned (every new account) gets them too, and a
        // Retry chip there could never succeed.
        private fun statusFor(result: PinnedFeedsResult): FeedHostStatus {
            val couldNotReadPinned = result.usedFallback && lastRefreshFailed
            return if (couldNotReadPinned) FeedHostStatus.ErrorFallback else FeedHostStatus.Ready
        }

        private fun applyResult(result: PinnedFeedsResult) {
            lastResult = result
            latestFeeds = result.feeds
            val validated = resolveSelection(result.feeds)
            val lists = result.feeds.filter { it.kind == FeedKind.List }
            val chips = result.feeds.filter { it.kind != FeedKind.List }
            setState {
                copy(
                    status = statusFor(result),
                    feedChips = chips.toImmutableList(),
                    pinnedLists = lists.toImmutableList(),
                    selectedFeedUri = validated,
                )
            }
            // Do NOT emit ShowError here: usedFallback is the normal new-install / nothing-pinned
            // state, not a failure. ShowError fires only when refresh() returns Result.failure.
        }

        /**
         * Watches the account's follow count. Exactly one follow costs one
         * profile read of @nubecita.app to tell "follows only Nubecita" apart;
         * a failed read counts as a real follow, so the fallback stays off.
         */
        private fun observeDiscoverFallback() {
            viewModelScope.launch {
                currentAccountRepository.account
                    .map { it?.followsCount }
                    .distinctUntilChanged()
                    .mapLatest { count ->
                        when (count) {
                            0L -> true
                            1L ->
                                actorProfileRepository
                                    .fetchProfile(NubecitaAccount.DID)
                                    .getOrNull()
                                    ?.viewerFollowingUri != null
                            else -> false
                        }
                    }.distinctUntilChanged()
                    .collect { active ->
                        discoverFallback = active
                        val feeds = latestFeeds ?: return@collect
                        setState { copy(selectedFeedUri = resolveSelection(feeds)) }
                    }
            }
        }

        /**
         * The feed to show: the user's tap this session, else Discover (or the
         * first pinned feed) while the fallback is on, else the persisted
         * choice. Validated so a feed that is no longer pinned falls back.
         */
        private fun resolveSelection(feeds: List<PinnedFeedUi>): String {
            val candidate =
                when {
                    userSelected -> uiState.value.selectedFeedUri
                    discoverFallback ->
                        feeds.firstOrNull { it.uri == PinnedFeedsRepository.DISCOVER_FEED_URI }?.uri
                            ?: feeds.firstOrNull { it.kind != FeedKind.List }?.uri
                    else -> persistedUri
                }
            return pinnedFeedsRepository.validateSelectedFeedUri(candidate, feeds)
        }

        private fun applyUnexpectedFailure() {
            // The collector is gone, so no result is current any more: without
            // this a later successful refresh would re-derive Ready from the
            // stale one and hide the failure.
            lastResult = null
            setState {
                copy(
                    status = FeedHostStatus.ErrorFallback,
                    feedChips = persistentListOf(FOLLOWING_FALLBACK_CHIP),
                    pinnedLists = persistentListOf(),
                    selectedFeedUri = PinnedFeedsRepository.FOLLOWING_FEED_URI,
                )
            }
            sendEffect(FeedHostEffect.ShowError)
        }

        private fun select(uri: String) {
            if (uri == uiState.value.selectedFeedUri) return
            val isValid = (uiState.value.feedChips + uiState.value.pinnedLists).any { it.uri == uri }
            if (!isValid) return
            userSelected = true
            setState { copy(selectedFeedUri = uri) }
            viewModelScope.launch {
                userPreferencesRepository.setLastSelectedFeedUri(uri)
            }
        }

        private companion object {
            private const val TAG = "FeedHostVM"

            /**
             * Last-resort chip used only on the unexpected `observePinnedFeeds()`
             * collector failure path so the host always has a renderable feed.
             */
            val FOLLOWING_FALLBACK_CHIP =
                PinnedFeedUi(
                    id = PinnedFeedsRepository.FOLLOWING_FEED_URI,
                    uri = PinnedFeedsRepository.FOLLOWING_FEED_URI,
                    kind = FeedKind.Following,
                    displayName = "Following",
                    avatarUrl = null,
                )

            /**
             * A signed-out reader's only chip. The same id and name as the
             * repository's default Discover chip, so it renders identically
             * (the local glyph, no hydration call).
             */
            val GUEST_DISCOVER_CHIP =
                PinnedFeedUi(
                    id = "whats-hot",
                    uri = PinnedFeedsRepository.DISCOVER_FEED_URI,
                    kind = FeedKind.Generator,
                    displayName = "Discover",
                    avatarUrl = null,
                )
        }
    }
