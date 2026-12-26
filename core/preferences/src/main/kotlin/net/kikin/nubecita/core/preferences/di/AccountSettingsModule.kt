package net.kikin.nubecita.core.preferences.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.session.SessionClearable
import net.kikin.nubecita.core.preferences.AccountSettingsStore
import net.kikin.nubecita.core.preferences.DefaultAccountSettingsStore
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountSettingsModule {
    @Binds
    @Singleton
    internal abstract fun bindAccountSettingsStore(impl: DefaultAccountSettingsStore): AccountSettingsStore

    @Binds
    @IntoSet
    internal abstract fun bindAccountSettingsStoreAsSessionClearable(impl: DefaultAccountSettingsStore): SessionClearable
}
