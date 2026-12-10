package net.kikin.nubecita.core.feedcache.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.feedcache.BenchFeedPostSource
import net.kikin.nubecita.core.feedcache.DefaultFeedRepository
import net.kikin.nubecita.core.feedcache.FeedCachePostRemover
import net.kikin.nubecita.core.feedcache.FeedRepository
import net.kikin.nubecita.core.postinteractions.PostDeletionListener
import net.kikin.nubecita.core.posts.BenchPostSource
import javax.inject.Singleton

/**
 * Bench binds the same Room-backed `DefaultFeedRepository` (and its
 * `FeedCachePostRemover`) production does. Its `getTimeline` / `getFeed`
 * requests go out through the production XRPC client and are answered by the
 * bench `MockEngine` from `assets/xrpc/` (see `BenchXrpcMockHandler` in
 * `:core:auth`), so the feed, the widget and the watch sync run the production
 * fetch, decode, map and cache path with no network.
 *
 * [FakeFeedRepository] is no longer bound as the repository. It is still
 * constructed, as the fixture reader behind [BenchFeedPostSource], which lets
 * the media viewer opened from a feed image re-read THAT post instead of the
 * bench gallery fallback.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class FeedRepositoryModule {
    @Binds
    @Singleton
    internal abstract fun bindFeedRepository(impl: DefaultFeedRepository): FeedRepository

    @Binds
    @IntoSet
    internal abstract fun bindFeedCachePostRemover(impl: FeedCachePostRemover): PostDeletionListener

    @Binds
    @IntoSet
    internal abstract fun bindFeedPostSource(impl: BenchFeedPostSource): BenchPostSource
}
