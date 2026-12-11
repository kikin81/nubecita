package net.kikin.nubecita.core.translation.bench

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.translation.TranslationEngine
import net.kikin.nubecita.core.translation.internal.MlKitTranslationEngine
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench only: translates from the fixture set's canned table when it has one.
 *
 * The Play Store captures show a translated post in three reader languages.
 * A model would need a language pack downloaded per pair and could word the
 * result differently from one ML Kit release to the next, so in the marketing
 * set the answer is read from a table instead. A text the table does not have
 * fails, and the post keeps its translate offer: no model runs and nothing is
 * fetched in that set.
 *
 * A set with no table ([BenchFixtureSet.translationsAsset] is null) is passed
 * to ML Kit unchanged, so every other bench scenario behaves as it did.
 */
@Singleton
internal class BenchTranslationEngine
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val onDevice: MlKitTranslationEngine,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : TranslationEngine {
        private val tables = ConcurrentHashMap<String, BenchTranslations>()

        override suspend fun translate(
            text: String,
            sourceLanguage: String,
            targetLanguage: String,
        ): Result<String> {
            // Read per call: the scenario is set by the launch, after this
            // singleton may already exist.
            val asset =
                BenchFixtureSet.current.translationsAsset
                    ?: return onDevice.translate(text, sourceLanguage, targetLanguage)
            val translated =
                table(asset).find(text, targetLanguage)
                    ?: return Result.failure(NoSuchElementException("No canned translation into $targetLanguage"))
            return Result.success(translated)
        }

        // What can be offered is the same in every set: it decides which posts
        // show a translate chip, and that should match production.
        override fun supports(
            sourceLanguage: String,
            targetLanguage: String,
        ): Boolean = onDevice.supports(sourceLanguage, targetLanguage)

        override fun supportedLanguages(): List<String> = onDevice.supportedLanguages()

        override fun release() = onDevice.release()

        private suspend fun table(asset: String): BenchTranslations =
            tables[asset] ?: withContext(ioDispatcher) {
                tables.computeIfAbsent(asset) {
                    BenchTranslations.parse(
                        context.assets
                            .open(it)
                            .bufferedReader()
                            .use { reader -> reader.readText() },
                    )
                }
            }
    }
