package net.kikin.nubecita.feature.search.impl.pane

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.postinteractions.FollowOutcome
import net.kikin.nubecita.core.postinteractions.FollowOverlay
import net.kikin.nubecita.core.postinteractions.FollowToggle
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.withFollowOverride
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.feature.search.impl.applyInteractions
import net.kikin.nubecita.feature.search.impl.data.FeedPinToggle
import net.kikin.nubecita.feature.search.impl.data.PinOutcome
import net.kikin.nubecita.feature.search.impl.data.PostSearchFilters
import net.kikin.nubecita.feature.search.impl.data.SearchFirstPages
import net.kikin.nubecita.feature.search.impl.data.SubmittedSearch
import net.kikin.nubecita.feature.search.impl.data.SubmittedSearchStore
import net.kikin.nubecita.feature.search.impl.data.withFollowOverride
import net.kikin.nubecita.feature.search.impl.data.withPinnedFrom
import javax.inject.Inject

/**
 * Presenter for the Search tab's second pane.
 *
 * The mode is a projection of [SubmittedSearchStore.submitted]: [SearchPaneMode.Explore]
 * with no search, [SearchPaneMode.Summary] with one. The pane is composed in the list-detail
 * scene's placeholder slot, so this ViewModel is scoped to the logged-in shell entry and
 * survives tab switches and fold changes; it holds what `rememberSaveable` cannot keep there
 * (scroll positions, "Show more" toggles).
 *
 * The Summary's scroll position starts over whenever the searched query or filters change;
 * Explore's is kept across searches. Changing only the result tab keeps both.
 *
 * **Summary content.** The four sections read the same [SearchFirstPages] entries the result
 * tabs do, keyed by the store's (query, filters, submission) so the pane and a tab of the same
 * search share one request. Posts depend on the filters; people, feeds and packs do not, so a filter
 * change reloads the posts section only. A section re-reads when [SearchFirstPages.version]
 * moves (a tab refreshed, or the session changed; no tab refreshes yet), without going back to Loading, and a failed
 * re-read keeps the rows it had; but when the signed-in account changes the sections are
 * cleared first, so a failed re-read shows Error and never the previous account's rows. A new
 * search cancels the requests of the old one.
 *
 * Follow and pin go through the primitives the People and Feeds tabs use ([FollowToggle] over
 * [FollowOverlay], [FeedPinToggle] over the pinned-feeds stream), so the three surfaces agree.
 * The pane logs no analytics: it never reports a search of its own.
 *
 * The top post is projected through [PostInteractionsCache] with the Posts tab's own
 * [applyInteractions], and re-projected on every cache emission: its counts follow a like or
 * repost made anywhere, and when the viewer deletes it the next surviving post of the first
 * page takes its place (the section is hidden when none survives).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class SearchPaneViewModel
    @Inject
    constructor(
        private val store: SubmittedSearchStore,
        private val firstPages: SearchFirstPages,
        private val followToggle: FollowToggle,
        private val followOverlay: FollowOverlay,
        private val pinToggle: FeedPinToggle,
        private val interactionsCache: PostInteractionsCache,
        pinnedFeedsRepository: PinnedFeedsRepository,
        private val sessionStateProvider: SessionStateProvider,
    ) : MviViewModel<SearchPaneState, SearchPaneEvent, SearchPaneEffect>(SearchPaneState()) {
        /** What the posts section was requested for. */
        private data class PostsKey(
            val query: String,
            val filters: PostSearchFilters,
            val submission: Int,
        )

        /** What the people, feeds and packs sections were requested for. */
        private data class QueryKey(
            val query: String,
            val submission: Int,
        )

        private fun SubmittedSearch.postsKey() = PostsKey(query, filters, submission)

        /**
         * A section's request key, taken from the search the pane's state currently shows (the one
         * [onSubmittedChanged] adopted), never straight from the store: a section can then never
         * see a key before its header and results have been reset for it.
         */
        private fun <K : Any> adopted(key: (SubmittedSearch) -> K): Flow<K?> = uiState.map { state -> (state.mode as? SearchPaneMode.Summary)?.let { key(it.search) } }.distinctUntilChanged()

        private fun SubmittedSearch.queryKey() = QueryKey(query, submission)

        private val retries = SummarySection.entries.associateWith { MutableStateFlow(0) }

        /** Latest pinned feed URIs; applied to every feeds page as it lands. */
        private var currentPinnedUris: Set<String> = emptySet()

        /**
         * The posts first page the top post was picked from, with the search and viewer it was
         * applied for. Kept so a cache emission can re-pick: the top post carries the viewer's
         * likes and reposts, and a post the viewer deleted gives way to the next surviving one.
         */
        private data class TopPostSource(
            val key: PostsKey,
            val viewerDid: String?,
            val items: ImmutableList<FeedItemUi.Single>,
        )

        private var topPostSource: TopPostSource? = null

        /** The first post of [items] that survives the cache (deleted posts drop out), merged. */
        private fun topPostOf(
            items: ImmutableList<FeedItemUi.Single>,
            interactions: PersistentMap<String, PostInteractionState>,
        ): FeedItemUi.Single? = items.applyInteractions(interactions).firstOrNull()

        /**
         * Whether the reader is a guest. Not derivable from [SearchPaneState.viewerDid], which is
         * null both for a guest and while the session is still loading.
         */
        private val isGuest =
            sessionStateProvider.state
                .map { it is SessionState.SignedOut }
                .distinctUntilChanged()

        init {
            store.submitted
                .onEach { search -> onSubmittedChanged(search) }
                .launchIn(viewModelScope)
            var wasGuest = false
            sessionStateProvider.state
                .onEach { state ->
                    val did = (state as? SessionState.SignedIn)?.did
                    onViewerChanged(did, fromGuest = wasGuest && did != null)
                    if (state !is SessionState.Loading) wasGuest = state is SessionState.SignedOut
                }.launchIn(viewModelScope)
            followOverlay.overrides
                .onEach { overrides ->
                    updateSummary { copy(people = people.map { it.withFollowOverride(overrides) }.toImmutableList()) }
                }.launchIn(viewModelScope)
            // The same projection the Posts tab applies, so a like there (or anywhere) shows on the
            // pane's card, and a deleted top post is replaced by the next one from the page.
            interactionsCache.state
                .onEach { interactions ->
                    setState {
                        val summary = mode as? SearchPaneMode.Summary ?: return@setState this
                        val source = topPostSource ?: return@setState this
                        if (summary.postsStatus != SummarySectionStatus.Loaded) return@setState this
                        if (source.key != summary.search.postsKey() || source.viewerDid != viewerDid) return@setState this
                        // The cache emits for every post in the app; most emissions leave this card as it is.
                        val topPost = topPostOf(source.items, interactions)
                        if (topPost == summary.topPost) return@setState this
                        copy(mode = summary.copy(topPost = topPost))
                    }
                }.launchIn(viewModelScope)
            pinnedFeedsRepository
                .observePinnedFeeds()
                .map { result -> result.feeds.map { it.uri }.toSet() }
                .onEach { uris ->
                    currentPinnedUris = uris
                    updateSummary { copy(feeds = feeds.map { it.withPinnedFrom(uris) }.toImmutableList()) }
                }.launchIn(viewModelScope)

            loadSection(
                section = SummarySection.Posts,
                keyOf = { it.postsKey() },
                fetch = { key -> firstPages.posts(key.query, key.filters, key.submission) },
                onLoaded = { page, viewer ->
                    // Runs inside the apply-time guard below, so the source is recorded only for
                    // the adopted search and viewer.
                    topPostSource = TopPostSource(search.postsKey(), viewer, page.items)
                    copy(
                        hitsTotal = page.hitsTotal,
                        topPost = topPostOf(page.items, interactionsCache.state.value),
                        postsStatus = SummarySectionStatus.Loaded,
                    )
                },
                onFailed = { copy(postsStatus = postsStatus.afterFailure()) },
                // The public AppView refuses post search (403): a guest's section asks for nothing.
                onSignInRequired = { copy(postsStatus = SummarySectionStatus.SignInRequired) },
            )
            loadSection(
                section = SummarySection.People,
                keyOf = { it.queryKey() },
                fetch = { key -> firstPages.people(key.query, key.submission) },
                onLoaded = { page, _ ->
                    val overrides = followOverlay.current()
                    copy(
                        people =
                            page.items
                                .take(SUMMARY_ROWS)
                                .map { it.withFollowOverride(overrides) }
                                .toImmutableList(),
                        peopleStatus = SummarySectionStatus.Loaded,
                    )
                },
                onFailed = { copy(peopleStatus = peopleStatus.afterFailure()) },
            )
            loadSection(
                section = SummarySection.Feeds,
                keyOf = { it.queryKey() },
                fetch = { key -> firstPages.feeds(key.query, key.submission) },
                onLoaded = { page, _ ->
                    copy(
                        feeds =
                            page.items
                                .take(SUMMARY_ROWS)
                                .map { it.withPinnedFrom(currentPinnedUris) }
                                .toImmutableList(),
                        feedsStatus = SummarySectionStatus.Loaded,
                    )
                },
                onFailed = { copy(feedsStatus = feedsStatus.afterFailure()) },
            )
            loadSection(
                section = SummarySection.Packs,
                keyOf = { it.queryKey() },
                fetch = { key -> firstPages.packs(key.query, key.submission) },
                onLoaded = { page, _ ->
                    copy(packs = page.items.take(SUMMARY_PACK_ROWS).toImmutableList(), packsStatus = SummarySectionStatus.Loaded)
                },
                onFailed = { copy(packsStatus = packsStatus.afterFailure()) },
            )
        }

        override fun handleEvent(event: SearchPaneEvent) {
            when (event) {
                is SearchPaneEvent.ScrollSaved -> onScrollSaved(event)
                SearchPaneEvent.FeedsExpansionToggled -> setState { copy(feedsExpanded = !feedsExpanded) }
                SearchPaneEvent.AccountsExpansionToggled -> setState { copy(accountsExpanded = !accountsExpanded) }
                SearchPaneEvent.PacksExpansionToggled -> setState { copy(packsExpanded = !packsExpanded) }
                is SearchPaneEvent.FilterRemoved -> store.updateFilters { it.without(event.filter) }
                SearchPaneEvent.EditFiltersClicked -> store.setFilterSheetOpen(true)
                is SearchPaneEvent.SeeAllClicked -> store.selectTab(event.tab)
                is SearchPaneEvent.RetrySection -> retry(event.section)
                is SearchPaneEvent.PostTapped -> sendEffect(SearchPaneEffect.NavigateToPost(event.uri))
                is SearchPaneEvent.ActorTapped -> sendEffect(SearchPaneEffect.NavigateToProfile(event.handle))
                is SearchPaneEvent.FeedTapped -> sendEffect(SearchPaneEffect.NavigateToFeed(event.uri, event.displayName))
                is SearchPaneEvent.FollowTapped -> onFollowTapped(event.did)
                is SearchPaneEvent.PinTapped -> onPinTapped(event.uri)
                is SearchPaneEvent.PackTapped -> sendEffect(SearchPaneEffect.NavigateToPack(event.uri))
            }
        }

        private fun SummarySectionStatus.afterFailure() = if (this == SummarySectionStatus.Loaded) this else SummarySectionStatus.Error

        /**
         * Runs one section: whenever its key changes, [SearchFirstPages.version] moves, the account
         * changes or the section is retried, [fetch] the first page and apply it with [onLoaded] /
         * [onFailed]. The key ([keyOf] of the adopted search) comes from the adopted state
         * ([adopted]), never straight from the store, and a superseded request is cancelled by
         * `mapLatest`.
         *
         * Cancellation is not enough on its own: the key collector is parked in `combine`'s `yield()`
         * until a posted message runs, so a second search can be adopted before the first one's
         * request is cancelled, and that request's page (an in-flight fetch shared with a tab) may
         * resume in between. A result is therefore applied only if the search it was fetched for
         * AND the viewer it was fetched under are still the adopted ones; otherwise it is dropped.
         * Resetting to Loading on a new key is done where the new key is adopted
         * ([onSubmittedChanged]), in the same state change that swaps the header, so a section
         * never shows one search's results under another's header.
         */
        private fun <K : Any, P> loadSection(
            section: SummarySection,
            keyOf: (SubmittedSearch) -> K,
            fetch: suspend (K) -> Result<P>,
            onLoaded: SearchPaneMode.Summary.(page: P, viewerDid: String?) -> SearchPaneMode.Summary,
            onFailed: SearchPaneMode.Summary.() -> SearchPaneMode.Summary,
            onSignInRequired: (SearchPaneMode.Summary.() -> SearchPaneMode.Summary)? = null,
        ) {
            // The account is part of the trigger: after an account change the sections reload even
            // when nothing else moved ([onViewerChanged] has already reset them). So is being a
            // guest, which the did alone cannot tell from a session still loading.
            combine(
                adopted(keyOf),
                firstPages.version,
                retries.getValue(section),
                uiState.map { it.viewerDid }.distinctUntilChanged(),
                isGuest,
            ) { current, _, _, did, guest -> SectionTrigger(current, did, guest) }
                .mapLatest { (current, did, guest) ->
                    if (current == null) return@mapLatest
                    if (guest && onSignInRequired != null) {
                        setState {
                            val summary = mode as? SearchPaneMode.Summary ?: return@setState this
                            if (keyOf(summary.search) != current) return@setState this
                            copy(mode = summary.onSignInRequired())
                        }
                        return@mapLatest
                    }
                    val result = fetch(current)
                    setState {
                        val summary = mode as? SearchPaneMode.Summary ?: return@setState this
                        if (keyOf(summary.search) != current || viewerDid != did) return@setState this
                        copy(mode = summary.run { result.fold(onSuccess = { onLoaded(it, did) }, onFailure = { onFailed() }) })
                    }
                }.launchIn(viewModelScope)
        }

        /**
         * The signed-in account changed: whatever the Summary shows belongs to the previous account
         * (people with their follow state, feeds with their pins), so every section goes back to
         * Loading with its rows cleared. The reload then fails into Error rather than into the old
         * rows. A failed re-read for the SAME account keeps its rows ([afterFailure]).
         *
         * A guest signing in is the exception ([fromGuest]): the rows were read as nobody, so they
         * are not another account's, and they stay up until the account's read replaces them (or,
         * if it fails, for good). Only the posts section, which a guest could not read, starts
         * loading.
         */
        private fun onViewerChanged(
            did: String?,
            fromGuest: Boolean,
        ) {
            setState {
                if (did == viewerDid) return@setState this
                val summary = mode as? SearchPaneMode.Summary
                copy(
                    viewerDid = did,
                    mode = (if (fromGuest) summary?.signedInFromGuest() else summary?.cleared()) ?: mode,
                )
            }
        }

        private fun SearchPaneMode.Summary.signedInFromGuest() = if (postsStatus == SummarySectionStatus.SignInRequired) copy(postsStatus = SummarySectionStatus.Loading) else this

        private fun SearchPaneMode.Summary.cleared() =
            copy(
                hitsTotal = null,
                topPost = null,
                people = persistentListOf(),
                feeds = persistentListOf(),
                packs = persistentListOf(),
                postsStatus = SummarySectionStatus.Loading,
                peopleStatus = SummarySectionStatus.Loading,
                feedsStatus = SummarySectionStatus.Loading,
                packsStatus = SummarySectionStatus.Loading,
            )

        private fun retry(section: SummarySection) {
            updateSummary {
                when (section) {
                    SummarySection.Posts -> copy(postsStatus = SummarySectionStatus.Loading)
                    SummarySection.People -> copy(peopleStatus = SummarySectionStatus.Loading)
                    SummarySection.Feeds -> copy(feedsStatus = SummarySectionStatus.Loading)
                    SummarySection.Packs -> copy(packsStatus = SummarySectionStatus.Loading)
                }
            }
            retries.getValue(section).update { it + 1 }
        }

        /** Rewrites the Summary on the CURRENT state; a no-op in Explore. */
        private fun updateSummary(
            transform: SearchPaneMode.Summary.() -> SearchPaneMode.Summary,
        ) {
            setState {
                val summary = mode as? SearchPaneMode.Summary ?: return@setState this
                copy(mode = summary.transform())
            }
        }

        /**
         * Optimistic follow / unfollow through the shared [FollowToggle], as the People tab does:
         * the toggle owns what the row becomes; this keeps only the error message for the screen.
         * The viewer's own row has no Follow button, and a tap for it is ignored.
         */
        private fun onFollowTapped(did: String) {
            if (did == uiState.value.viewerDid) return
            val actor = (uiState.value.mode as? SearchPaneMode.Summary)?.people?.find { it.did == did } ?: return
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(SearchPaneEffect.RequireSignIn(PendingAction.Follow(did), SignInTrigger.Follow))
                return
            }
            followToggle.toggleActor(
                scope = viewModelScope,
                actor = actor,
                updateActor = { transform -> updateActor(did, transform) },
            ) { outcome ->
                when (outcome) {
                    FollowOutcome.FollowFailed -> sendEffect(SearchPaneEffect.FollowFailed(wasUnfollow = false))
                    FollowOutcome.UnfollowFailed -> sendEffect(SearchPaneEffect.FollowFailed(wasUnfollow = true))
                    FollowOutcome.Followed, FollowOutcome.Unfollowed -> Unit
                }
            }
        }

        private fun updateActor(
            did: String,
            transform: (ActorUi) -> ActorUi,
        ) {
            updateSummary { copy(people = people.map { if (it.did == did) transform(it) else it }.toImmutableList()) }
        }

        /** Optimistic pin / unpin through the shared [FeedPinToggle], as the Feeds tab does. */
        private fun onPinTapped(uri: String) {
            val feed = (uiState.value.mode as? SearchPaneMode.Summary)?.feeds?.find { it.uri == uri } ?: return
            // Pinning needs an account; the reader taps again once signed in.
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(SearchPaneEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other))
                return
            }
            val wasPinned = feed.isPinned
            pinToggle.toggle(
                scope = viewModelScope,
                uri = uri,
                isPinned = wasPinned,
                onOptimistic = { pinned -> setPinned(uri, pinned) },
            ) { outcome ->
                when (outcome) {
                    PinOutcome.Pinned, PinOutcome.Unpinned -> Unit
                    PinOutcome.PinFailed, PinOutcome.UnpinFailed -> {
                        setPinned(uri, wasPinned)
                        sendEffect(SearchPaneEffect.PinFailed(wasUnpin = wasPinned))
                    }
                }
            }
        }

        private fun setPinned(
            uri: String,
            pinned: Boolean,
        ) {
            updateSummary { copy(feeds = feeds.map { if (it.uri == uri) it.copy(isPinned = pinned) else it }.toImmutableList()) }
        }

        /**
         * Adopts the store's search: the mode, the header and the scroll key, and puts every
         * section whose request key changed back to Loading with its old results cleared. Posts
         * depend on the filters; people, feeds and packs only on the query and submission, so a filter
         * change leaves them as they are.
         */
        private fun onSubmittedChanged(search: SubmittedSearch?) {
            val key = search?.let { SummaryKey(it.query, it.filters) }
            setState {
                val summary =
                    search?.let {
                        val previous = (mode as? SearchPaneMode.Summary)?.search
                        val queryChanged = previous == null || previous.queryKey() != it.queryKey()
                        val postsChanged = queryChanged || previous?.filters != it.filters
                        var next = (mode as? SearchPaneMode.Summary)?.copy(search = it) ?: SearchPaneMode.Summary(it)
                        if (postsChanged) {
                            next = next.copy(hitsTotal = null, topPost = null, postsStatus = SummarySectionStatus.Loading)
                        }
                        if (queryChanged) {
                            next =
                                next.copy(
                                    people = persistentListOf(),
                                    feeds = persistentListOf(),
                                    packs = persistentListOf(),
                                    peopleStatus = SummarySectionStatus.Loading,
                                    feedsStatus = SummarySectionStatus.Loading,
                                    packsStatus = SummarySectionStatus.Loading,
                                )
                        }
                        next
                    }
                copy(
                    mode = summary ?: SearchPaneMode.Explore,
                    summaryScroll = if (key != summaryKey) ScrollPosition() else summaryScroll,
                    summaryKey = key,
                )
            }
        }

        private fun onScrollSaved(event: SearchPaneEvent.ScrollSaved) {
            setState {
                if (event.target == ScrollTarget.Summary && event.summaryKey != null && event.summaryKey != summaryKey) {
                    return@setState this
                }
                val target =
                    event.target
                        ?: if (mode is SearchPaneMode.Summary) ScrollTarget.Summary else ScrollTarget.Explore
                when (target) {
                    ScrollTarget.Explore -> copy(exploreScroll = event.position)
                    ScrollTarget.Summary -> copy(summaryScroll = event.position)
                }
            }
        }
    }

/** What a Summary section reloads on: the adopted search's key, the viewer and whether they are a guest. */
private data class SectionTrigger<K>(
    val key: K?,
    val viewerDid: String?,
    val guest: Boolean,
)
