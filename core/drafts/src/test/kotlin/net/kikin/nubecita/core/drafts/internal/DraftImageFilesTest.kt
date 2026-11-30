package net.kikin.nubecita.core.drafts.internal

import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.image.EncodedImage
import net.kikin.nubecita.core.image.ImageEncoder
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

internal class DraftImageFilesTest {
    @TempDir
    lateinit var root: File

    private var now = 1_000_000_000_000L
    private val encoder = FakeEncoder()

    private fun files(maxSourceBytes: Long = 1024) = DraftImageFiles(root = root, encoder = encoder, clock = { now }, maxSourceBytes = maxSourceBytes)

    // ---- write -------------------------------------------------------------

    @Test
    fun `write stores an encoded image under the account folder`() =
        runTest {
            encoder.result = { EncodedImage(bytes = "encoded".toByteArray(), mimeType = "image/jpeg") }

            val name = files().write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }

            assertNotNull(name)
            assertTrue(DRAFT_IMAGE_NAME.matches(name.orEmpty()), "unexpected name: $name")
            val stored = File(File(File(root, "draft_media"), accountFolderName(DID_A)), name.orEmpty())
            assertArrayEquals("encoded".toByteArray(), stored.readBytes())
            assertEquals(listOf(name), accountDir(DID_A).list()?.toList())
        }

    @Test
    fun `the extension follows the encoded type, not the source`() =
        runTest {
            encoder.result = { EncodedImage(bytes = it, mimeType = "image/webp") }

            val name = files().write(DID_A, declaredMime = "image/png") { PNG.inputStream() }

            assertTrue(name.orEmpty().endsWith(".webp"), "unexpected name: $name")
        }

    @Test
    fun `the encoder is told the sniffed type, not the declared one`() =
        runTest {
            files().write(DID_A, declaredMime = "image/png") { JPEG.inputStream() }

            assertEquals("image/jpeg", encoder.lastSourceMime)
        }

    @Test
    fun `write returns null for a source over the cap`() =
        runTest {
            val name = files(maxSourceBytes = 8).write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }

            assertNull(name)
            assertNoFilesLeft(DID_A)
        }

    @Test
    fun `write returns null when the bytes are not an image`() =
        runTest {
            val name = files().write(DID_A, declaredMime = "image/jpeg") { "#!/bin/sh\necho no".toByteArray().inputStream() }

            assertNull(name)
            assertNoFilesLeft(DID_A)
        }

    @Test
    fun `write returns null when the declared type is not an image`() =
        runTest {
            var opened = false

            val name =
                files().write(DID_A, declaredMime = "application/pdf") {
                    opened = true
                    JPEG.inputStream()
                }

            assertNull(name)
            assertFalse(opened, "a non-image must not even be opened")
        }

    @Test
    fun `write returns null when the source can't be opened`() =
        runTest {
            assertNull(files().write(DID_A, declaredMime = "image/jpeg") { null })
            assertNull(files().write(DID_A, declaredMime = "image/jpeg") { throw IOException("grant expired") })
            assertNull(files().write(DID_A, declaredMime = "image/jpeg") { throw SecurityException("no permission") })
            assertNoFilesLeft(DID_A)
        }

    @Test
    fun `write returns null when the encoder fails or produces something we can't name`() =
        runTest {
            encoder.result = { throw IllegalStateException("decode failed") }
            assertNull(files().write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() })

            encoder.result = { EncodedImage(bytes = it, mimeType = "image/tiff") }
            assertNull(files().write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() })

            assertNoFilesLeft(DID_A)
        }

    @Test
    fun `a heic photo small enough to keep is stored as heic`() =
        runTest {
            encoder.result = { EncodedImage(bytes = it, mimeType = "image/heic") }
            val files = files()

            val name = files.write(DID_A, declaredMime = "image/heic") { isoImage("heic").inputStream() }

            assertTrue(name.orEmpty().endsWith(".heic"), "unexpected name: $name")
            assertEquals("image/heic", encoder.lastSourceMime)
            assertNotNull(files.resolve(DID_A, name.orEmpty()))
        }

    @Test
    fun `a heic photo the encoder re-encodes is stored as what it produced`() =
        runTest {
            encoder.result = { EncodedImage(bytes = "jpeg".toByteArray(), mimeType = "image/jpeg") }

            val name = files().write(DID_A, declaredMime = "image/heic") { isoImage("mif1").inputStream() }

            assertTrue(name.orEmpty().endsWith(".jpg"), "unexpected name: $name")
        }

    @Test
    fun `an avif photo is stored`() =
        runTest {
            encoder.result = { EncodedImage(bytes = it, mimeType = "image/avif") }

            val name = files().write(DID_A, declaredMime = "image/avif") { isoImage("avif").inputStream() }

            assertTrue(name.orEmpty().endsWith(".avif"), "unexpected name: $name")
            assertEquals("image/avif", encoder.lastSourceMime)
        }

    @Test
    fun `a video in the same container is not an image`() =
        runTest {
            val name = files().write(DID_A, declaredMime = "image/heic") { isoImage("isom").inputStream() }

            assertNull(name)
            assertNoFilesLeft(DID_A)
        }

    // ---- resolve -----------------------------------------------------------

    @Test
    fun `resolve returns a file that exists`() =
        runTest {
            val files = files()
            val name = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()

            assertEquals(File(accountDir(DID_A), name).canonicalFile, files.resolve(DID_A, name)?.canonicalFile)
        }

    @Test
    fun `resolve rejects names that are not ours`() {
        // A real file one level up, to prove traversal isn't followed.
        File(root, "draft_media").mkdirs()
        File(File(root, "draft_media"), "secret.jpg").writeText("x")
        accountDir(DID_A).mkdirs()
        File(accountDir(DID_A), "plain.jpg").writeText("x")
        val files = files()

        listOf(
            "../secret.jpg",
            "/etc/hosts",
            "a/$VALID_NAME",
            "plain.jpg",
            "",
            "$VALID_NAME\n",
            "$VALID_NAME/..",
            VALID_NAME.uppercase(),
            VALID_NAME.replace(".jpg", ".exe"),
        ).forEach { name ->
            assertNull(files.resolve(DID_A, name), "should not resolve: ${name.replace("\n", "\\n")}")
        }
    }

    @Test
    fun `resolve does not see another account's file`() =
        runTest {
            val files = files()
            val name = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()

            assertNull(files.resolve(DID_B, name))
        }

    @Test
    fun `resolve returns null for a missing file`() {
        assertNull(files().resolve(DID_A, VALID_NAME))
    }

    @Test
    fun `nameOf recognises only this account's files`() =
        runTest {
            val files = files()
            val name = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            val stored = File(accountDir(DID_A), name)

            assertEquals(name, files.nameOf(DID_A, stored))
            assertNull(files.nameOf(DID_B, stored))
            assertNull(files.nameOf(DID_A, File(root, name)))
            assertNull(files.nameOf(DID_A, File(accountDir(DID_A), VALID_NAME)), "a file that doesn't exist isn't ours")
        }

    // ---- cleanup -----------------------------------------------------------

    @Test
    fun `orphanNames keeps referenced files however old`() {
        assertEquals(emptyList<String>(), orphanNames(listOf(VALID_NAME to now - 30 * DAY), referenced = setOf(VALID_NAME), now = now))
    }

    @Test
    fun `orphanNames keeps young files`() {
        assertEquals(emptyList<String>(), orphanNames(listOf(VALID_NAME to now - (DAY - 60_000)), referenced = emptySet(), now = now))
    }

    @Test
    fun `orphanNames lists old unreferenced files`() {
        assertEquals(listOf(VALID_NAME), orphanNames(listOf(VALID_NAME to now - (DAY + 60_000)), referenced = emptySet(), now = now))
    }

    @Test
    fun `orphanNames ignores names that are not ours`() {
        val old = now - 30 * DAY

        assertEquals(emptyList<String>(), orphanNames(listOf("tmp_x" to old, "notes.txt" to old), referenced = emptySet(), now = now))
    }

    @Test
    fun `sweep deletes old unreferenced files and keeps the rest`() =
        runTest {
            val files = files()
            val kept = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            val orphan = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            val young = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            File(accountDir(DID_A), kept).setLastModified(now - 30 * DAY)
            File(accountDir(DID_A), orphan).setLastModified(now - 2 * DAY)
            File(accountDir(DID_A), young).setLastModified(now - 60_000)

            files.sweep(DID_A, referenced = setOf(kept))

            assertEquals(setOf(kept, young), accountDir(DID_A).list()?.toSet())
        }

    @Test
    fun `sweep clears temp files left by a write that never finished`() {
        accountDir(DID_A).mkdirs()
        val stale = File(accountDir(DID_A), "tmp_dead").apply { writeText("x") }
        val fresh = File(accountDir(DID_A), "tmp_live").apply { writeText("x") }
        stale.setLastModified(now - 2 * DAY)
        fresh.setLastModified(now - 1000)

        files().sweep(DID_A, referenced = emptySet())

        assertFalse(stale.exists())
        assertTrue(fresh.exists())
    }

    @Test
    fun `delete removes only the named files of this account`() =
        runTest {
            val files = files()
            val a = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            val b = files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()
            val other = files.write(DID_B, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()

            files.delete(DID_A, listOf(a, other, "../$other"))

            assertEquals(listOf(b), accountDir(DID_A).list()?.toList())
            assertEquals(listOf(other), accountDir(DID_B).list()?.toList())
        }

    @Test
    fun `clearAccount removes only that account's folder`() =
        runTest {
            val files = files()
            files.write(DID_A, declaredMime = "image/jpeg") { JPEG.inputStream() }
            val other = files.write(DID_B, declaredMime = "image/jpeg") { JPEG.inputStream() }.orEmpty()

            files.clearAccount(DID_A)

            assertFalse(accountDir(DID_A).exists())
            assertEquals(listOf(other), accountDir(DID_B).list()?.toList())
        }

    @Test
    fun `account folder names are stable, distinct and not the did`() {
        assertEquals(accountFolderName(DID_A), accountFolderName(DID_A))
        assertFalse(accountFolderName(DID_A) == accountFolderName(DID_B))
        assertTrue(Regex("^[0-9a-f]{32}$").matches(accountFolderName(DID_A)))
    }

    private fun accountDir(did: String) = File(File(root, "draft_media"), accountFolderName(did))

    private fun assertNoFilesLeft(did: String) = assertEquals(emptyList<String>(), accountDir(did).list()?.toList().orEmpty())

    private class FakeEncoder : ImageEncoder {
        var result: (ByteArray) -> EncodedImage = { EncodedImage(bytes = it, mimeType = "image/jpeg") }
        var lastSourceMime: String? = null

        override suspend fun encodeForUpload(
            bytes: ByteArray,
            sourceMimeType: String,
            maxBytes: Long,
        ): EncodedImage {
            lastSourceMime = sourceMimeType
            return result(bytes)
        }
    }

    private companion object {
        const val DID_A = "did:plc:alice"
        const val DID_B = "did:plc:bob"
        const val DAY = 24L * 60 * 60 * 1000
        const val VALID_NAME = "0f8fad5b-d9cb-469f-a165-70867728950e.jpg"

        // Just enough leading bytes for the magic-number check, padded past the header size.
        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(28)
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(24)

        fun ByteArray.inputStream(): InputStream = ByteArrayInputStream(this)

        /** The start of an ISO base media file: a size, "ftyp", then the major brand. */
        fun isoImage(brand: String): ByteArray = byteArrayOf(0, 0, 0, 0x18) + "ftyp".toByteArray() + brand.toByteArray() + ByteArray(20)
    }
}
