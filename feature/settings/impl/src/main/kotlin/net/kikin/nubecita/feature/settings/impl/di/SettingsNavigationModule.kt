package net.kikin.nubecita.feature.settings.impl.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.feature.settings.api.About
import net.kikin.nubecita.feature.settings.api.AboutLicenses
import net.kikin.nubecita.feature.settings.api.Appearance
import net.kikin.nubecita.feature.settings.api.CompanionPanelSettings
import net.kikin.nubecita.feature.settings.api.ContentFilters
import net.kikin.nubecita.feature.settings.api.FeedPreferences
import net.kikin.nubecita.feature.settings.api.MediaAndAnimations
import net.kikin.nubecita.feature.settings.api.Moderation
import net.kikin.nubecita.feature.settings.api.Settings
import net.kikin.nubecita.feature.settings.api.Translation
import net.kikin.nubecita.feature.settings.api.WatchSettings
import net.kikin.nubecita.feature.settings.impl.AboutLicensesScreen
import net.kikin.nubecita.feature.settings.impl.AboutScreen
import net.kikin.nubecita.feature.settings.impl.AppearanceScreen
import net.kikin.nubecita.feature.settings.impl.CompanionPanelSettingsScreen
import net.kikin.nubecita.feature.settings.impl.ContentFiltersScreen
import net.kikin.nubecita.feature.settings.impl.FeedPreferencesScreen
import net.kikin.nubecita.feature.settings.impl.MediaAndAnimationsScreen
import net.kikin.nubecita.feature.settings.impl.ModerationScreen
import net.kikin.nubecita.feature.settings.impl.SettingsScreen
import net.kikin.nubecita.feature.settings.impl.TranslationScreen
import net.kikin.nubecita.feature.settings.impl.WatchSettingsScreen

/**
 * `@MainShell` provider for the [Settings] sub-route. Pushed onto the
 * inner back stack from the You-tab Profile via
 * `navState.add(Settings)`; the back arrow inside [SettingsScreen]
 * pops the same inner stack.
 *
 * Tagged [adaptiveDialog] so Settings presents full-screen on Compact and
 * as a centered dialog on Medium/Expanded. Sub-routes opened from here that
 * are also tagged `adaptiveDialog` (e.g. About) coalesce into the *same*
 * dialog and swap content on tablet; on phone they push as full-screen pages.
 *
 * Graduated out of `:feature:profile:impl/ProfileNavigationModule` in
 * nubecita-77l. Section sub-routes added by post-77l tasks (Push
 * notifications deep-dive, etc.) declare their providers in this
 * module too.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object SettingsNavigationModule {
    @Provides
    @IntoSet
    @MainShell
    fun provideSettingsEntries(): EntryProviderInstaller =
        {
            entry<Settings>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                SettingsScreen(
                    onBack = { navState.removeLast() },
                    // Pushes sub-routes (today: PaywallRoute from the Pro upsell
                    // row, About) onto the same inner back stack. The VM emits the
                    // NavKey via an effect; the screen forwards it here.
                    onNavigateTo = { navState.add(it) },
                )
            }
            // About + its licenses sub-screen. Both adaptiveDialog() so on
            // tablet they coalesce into the Settings dialog and swap content;
            // on phone they push full-screen.
            entry<About>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                AboutScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { navState.add(it) },
                )
            }
            entry<AboutLicenses>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                AboutLicensesScreen(onBack = { navState.removeLast() })
            }
            // Content filters — adaptiveDialog() so it coalesces into the
            // Settings dialog on tablet and pushes full-screen on phone.
            entry<ContentFilters>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                ContentFiltersScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { navState.add(it) },
                )
            }

            // Appearance — the theme picker, and where future look-and-feel
            // options land. adaptiveDialog() so it coalesces into the Settings
            // dialog on tablet, like the other sub-routes.
            entry<Appearance>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                AppearanceScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { navState.add(it) },
                )
            }
            // Media and animations — autoplay and GIF controls. Its own route
            // rather than a section of Appearance: these govern data cost, not
            // look and feel.
            entry<MediaAndAnimations>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                MediaAndAnimationsScreen(onBack = { navState.removeLast() })
            }
            // Translation — on-device post translation and the language packs
            // it downloads. Its own route rather than a section of Content
            // filters: those decide what a reader sees at all, this decides
            // what language they see it in, and it carries a storage surface.
            entry<Translation>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                TranslationScreen(onBack = { navState.removeLast() })
            }
            entry<WatchSettings>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                WatchSettingsScreen(onBack = { navState.removeLast() })
            }
            entry<CompanionPanelSettings>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                CompanionPanelSettingsScreen(onBack = { navState.removeLast() })
            }
            // Feed preferences — a top-level Settings row, not a Moderation
            // child: these govern what appears in the timeline, whereas
            // Moderation covers labels and blocks (nubecita-1fmx.2 D2).
            entry<FeedPreferences>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                FeedPreferencesScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { navState.add(it) },
                )
            }
            // Moderation hub — Content filters + Blocked accounts. adaptiveDialog()
            // so it coalesces into the Settings dialog on tablet, like the others.
            entry<Moderation>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                ModerationScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { navState.add(it) },
                )
            }
        }
}
