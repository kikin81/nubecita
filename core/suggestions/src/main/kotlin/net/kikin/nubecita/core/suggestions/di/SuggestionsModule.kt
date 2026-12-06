package net.kikin.nubecita.core.suggestions.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import net.kikin.nubecita.core.moderation.ModerationPreferencesRepository
import net.kikin.nubecita.core.preferences.ReaderLanguages
import net.kikin.nubecita.core.suggestions.ContentLanguages
import net.kikin.nubecita.core.suggestions.CurrentModerationPrefs
import net.kikin.nubecita.core.suggestions.DefaultInterestsRepository
import net.kikin.nubecita.core.suggestions.DefaultSuggestionsRepository
import net.kikin.nubecita.core.suggestions.InterestsRepository
import net.kikin.nubecita.core.suggestions.SuggestionsRepository

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SuggestionsModule {
    @Binds
    internal abstract fun bindSuggestionsRepository(impl: DefaultSuggestionsRepository): SuggestionsRepository

    @Binds
    internal abstract fun bindInterestsRepository(impl: DefaultInterestsRepository): InterestsRepository

    internal companion object {
        @Provides
        internal fun contentLanguages(readerLanguages: ReaderLanguages): ContentLanguages = ContentLanguages { readerLanguages.languages.first() }

        @Provides
        internal fun currentModerationPrefs(repository: ModerationPreferencesRepository): CurrentModerationPrefs = CurrentModerationPrefs { repository.prefs.value }
    }
}
