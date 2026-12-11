package net.kikin.nubecita.core.translation.bench

import android.content.Context
import android.content.res.AssetManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.core.translation.internal.MlKitTranslationEngine
import net.kikin.nubecita.core.translation.internal.MlKitTranslationModelRepository
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Runs the bench translator against the committed marketing table, so a
 * capture language or a foreign-language post the table lost is caught here
 * and not as a missing translation in a store screenshot.
 */
class BenchTranslationEngineTest {
    // The generated fixtures live with the XRPC responses, in :core:auth.
    private val assetRoot = File("../auth/src/bench/assets")
    private val assets =
        mockk<AssetManager> {
            every { open(any()) } answers { File(assetRoot, firstArg<String>()).inputStream() }
        }
    private val context = mockk<Context> { every { assets } returns this@BenchTranslationEngineTest.assets }
    private val onDevice =
        mockk<MlKitTranslationEngine> {
            coEvery { translate(any(), any(), any()) } returns Result.success("from the model")
        }
    private val packs =
        mockk<MlKitTranslationModelRepository>(relaxed = true) {
            coEvery { isDownloaded(any()) } returns false
        }

    @AfterEach
    fun restoreFixtureSet() {
        BenchFixtureSet.current = BenchFixtureSet.Default
    }

    @Test
    fun `the marketing set translates its foreign posts into every capture language without the model`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            val engine = BenchTranslationEngine(context, onDevice, UnconfinedTestDispatcher(testScheduler))

            assertEquals(
                "Yoyogi Park this morning. The light was so beautiful that I took the long way home.",
                engine.translate(YOYOGI, "ja", "en").getOrThrow(),
            )
            assertTrue(engine.translate(YOYOGI, "ja", "es").getOrThrow().startsWith("El parque Yoyogi"))
            assertTrue(engine.translate(YOYOGI, "ja", "pt").getOrThrow().startsWith("O Parque Yoyogi"))
            assertEquals("Domingo lluvioso, una tetera y toda la biblioteca para mí.", engine.translate(BOOKSHELF, "fr", "es").getOrThrow())
            coVerify(exactly = 0) { onDevice.translate(any(), any(), any()) }
        }

    @Test
    fun `a text the marketing table does not have fails instead of reaching the model`() =
        runTest {
            BenchFixtureSet.current = BenchFixtureSet.Marketing
            val engine = BenchTranslationEngine(context, onDevice, UnconfinedTestDispatcher(testScheduler))

            assertTrue(engine.translate("Three days on the ridge.", "en", "es").isFailure)
            assertTrue(engine.translate(YOYOGI, "ja", "de").isFailure)
            coVerify(exactly = 0) { onDevice.translate(any(), any(), any()) }
        }

    @Test
    fun `the default set still translates with the model`() =
        runTest {
            val engine = BenchTranslationEngine(context, onDevice, UnconfinedTestDispatcher(testScheduler))

            assertEquals("from the model", engine.translate(YOYOGI, "ja", "en").getOrThrow())
            coVerify(exactly = 1) { onDevice.translate(YOYOGI, "ja", "en") }
        }

    @Test
    fun `the marketing set needs no language pack and never asks for one`() =
        runTest {
            val repository = BenchTranslationModelRepository(packs)
            assertFalse(repository.isDownloaded("ja"))

            BenchFixtureSet.current = BenchFixtureSet.Marketing
            assertTrue(repository.isDownloaded("ja"))
            repository.request("ja")
            coVerify(exactly = 0) { packs.request(any()) }

            BenchFixtureSet.current = BenchFixtureSet.Default
            repository.request("ja")
            coVerify(exactly = 1) { packs.request("ja") }
        }

    private companion object {
        const val YOYOGI = "今朝の代々木公園。朝の光がとてもきれいで、つい遠回りして帰りました。"
        const val BOOKSHELF = "Dimanche pluvieux, une théière, et toute la bibliothèque pour moi."
    }
}
