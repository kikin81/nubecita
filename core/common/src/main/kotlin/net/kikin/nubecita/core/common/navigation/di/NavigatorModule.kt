package net.kikin.nubecita.core.common.navigation.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.hilt.android.scopes.ActivityRetainedScoped
import net.kikin.nubecita.core.common.navigation.DefaultNavigator
import net.kikin.nubecita.core.common.navigation.Navigator

/** Each app window has its own [Navigator], kept while the window is recreated. */
@Module
@InstallIn(ActivityRetainedComponent::class)
internal abstract class NavigatorModule {
    @Binds
    @ActivityRetainedScoped
    internal abstract fun bindNavigator(impl: DefaultNavigator): Navigator
}
