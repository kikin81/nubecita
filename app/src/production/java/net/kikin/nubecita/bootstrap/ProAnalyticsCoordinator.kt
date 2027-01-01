package net.kikin.nubecita.bootstrap

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.AnalyticsInstanceIdProvider
import net.kikin.nubecita.core.analytics.HasWatch
import net.kikin.nubecita.core.analytics.IsPro
import net.kikin.nubecita.core.analytics.NotificationsEnabled
import net.kikin.nubecita.core.analytics.SelfHosted
import net.kikin.nubecita.core.analytics.SessionStateProperty
import net.kikin.nubecita.core.analytics.Theme
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.billing.EntitlementRepository
import net.kikin.nubecita.core.billing.RevenueCatInitializer
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.push.NotificationsEnabledSource
import net.kikin.nubecita.core.wearsync.WearAppPresence
import javax.inject.Inject
import javax.inject.Singleton
import net.kikin.nubecita.core.analytics.ThemePreference as AnalyticsThemePreference
import net.kikin.nubecita.core.preferences.ThemePreference as PrefsThemePreference

/**
 * Startup glue between Pro entitlement (`:core:billing`) and analytics
 * (`:core:analytics`) — the one place that needs both, so it lives in the
 * composition root rather than coupling either core module to the other.
 * Production-flavor only (bench has NoOp analytics + inert billing).
 *
 * [start] is invoked from [ProductionBootstrapModule]'s RevenueCat
 * `AppInitializer`, immediately after `Purchases.configure`, so the Firebase
 * link runs once the SDK is configured (the link seam also guards on
 * `isConfigured`, so the ordering is belt-and-suspenders).
 */
@Singleton
internal class ProAnalyticsCoordinator
    @Inject
    constructor(
        private val entitlementRepository: EntitlementRepository,
        private val analyticsClient: AnalyticsClient,
        private val instanceIdProvider: AnalyticsInstanceIdProvider,
        private val revenueCatInitializer: RevenueCatInitializer,
        private val userPreferencesRepository: UserPreferencesRepository,
        private val sessionStateProvider: SessionStateProvider,
        private val notificationsEnabledSource: NotificationsEnabledSource,
        private val wearAppPresence: WearAppPresence,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) {
        fun start() {
            // Link this install's Firebase app-instance id to the RevenueCat
            // customer so RC's server-side GA4 events attribute to the same user
            // (launch checklist F4). Reads the id through :core:analytics and
            // hands it to :core:billing — neither core module sees the other's SDK.
            scope.launch {
                revenueCatInitializer.linkFirebaseAppInstanceId(instanceIdProvider.appInstanceId())
            }
            // Mirror the Pro entitlement into a GA4 user property so funnel /
            // engagement reports can segment by Pro status. Long-lived: tracks
            // every transition for the app's lifetime.
            entitlementRepository.isPro
                .onEach { analyticsClient.setUserProperty(IsPro(it)) }
                .launchIn(scope)
            // Mirror the persisted theme choice, which the Appearance screen
            // (nubecita-wqb8) now lets the user actually change.
            userPreferencesRepository.themePreference
                .onEach { analyticsClient.setUserProperty(Theme(it.toAnalyticsPreference())) }
                .launchIn(scope)
            // Whether the signed-in account lives on a non-Bluesky PDS. Derived
            // from the session host inside :core:auth; only the boolean crosses
            // the boundary (the host string never leaves the auth layer).
            sessionStateProvider.isSelfHosted
                .onEach { analyticsClient.setUserProperty(SelfHosted(it)) }
                .launchIn(scope)
            // Whether push notifications are effectively on: system permission AND
            // a successful registration. Re-evaluated on every app foreground, so
            // an OS-Settings toggle outside the app is reflected on next resume.
            notificationsEnabledSource.notificationsEnabled
                .onEach { analyticsClient.setUserProperty(NotificationsEnabled(it)) }
                .launchIn(scope)
            // Whether a paired watch has the Wear app, so reports can segment
            // watch owners. Capability-change driven (no polling); a watch out
            // of range still counts.
            wearAppPresence.isWearAppInstalled
                .onEach { analyticsClient.setUserProperty(HasWatch(it)) }
                .launchIn(scope)
            // Guest or signed in, so every event splits by it. Set once the
            // session has resolved: Loading says nothing about the reader.
            sessionStateProvider.state
                .filter { it !is SessionState.Loading }
                .map { it is SessionState.SignedOut }
                .distinctUntilChanged()
                .onEach { analyticsClient.setUserProperty(SessionStateProperty(isGuest = it)) }
                .launchIn(scope)
        }
    }

// DYNAMIC deliberately keeps the pre-existing "system" wire value rather than
// gaining a "dynamic" one: the option was renamed, not redefined (it still means
// "follows the system"), and a new value would split the theme_preference GA4
// dimension into pre- and post-release buckets that mean the same thing,
// breaking every existing report. The color themes each have a value of their own.
private fun PrefsThemePreference.toAnalyticsPreference(): AnalyticsThemePreference =
    when (this) {
        PrefsThemePreference.LIGHT -> AnalyticsThemePreference.Light
        PrefsThemePreference.DARK -> AnalyticsThemePreference.Dark
        PrefsThemePreference.DYNAMIC -> AnalyticsThemePreference.System
        PrefsThemePreference.NUBECITA_BLUE -> AnalyticsThemePreference.NubecitaBlue
        PrefsThemePreference.STORM -> AnalyticsThemePreference.Storm
        PrefsThemePreference.SUNBEAM -> AnalyticsThemePreference.Sunbeam
        PrefsThemePreference.DUSK -> AnalyticsThemePreference.Dusk
    }
