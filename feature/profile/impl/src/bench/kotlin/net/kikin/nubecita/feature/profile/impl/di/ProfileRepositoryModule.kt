package net.kikin.nubecita.feature.profile.impl.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.posts.BenchPostSource
import net.kikin.nubecita.feature.profile.impl.data.BenchFakeProfileConnectionsRepository
import net.kikin.nubecita.feature.profile.impl.data.BenchLinkFaviconFetcher
import net.kikin.nubecita.feature.profile.impl.data.BenchProfilePostSource
import net.kikin.nubecita.feature.profile.impl.data.DefaultProfileRepository
import net.kikin.nubecita.feature.profile.impl.data.LinkFaviconFetcher
import net.kikin.nubecita.feature.profile.impl.data.ProfileConnectionsRepository
import net.kikin.nubecita.feature.profile.impl.data.ProfileRepository
import javax.inject.Singleton

/**
 * Bench bindings for the profile screen.
 *
 * [ProfileRepository] is the production [DefaultProfileRepository]: the header
 * and the tabs are read through the production XRPC client and answered by the
 * bench `MockEngine` from `assets/xrpc/` (see `BenchXrpcMockHandler` in
 * `:core:auth`). Follow and profile-record writes reach bench fakes in
 * `:core:post-interactions` and `:core:profile`, so nothing is sent.
 *
 * Connections and favicons stay on bench fakes. [BenchFakeProfileRepository] is
 * no longer bound as the repository; it is still constructed, as the fixture
 * reader behind [BenchProfilePostSource].
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface ProfileRepositoryModule {
    @Binds
    @Singleton
    fun bindProfileRepository(impl: DefaultProfileRepository): ProfileRepository

    @Binds
    fun bindProfileConnectionsRepository(impl: BenchFakeProfileConnectionsRepository): ProfileConnectionsRepository

    @Binds
    fun bindLinkFaviconFetcher(impl: BenchLinkFaviconFetcher): LinkFaviconFetcher

    @Binds
    @IntoSet
    fun bindProfilePostSource(impl: BenchProfilePostSource): BenchPostSource
}
