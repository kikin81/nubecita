package net.kikin.nubecita.core.suggestions.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.suggestions.BenchInterestsRepository
import net.kikin.nubecita.core.suggestions.BenchSuggestionsRepository
import net.kikin.nubecita.core.suggestions.InterestsRepository
import net.kikin.nubecita.core.suggestions.SuggestionsRepository

/** Bench-flavor parallel of the production module, same FQN: offline fixture suggestions. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class SuggestionsModule {
    @Binds
    internal abstract fun bindSuggestionsRepository(impl: BenchSuggestionsRepository): SuggestionsRepository

    @Binds
    internal abstract fun bindInterestsRepository(impl: BenchInterestsRepository): InterestsRepository
}
