package net.kikin.nubecita.feature.search.impl

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.actors.ActorRepository
import net.kikin.nubecita.core.analytics.ActorAction
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.InteractActor
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.analytics.SearchPerform
import net.kikin.nubecita.core.analytics.SearchScope
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.signIns
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.FollowOutcome
import net.kikin.nubecita.core.postinteractions.FollowOverlay
import net.kikin.nubecita.core.postinteractions.FollowToggle
import net.kikin.nubecita.core.postinteractions.withFollowOverride
import net.kikin.nubecita.data.models.ActorUi
import net.kikin.nubecita.feature.search.impl.data.SearchFirstPages
import net.kikin.nubecita.feature.search.impl.data.withFollowOverride
import javax.inject.Inject

/**
 * Presenter for the Search People tab. Reactive on a
 * [MutableStateFlow] of [FetchKey] — the screen Composable's
 * `LaunchedEffect(parentState.currentQuery)` calls [setQuery] whenever
 * the parent [SearchViewModel] emits a new debounced query, and
 * [SearchActorsEvent.Retry] updates the key from inside [handleEvent].
 *
 * The init pipeline runs:
 *
 *   fetchKey
 *     .onEach { setState(currentQuery) }
 *     .mapLatest { key -> if (blank) reset to Idle else runFirstPage(key) }
 *     .launchIn(viewModelScope)
 *
 * `mapLatest` cancels the prior in-flight fetch on a new key. Retry
 * bumps an internal incarnation token so the pipeline fires even when
 * the query hasn't changed. The blank branch lives INSIDE `mapLatest`
 * (rather than upstream via `.filter`) so a blank emission also
 * cancels any in-flight `runFirstPage` and resets `loadStatus` to
 * `Idle` — without this, clearing the search field after a load would
 * leave the stale `Loaded` (or `InitialLoading`) state visible.
 *
 * Does NOT inject the parent [SearchViewModel] — Hilt-injecting
 * ViewModels into each other is a smell. The screen Composable is the
 * orchestration seam.
 *
 * `loadMore` carries a stale-completion guard: captures the current
 * [FetchKey] at start, verifies it's unchanged before applying the
 * append. Prevents a stale page-N completion from being spliced onto
 * a different query's `Loaded` list after the user typed past the
 * pagination boundary. Inherited from vrba.6's code-quality lesson.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class SearchActorsViewModel
    @Inject
    constructor(
        private val repository: ActorRepository,
        private val firstPages: SearchFirstPages,
        private val followToggle: FollowToggle,
        private val followOverlay: FollowOverlay,
        private val sessionStateProvider: SessionStateProvider,
        private val analytics: AnalyticsClient,
    ) : MviViewModel<SearchActorsState, SearchActorsEvent, SearchActorsEffect>(SearchActorsState()) {
        private data class FetchKey(
            val query: String,
            /** Bumps on [SearchActorsEvent.Retry] to force a re-emit when query didn't change. */
            val incarnation: Int,
            /** Whether the query arrived via a recent-search tap (for search_perform). */
            val fromRecent: Boolean,
            /** The store's submission counter: an explicit re-submit of the same text is a new search. */
            val submission: Int,
            /** A re-read after a guest signed in: what is on screen stays up until it lands. */
            val quiet: Boolean = false,
        )

        private val fetchKey = MutableStateFlow(FetchKey(query = "", incarnation = 0, fromRecent = false, submission = 0))

        init {
            followOverlay.overrides
                .onEach { overrides -> mapLoadedItems { it.withFollowOverride(overrides) } }
                .launchIn(viewModelScope)
            sessionStateProvider.state
                .map { (it as? SessionState.SignedIn)?.did }
                .distinctUntilChanged()
                .onEach { did -> setState { copy(viewerDid = did) } }
                .launchIn(viewModelScope)
            // A guest who signs in with results up re-reads them as the
            // account, so the people they already follow say so.
            sessionStateProvider
                .signIns()
                .onEach { fetchKey.update { it.copy(incarnation = it.incarnation + 1, quiet = true) } }
                .launchIn(viewModelScope)
            fetchKey
                .onEach { key -> setState { copy(currentQuery = key.query) } }
                .mapLatest { key ->
                    if (key.query.isBlank()) {
                        // Reset to Idle on blank — covers initial state and
                        // the user-clears-the-field case. Inside mapLatest
                        // (not upstream `.filter`) so a blank emission ALSO
                        // cancels any in-flight `runFirstPage`, preventing
                        // a stale `Loaded` from landing after the reset.
                        setState { copy(loadStatus = SearchActorsLoadStatus.Idle) }
                    } else {
                        runFirstPage(key)
                    }
                }.launchIn(viewModelScope)
        }

        /** Called by the screen Composable from a `LaunchedEffect(parent.currentQuery)`. */
        fun setQuery(
            query: String,
            fromRecent: Boolean = false,
            submission: Int,
        ) {
            fetchKey.update { it.copy(query = query, fromRecent = fromRecent, submission = submission, quiet = false) }
        }

        override fun handleEvent(event: SearchActorsEvent) {
            when (event) {
                SearchActorsEvent.LoadMore -> loadMore()
                SearchActorsEvent.Retry ->
                    fetchKey.update { it.copy(incarnation = it.incarnation + 1, quiet = false) }
                SearchActorsEvent.ClearQueryClicked ->
                    sendEffect(SearchActorsEffect.NavigateToClearQuery)
                is SearchActorsEvent.ActorTapped ->
                    sendEffect(SearchActorsEffect.NavigateToProfile(event.handle))
                is SearchActorsEvent.FollowTapped -> onFollowTapped(event.did)
            }
        }

        /**
         * Optimistic follow / unfollow through the shared [FollowToggle]: the toggle owns what the
         * row becomes (flip now, confirm, or flip back on failure); this keeps the analytics, which
         * fire on success only, and the error message for the screen.
         */
        private fun onFollowTapped(did: String) {
            if (did == uiState.value.viewerDid) return
            val actor = loadedItems().find { it.did == did } ?: return
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(SearchActorsEffect.RequireSignIn(PendingAction.Follow(did), SignInTrigger.Follow))
                return
            }
            followToggle.toggleActor(
                scope = viewModelScope,
                actor = actor,
                updateActor = { transform -> updateActor(did, transform) },
            ) { outcome ->
                when (outcome) {
                    FollowOutcome.Followed -> analytics.log(InteractActor(ActorAction.Follow, PostSurface.Search))
                    FollowOutcome.Unfollowed -> analytics.log(InteractActor(ActorAction.Unfollow, PostSurface.Search))
                    FollowOutcome.FollowFailed -> sendEffect(SearchActorsEffect.FollowFailed(wasUnfollow = false))
                    FollowOutcome.UnfollowFailed -> sendEffect(SearchActorsEffect.FollowFailed(wasUnfollow = true))
                }
            }
        }

        private fun List<ActorUi>.withOverlay(): ImmutableList<ActorUi> {
            val overrides = followOverlay.current()
            return map { it.withFollowOverride(overrides) }.toImmutableList()
        }

        private fun mapLoadedItems(transform: (ActorUi) -> ActorUi) {
            setState {
                val status = loadStatus as? SearchActorsLoadStatus.Loaded ?: return@setState this
                copy(loadStatus = status.copy(items = status.items.map(transform).toImmutableList()))
            }
        }

        private fun loadedItems(): List<ActorUi> = (uiState.value.loadStatus as? SearchActorsLoadStatus.Loaded)?.items.orEmpty()

        /** Rewrites one row of the loaded list on the CURRENT state; a no-op when the list moved on. */
        private fun updateActor(
            did: String,
            transform: (ActorUi) -> ActorUi,
        ) {
            setState {
                val status = loadStatus as? SearchActorsLoadStatus.Loaded ?: return@setState this
                copy(
                    loadStatus =
                        status.copy(
                            items = status.items.map { if (it.did == did) transform(it) else it }.toImmutableList(),
                        ),
                )
            }
        }

        private suspend fun runFirstPage(key: FetchKey) {
            val keep =
                key.quiet &&
                    uiState.value.loadStatus.let { it is SearchActorsLoadStatus.Loaded || it is SearchActorsLoadStatus.Empty }
            if (!keep) setState { copy(loadStatus = SearchActorsLoadStatus.InitialLoading) }
            firstPages
                .people(query = key.query, submission = key.submission)
                .onSuccess { page ->
                    // search_perform fires on a completed People search (incl. empty);
                    // the query text is never attached. A re-read after sign-in
                    // is not a search the reader made.
                    if (!key.quiet) analytics.log(SearchPerform(scope = SearchScope.People, fromRecent = key.fromRecent))
                    val nextStatus =
                        if (page.items.isEmpty()) {
                            SearchActorsLoadStatus.Empty
                        } else {
                            SearchActorsLoadStatus.Loaded(
                                items = page.items.withOverlay(),
                                nextCursor = page.nextCursor,
                                endReached = page.nextCursor == null,
                            )
                        }
                    setState { copy(loadStatus = nextStatus) }
                }.onFailure { throwable ->
                    if (keep) return@onFailure
                    setState {
                        copy(loadStatus = SearchActorsLoadStatus.InitialError(throwable.toSearchActorsError()))
                    }
                }
        }

        private fun loadMore() {
            val status = uiState.value.loadStatus
            if (status !is SearchActorsLoadStatus.Loaded) return
            if (status.endReached) return
            if (status.isAppending) return

            setState { copy(loadStatus = status.copy(isAppending = true)) }
            val cursor = status.nextCursor
            val capturedKey = fetchKey.value
            viewModelScope.launch {
                repository
                    .searchActors(query = capturedKey.query, cursor = cursor)
                    .onSuccess { page ->
                        // Stale-completion guard: if the user typed past
                        // this fetch's boundary (or hit Retry) while
                        // it was in flight, the mapLatest pipeline has
                        // already moved the state on. Don't splice old-
                        // query results onto a new-query list.
                        if (fetchKey.value != capturedKey) return@onSuccess
                        val current = uiState.value.loadStatus as? SearchActorsLoadStatus.Loaded ?: return@onSuccess
                        val appended = (current.items + page.items.withOverlay()).toImmutableList()
                        setState {
                            copy(
                                loadStatus =
                                    current.copy(
                                        items = appended,
                                        nextCursor = page.nextCursor,
                                        endReached = page.nextCursor == null,
                                        isAppending = false,
                                    ),
                            )
                        }
                    }.onFailure { throwable ->
                        // Same stale guard for failures.
                        if (fetchKey.value != capturedKey) return@onFailure
                        val current = uiState.value.loadStatus as? SearchActorsLoadStatus.Loaded ?: return@onFailure
                        setState { copy(loadStatus = current.copy(isAppending = false)) }
                        sendEffect(SearchActorsEffect.ShowAppendError(throwable.toSearchActorsError()))
                    }
            }
        }
    }
