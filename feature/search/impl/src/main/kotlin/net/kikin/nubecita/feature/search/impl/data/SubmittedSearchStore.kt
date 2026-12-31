package net.kikin.nubecita.feature.search.impl.data

import dagger.hilt.android.scopes.ActivityRetainedScoped
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The result tabs of a submitted search. */
internal enum class SearchTab { POSTS, PEOPLE, FEEDS, PACKS }

/**
 * What was searched, and how the results are being narrowed.
 *
 * [submission] counts explicit submits across the whole process, so submitting
 * the same text again is a new search with a new cache key rather than a replay
 * of the cached first page.
 */
internal data class SubmittedSearch(
    val query: String,
    val fromRecent: Boolean,
    val filters: PostSearchFilters = PostSearchFilters(),
    val selectedTab: SearchTab = SearchTab.POSTS,
    val isFilterSheetOpen: Boolean = false,
    val submission: Int = 1,
)

/**
 * Numbers the submitted searches of the whole process. Shared by every app window, because
 * [SearchFirstPages] is: a number used twice would answer a new search with an old first page.
 */
@Singleton
internal class SearchSubmissions
    @Inject
    constructor() {
        private var last = 0

        @Synchronized
        fun next(): Int = ++last
    }

/**
 * The one place the submitted search lives. The Search screen writes it; the
 * result tabs read it to know what to fetch; anything outside the Search
 * screen (such as a second pane) can observe it too, which is why it is not
 * ViewModel state. Each app window has its own, so two windows can search for
 * different things.
 *
 * Every mutator is a no-op when nothing is submitted, so a late write from a
 * screen that is going away cannot resurrect a cleared search.
 */
@ActivityRetainedScoped
internal class SubmittedSearchStore
    @Inject
    constructor(
        private val submissions: SearchSubmissions,
    ) {
        private val _submitted = MutableStateFlow<SubmittedSearch?>(null)

        /** The current search, or null when nothing is submitted. */
        val submitted: StateFlow<SubmittedSearch?> = _submitted

        /**
         * Starts a new search for [query]. Filters and the selected tab of a
         * search already in progress carry over to the new one.
         */
        @Synchronized
        fun submit(
            query: String,
            fromRecent: Boolean,
        ) {
            val current = _submitted.value
            _submitted.value =
                SubmittedSearch(
                    query = query,
                    fromRecent = fromRecent,
                    filters = current?.filters ?: PostSearchFilters(),
                    selectedTab = current?.selectedTab ?: SearchTab.POSTS,
                    isFilterSheetOpen = current?.isFilterSheetOpen ?: false,
                    submission = submissions.next(),
                )
        }

        /** Ends the search; the next [submit] starts from default filters. */
        @Synchronized
        fun clear() {
            _submitted.value = null
        }

        @Synchronized
        fun updateFilters(transform: (PostSearchFilters) -> PostSearchFilters) {
            val current = _submitted.value ?: return
            _submitted.value = current.copy(filters = transform(current.filters))
        }

        @Synchronized
        fun selectTab(tab: SearchTab) {
            val current = _submitted.value ?: return
            _submitted.value = current.copy(selectedTab = tab)
        }

        @Synchronized
        fun setFilterSheetOpen(open: Boolean) {
            val current = _submitted.value ?: return
            _submitted.value = current.copy(isFilterSheetOpen = open)
        }
    }
