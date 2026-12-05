package net.kikin.nubecita.feature.onboarding.impl.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.OuterShell
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.feature.onboarding.api.NewAccountWelcome
import net.kikin.nubecita.feature.onboarding.api.Onboarding
import net.kikin.nubecita.feature.onboarding.impl.OnboardingScreen
import net.kikin.nubecita.feature.onboarding.impl.welcome.NewAccountWelcomeScreen

@Module
@InstallIn(SingletonComponent::class)
internal object OnboardingNavigationModule {
    @Provides
    @IntoSet
    @OuterShell
    fun provideOnboardingEntries(): EntryProviderInstaller =
        {
            entry<Onboarding> { OnboardingScreen() }
        }

    /**
     * The new-account welcome, pushed by `MainShell` from
     * [net.kikin.nubecita.feature.onboarding.impl.welcome.NewAccountOnboardingGate].
     * adaptiveDialog(): full-screen below 840dp, a centered dialog above.
     */
    @Provides
    @IntoSet
    @MainShell
    fun provideNewAccountWelcomeEntries(): EntryProviderInstaller =
        {
            entry<NewAccountWelcome>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                NewAccountWelcomeScreen(onClose = { navState.removeLast() })
            }
        }
}
