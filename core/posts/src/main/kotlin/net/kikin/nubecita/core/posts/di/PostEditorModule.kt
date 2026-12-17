package net.kikin.nubecita.core.posts.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.posting.PostEditor
import net.kikin.nubecita.core.posts.internal.DefaultPostEditor

/**
 * Binds [PostEditor]. Flavor-agnostic: the bench build gets its offline
 * behavior from the bench `PostingRepository` and `PostRepository` the editor
 * depends on.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface PostEditorModule {
    @Binds
    fun bindPostEditor(impl: DefaultPostEditor): PostEditor
}
