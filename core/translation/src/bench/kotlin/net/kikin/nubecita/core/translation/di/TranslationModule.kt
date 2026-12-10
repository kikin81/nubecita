package net.kikin.nubecita.core.translation.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.translation.LanguageIdentifier
import net.kikin.nubecita.core.translation.TranslationEngine
import net.kikin.nubecita.core.translation.TranslationModelRepository
import net.kikin.nubecita.core.translation.bench.BenchTranslationEngine
import net.kikin.nubecita.core.translation.bench.BenchTranslationModelRepository
import net.kikin.nubecita.core.translation.internal.MlKitLanguageIdentifier
import javax.inject.Singleton

/**
 * Bench bindings: the ML Kit engine and its language packs behind wrappers
 * that answer from the fixture set's canned translations when it has any.
 * Language identification stays on ML Kit: its model ships in the APK.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class TranslationModule {
    @Binds
    @Singleton
    internal abstract fun bindTranslationEngine(impl: BenchTranslationEngine): TranslationEngine

    @Binds
    @Singleton
    internal abstract fun bindLanguageIdentifier(impl: MlKitLanguageIdentifier): LanguageIdentifier

    @Binds
    @Singleton
    internal abstract fun bindTranslationModelRepository(impl: BenchTranslationModelRepository): TranslationModelRepository
}
