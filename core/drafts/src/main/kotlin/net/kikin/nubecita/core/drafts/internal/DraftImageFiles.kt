package net.kikin.nubecita.core.drafts.internal

import kotlinx.coroutines.CancellationException
import net.kikin.nubecita.core.image.ImageEncoder
import net.kikin.nubecita.core.posting.MediaCopy
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

internal const val DRAFT_MEDIA_DIR = "draft_media"

/** An unreferenced file younger than this may belong to a save that is still in flight. */
internal const val ORPHAN_MIN_AGE_MILLIS = 24L * 60 * 60 * 1000

/**
 * The image types a draft image is stored as, extension to MIME type. The first
 * four are what a shared image may be; HEIC, HEIF and AVIF are added because a
 * photo picked from the gallery is often one of them, and the post path already
 * uploads those.
 */
internal val DRAFT_IMAGE_TYPES: Map<String, String> =
    mapOf(
        "jpg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
    )

/**
 * The only file names this app writes for a draft image: a random UUID and the
 * extension of a type in [DRAFT_IMAGE_TYPES]. A `localRef.path` that doesn't
 * match exactly is never turned into a file path.
 */
internal val DRAFT_IMAGE_NAME =
    Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(${DRAFT_IMAGE_TYPES.keys.joinToString("|")})$")

// An ISO base media file starts with a box size, then "ftyp", then its major
// brand. These brands are still images; the same container with a brand like
// "isom" or "mp42" is a video and is refused.
private val HEIF_BRANDS = setOf("heic", "heix", "heim", "heis", "hevc", "hevx")
private val GENERIC_HEIF_BRANDS = setOf("mif1", "msf1")
private val AVIF_BRANDS = setOf("avif", "avis")
private const val ISO_FTYP_OFFSET = 4
private const val ISO_BRAND_OFFSET = 8
private const val ISO_BRAND_END = 12

/**
 * The MIME type of the image [header] starts, decided from its bytes alone, or
 * `null` when it isn't an image a draft can keep.
 */
internal fun sniffDraftImage(header: ByteArray): String? {
    MediaCopy.sniff(header)?.let { return it.mimeType }
    if (header.size < ISO_BRAND_END) return null
    if (String(header, ISO_FTYP_OFFSET, ISO_BRAND_OFFSET - ISO_FTYP_OFFSET, Charsets.US_ASCII) != "ftyp") return null
    return when (String(header, ISO_BRAND_OFFSET, ISO_BRAND_END - ISO_BRAND_OFFSET, Charsets.US_ASCII)) {
        in HEIF_BRANDS -> "image/heic"
        in GENERIC_HEIF_BRANDS -> "image/heif"
        in AVIF_BRANDS -> "image/avif"
        else -> null
    }
}

private const val TEMP_PREFIX = "tmp_"
private const val FOLDER_NAME_LENGTH = 32

