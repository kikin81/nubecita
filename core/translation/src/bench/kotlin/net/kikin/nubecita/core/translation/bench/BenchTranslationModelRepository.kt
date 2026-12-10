package net.kikin.nubecita.core.translation.bench

import kotlinx.coroutines.flow.Flow
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.core.translation.TranslationModelRepository
import net.kikin.nubecita.core.translation.internal.MlKitTranslationModelRepository
import net.kikin.nubecita.data.models.DownloadedLanguage
import net.kikin.nubecita.data.models.TranslationModelState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench only: the language packs, as [BenchTranslationEngine] needs them.
 *
 * A set that translates from a canned table needs no pack, so every language
 * reads as present and nothing is ever requested: a translate tap goes
 * straight to the engine instead of starting a 45MB download the capture
 * would then wait on. A set with no table is passed to ML Kit unchanged.
 *
 * The lists the storage screen shows always come from ML Kit: they describe
 * what is on the device, which a canned table does not change.
 */
@Singleton
internal class BenchTranslationModelRepository
    @Inject
    constructor(
        private val onDevice: MlKitTranslationModelRepository,
    ) : TranslationModelRepository {
        private val canned: Boolean
            get() = BenchFixtureSet.current.translationsAsset != null

        override val states: Flow<Map<String, TranslationModelState>> = onDevice.states

        override val downloaded: Flow<List<DownloadedLanguage>> = onDevice.downloaded

        override suspend fun request(languageTag: String) {
            if (!canned) onDevice.request(languageTag)
        }

        override suspend fun delete(languageTag: String) {
            if (!canned) onDevice.delete(languageTag)
        }

        override suspend fun isDownloaded(languageTag: String): Boolean = canned || onDevice.isDownloaded(languageTag)
    }
