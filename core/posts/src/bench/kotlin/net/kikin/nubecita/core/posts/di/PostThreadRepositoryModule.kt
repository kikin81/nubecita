package net.kikin.nubecita.core.posts.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.core.posts.internal.DefaultPostThreadRepository

/**
 * Bench-flavor counterpart to the production [PostThreadRepositoryModule]
 * (`core/posts/src/production/.../di/PostThreadRepositoryModule.kt`). AGP
 * source-set selection picks exactly one of the two per variant — see the
 * sibling [PostRepositoryModule] split for the full rationale.
 *
 * Bench binds the same [DefaultPostThreadRepository] production does. Its thread
 * reads go out through the production XRPC client and are answered by the bench
 * `MockEngine` from `assets/xrpc/app.bsky.unspecced.getPostThreadV2/<rkey>.json`
 * (see `BenchXrpcMockHandler` in `:core:auth`), so opening a post runs the
 * production decoding and thread mapping. The module still exists per flavor
 * because Hilt modules here are declared per flavor, not because the bindings
 * differ.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface PostThreadRepositoryModule {
    @Binds
    fun bindPostThreadRepository(impl: DefaultPostThreadRepository): PostThreadRepository
}
