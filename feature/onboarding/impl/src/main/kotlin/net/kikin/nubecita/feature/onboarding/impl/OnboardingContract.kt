package net.kikin.nubecita.feature.onboarding.impl

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState

/**
 * Pure-UI VM state for the onboarding flow. Today there is no observable
 * VM-owned state worth surfacing — the pager owns its `currentPage` in
 * the Composable per the project's "PagerState lives in the Composable,
 * like LazyListState" convention. We keep the `UiState` marker for
 * uniformity so the screen still wires up `viewModel.uiState` and any
 * future surface (e.g. an A/B copy variant tag) lands here without
 * reshaping the screen's collection plumbing.
 */
@Immutable data object OnboardingState : UiState

sealed interface OnboardingEvent : UiEvent {
    /** Skip, on every page but the last. Same exit as [BrowseFirst]. */
    data object Skip : OnboardingEvent

    /** "Browse first" on the last page: into the shell as a guest. */
    data object BrowseFirst : OnboardingEvent

    /**
     * "Sign in" on the last page. The screen has already pushed `Login` above
     * the intro, so once the flag flips the router lands on `[Main, Login]` and
     * Back from the login screen is browsing, not leaving the app.
     */
    data object SignIn : OnboardingEvent
}

/**
 * None today: every exit only marks the intro seen, and `SessionRouter`
 * moves the outer stack when the flag flips. Kept for the MVI shape.
 */
sealed interface OnboardingEffect : UiEffect

/**
 * Per-page content. The enum is the single source of truth for "what
 * pages exist + in what order" — `totalPages` is `entries.size`, and the
 * pager reads `entries[index]` directly. Adding a third page (filed for
 * follow-up if the team retracts the 2-page decision) means appending
 * one enum entry plus three string resources.
 */
internal enum class OnboardingPage(
    @param:StringRes val eyebrow: Int,
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
) {
    Welcome(
        eyebrow = R.string.onboarding_page_welcome_eyebrow,
        title = R.string.onboarding_page_welcome_title,
        body = R.string.onboarding_page_welcome_body,
    ),
    Android(
        eyebrow = R.string.onboarding_page_android_eyebrow,
        title = R.string.onboarding_page_android_title,
        body = R.string.onboarding_page_android_body,
    ),
}
