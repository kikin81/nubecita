package net.kikin.nubecita.core.drafts.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.drafts.internal.DraftRemote
import net.kikin.nubecita.core.drafts.internal.XrpcDraftRemote
import javax.inject.Singleton

/**
 * Production binding: drafts go to the Bluesky account through [XrpcDraftRemote].
 *
 * The production and bench source sets each declare this module under the same
 * name, so exactly one is on a variant's classpath. Mirrors `BookmarksWriteModule`.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DraftRemoteModule {
    @Binds
    @Singleton
    internal abstract fun bindDraftRemote(impl: XrpcDraftRemote): DraftRemote
}
