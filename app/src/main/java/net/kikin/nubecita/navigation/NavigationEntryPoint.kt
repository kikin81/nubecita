package net.kikin.nubecita.navigation

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.analytics.VisibleScreen
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.NavKeyDeepLinkMatcher
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.OuterShell
import net.kikin.nubecita.core.common.navigation.SignInAttribution
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.preferences.AutoplayPolicy
import net.kikin.nubecita.core.preferences.CompanionPanelPreference
import net.kikin.nubecita.feature.chats.impl.store.ChatsUnreadCountStore
import net.kikin.nubecita.feature.notifications.impl.store.NotificationsUnreadCountStore
import net.kikin.nubecita.feature.onboarding.impl.welcome.NewAccountOnboardingGate

/**
 * Hilt entry point that exposes the `EntryProviderInstaller` multibindings
 * to the two `NavDisplay` composables. Each set is partitioned by
 * qualifier:
 *
 * - `@OuterShell` — entries for the outer `NavDisplay` in
 *   `MainNavigation` (Splash → Login → Main wrapper).
 * - `@MainShell` — entries for the inner `NavDisplay` hosted inside
 *   `MainShell`, covering the five top-level tabs and any sub-routes
 *   pushed onto a tab's stack.
 *
 * `:feature:*:impl` modules contribute via `@Provides @IntoSet` with the
 * appropriate qualifier annotation; `:app` collects each set and invokes
 * every member inside the matching `NavDisplay`'s `entryProvider { }`
 * block. Composables can't use constructor injection — this entry point
 * is the bridge.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NavigationEntryPoint {
    fun navigator(): Navigator

    @OuterShell
    fun outerEntryProviderInstallers(): Set<@JvmSuppressWildcards EntryProviderInstaller>

    @MainShell
    fun mainShellEntryProviderInstallers(): Set<@JvmSuppressWildcards EntryProviderInstaller>

    /**
     * Hilt-multibound deep-link matchers, contributed by `:feature:*:impl`
     * modules via `@Provides @IntoSet`. `MainActivity.handleIntent`
     * sorts this set by `NavKeyDeepLinkMatcher.patternSpecificity`
     * descending (path-segment count, derived automatically by the
     * `uriDeepLinkMatcher(...)` factory) and scans for the first
     * non-null match. Registration order is therefore irrelevant —
     * specificity ordering is data on each matcher, not on the
     * `@Provides` declaration. See decision nubecita-kf6k.4 for the
     * source-level rationale.
     */
    fun deepLinkMatchers(): Set<@JvmSuppressWildcards NavKeyDeepLinkMatcher>

    fun deepLinkRouter(): DeepLinkRouter

    /** Finishes what a guest tapped once they sign in. */
    fun resumedActionRunner(): ResumedActionRunner

    /**
     * The app-scoped store the composer hands posts to. `MainShell` reports
     * failed sends from it in a shell snackbar with Retry.
     */
    fun outgoingPostStore(): OutgoingPostStore

    /**
     * The process-singleton unread-notifications store, populated by
     * `:feature:notifications:impl`'s `NotificationsPollingObserver` while
     * the app is foregrounded. `MainShell` collects the `StateFlow<Int>`
     * and threads it into `NavigationSuiteItem`'s `badge` slot on the
     * Notifications tab. Reaches across the `:feature:notifications:impl`
     * boundary via this entry point — Composables can't constructor-inject
     * the singleton, and `:app` already depends on the impl module for
     * the qualifier-tagged `EntryProviderInstaller` set.
     */
    fun notificationsUnreadCountStore(): NotificationsUnreadCountStore

    /**
     * Resolves the autoplay preferences against the current connection.
     * `MainShell` collects `gifAutoplayEnabled` and provides it as
     * `LocalGifAutoplayEnabled`, because the GIF embed is an internal leaf of
     * `PostCard` and a parameter would have to cross every post-rendering
     * surface in the app to reach it. Video autoplay does NOT come through
     * here — the feed's ViewModel injects the same policy directly, since it
     * already owns the coordinator bind.
     */
    fun autoplayPolicy(): AutoplayPolicy

    /**
     * The process-singleton chats unread-DM store, populated by
     * `:feature:chats:impl`'s `ChatsUnreadPollingObserver` while the app is
     * foregrounded. `MainShell` collects the `StateFlow<Int>` and threads it
     * into the Chats tab's `badge` slot — mirrors
     * [notificationsUnreadCountStore].
     */
    fun chatsUnreadCountStore(): ChatsUnreadCountStore

    /**
     * The process-singleton analytics sink (`@Singleton`, bound to
     * `FirebaseAnalyticsClient` in production / `NoOpAnalyticsClient` in
     * bench). Both `NavDisplay` hosts (`MainNavigation`'s outer display and
     * `MainShell`'s inner display) reach it through this entry point so the
     * host-layer `TrackScreenViews` composable can emit a manual
     * `screen_view` for each top `NavKey`. Composables can't constructor-
     * inject, and analytics must never be observed from a ViewModel (the
     * screen-tracking concern lives at the host layer, mirroring
     * `LocalMainShellNavState` / `LocalTabReTapSignal`). See nubecita-049f.2.
     */
    fun analyticsClient(): AnalyticsClient

    /**
     * The route on screen across both stacks, written next to each host's
     * `TrackScreenViews` and read by the sign-in gate for its prompts.
     */
    fun visibleScreen(): VisibleScreen

    /** What asked for the latest sign-in; the gate writes it, the login screen reads it. */
    fun signInAttribution(): SignInAttribution

    /**
     * Decides when an account that follows nobody gets the new-account welcome.
     * `MainShell` collects its push requests and adds the route, since
     * ViewModels never hold the shell's nav state.
     */
    fun newAccountOnboardingGate(): NewAccountOnboardingGate

    /**
     * The session state, for the shell's guest handling: the in-place sign-in
     * prompt on private entries and the session-only work it skips for a guest
     * (unread badges, the new-account welcome).
     */
    fun sessionStateProvider(): SessionStateProvider

    /** What the third panel of the Android XR workspace shows, and the feeds it can be. */
    fun companionPanelPreference(): CompanionPanelPreference

    fun pinnedFeedsRepository(): PinnedFeedsRepository
}