/** The folder for one account's draft images: a hash, so the DID itself is not on disk. */
internal fun accountFolderName(did: String): String =
    MessageDigest
        .getInstance("SHA-256")
        .digest(did.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
        .take(FOLDER_NAME_LENGTH)

/**
 * Which of [files] (name to last-modified time) the sweep may delete: draft
 * images no listed draft references, old enough that they can't belong to a
 * save still in flight. Names this app didn't write are never touched.
 */
internal fun orphanNames(
    files: List<Pair<String, Long>>,
    referenced: Set<String>,
    now: Long,
): List<String> =
    files
        .filter { (name, modified) -> DRAFT_IMAGE_NAME.matches(name) && name !in referenced && now - modified > ORPHAN_MIN_AGE_MILLIS }
        .map { it.first }

/**
 * Draft images on disk, in plain `java.io` so it is tested on the JVM:
 * `<root>/draft_media/<hash of the account DID>/<uuid>.<ext>`.
 *
 * Two things here are security boundaries, not conveniences:
 * - A source is read like an image shared in from another app: a hard byte
 *   ceiling, and the type decided from the file's own header.
 * - A name coming back from the server ([resolve]) is untrusted. It must match
 *   [DRAFT_IMAGE_NAME] and land directly inside this account's folder, or it
 *   is treated as a missing image without touching the file system.
 *
 * @param root Where the `draft_media` folder lives. Production passes
 *   `noBackupFilesDir`, so images are never backed up or transferred.
 */
internal class DraftImageFiles(
    private val root: File,
    private val encoder: ImageEncoder,
    private val clock: () -> Long,
    private val maxSourceBytes: Long = MediaCopy.MAX_IMAGE_BYTES,
) {
    /**
     * Copies one image in, compressed to the upload limit, and returns its new
     * file name. Returns `null`, leaving nothing behind, when the source can't
     * be opened, is over the size ceiling, isn't an image, or can't be encoded.
     */
    suspend fun write(
        did: String,
        declaredMime: String?,
        open: () -> InputStream?,
    ): String? {
        // Cheap early reject; the header sniff below is the real check.
        if (declaredMime != null && !declaredMime.startsWith("image/")) return null
        val dir = accountDir(did)
        val id = UUID.randomUUID().toString()
        val source = File(dir, "$TEMP_PREFIX$id.src")
        val encodedTemp = File(dir, "$TEMP_PREFIX$id.out")
        return try {
            dir.mkdirs()
            val copied = open()?.use { MediaCopy.copyBounded(it, source, maxSourceBytes) } ?: false
            if (!copied) return null
            val sourceMime = sniffDraftImage(MediaCopy.readHeader(source)) ?: return null
            val encoded = encoder.encodeForUpload(bytes = source.readBytes(), sourceMimeType = sourceMime)
            val extension = DRAFT_IMAGE_TYPES.entries.firstOrNull { it.value == encoded.mimeType }?.key ?: return null
            encodedTemp.writeBytes(encoded.bytes)
            val name = "$id.$extension"
            if (encodedTemp.renameTo(File(dir, name))) name else null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            // IOException, a revoked grant (SecurityException), a decode failure:
            // every one means "this image can't be saved".
            Timber.tag(TAG).w(e, "Couldn't store a draft image: %s", e.javaClass.name)
            null
        } finally {
            source.delete()
            encodedTemp.delete()
        }
    }

    /** The file for a name from a draft, or `null` unless it is exactly one of this account's images. */
    fun resolve(
        did: String,
        name: String,
    ): File? {
        if (!DRAFT_IMAGE_NAME.matches(name)) return null
        val dir = accountDir(did)
        val file = File(dir, name)
        return file.takeIf { it.isFile && it.parentFile?.canonicalPath == dir.canonicalPath }
    }

    /** [file]'s name when it is one of this account's stored images, else `null`. */
    fun nameOf(
        did: String,
        file: File,
    ): String? = file.name.takeIf { resolve(did, it)?.canonicalPath == file.canonicalPath }

    fun delete(
        did: String,
        names: Collection<String>,
    ) {
        names.forEach { resolve(did, it)?.delete() }
    }

    /**
     * Removes this account's images that no draft in [referenced] points at and
     * that are older than [ORPHAN_MIN_AGE_MILLIS], plus temp files a write left
     * behind that long ago. The caller must pass names from a complete listing:
     * a partial one would make live images look unreferenced.
     */
    fun sweep(
        did: String,
        referenced: Set<String>,
    ) {
        val dir = accountDir(did)
        val files = dir.listFiles()?.filter { it.isFile } ?: return
        val now = clock()
        val orphans = orphanNames(files.map { it.name to it.lastModified() }, referenced, now).toSet()
        files.forEach { file ->
            val staleTemp = file.name.startsWith(TEMP_PREFIX) && now - file.lastModified() > ORPHAN_MIN_AGE_MILLIS
            if (file.name in orphans || staleTemp) file.delete()
        }
    }

    /** Removes every draft image of one account. Used on sign-out. */
    fun clearAccount(did: String) {
        accountDir(did).deleteRecursively()
    }

    private fun accountDir(did: String): File = File(File(root, DRAFT_MEDIA_DIR), accountFolderName(did))

    private companion object {
        const val TAG = "DraftImages"
    }
}
