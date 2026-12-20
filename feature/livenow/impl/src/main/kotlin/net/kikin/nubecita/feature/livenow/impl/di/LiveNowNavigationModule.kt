package net.kikin.nubecita.feature.livenow.impl.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.adaptiveSheet
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.livenow.impl.LiveNowScreen

/**
 * Registers the [LiveNow] card inside `MainShell`'s inner `NavDisplay`. The
 * `adaptiveSheet()` tag is all that makes it a bottom sheet on a phone and a
 * centered card on a tablet: the entry draws the card's body only.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object LiveNowNavigationModule {
    @Provides
    @IntoSet
    @MainShell
    fun provideLiveNowEntries(): EntryProviderInstaller =
        {
            entry<LiveNow>(metadata = adaptiveSheet()) { route -> LiveNowScreen(route = route) }
        }
}
