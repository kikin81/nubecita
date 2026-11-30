package net.kikin.nubecita.core.drafts.internal

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.image.ImageEncoder
import net.kikin.nubecita.core.posting.ComposerAttachment
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A draft's images on this device, per account. The `Uri`-facing side of
 * [DraftImageFiles]; the repository talks to this, so its logic can be tested
 * without a `Context`.
 */
internal interface DraftImageStore {
    /** Copies [attachment] in and returns the stored file's name, or `null` when it can't be read as an image. */
    suspend fun write(
        did: String,
        attachment: ComposerAttachment,
    ): String?

    /** The stored image for a name from a draft, or `null` when it isn't one of this account's files. */
    fun resolve(
        did: String,
        name: String,
    ): Uri?

    /** The name of the stored image [uri] points at, or `null` when it points anywhere else. */
    fun nameOf(
        did: String,
        uri: Uri,
    ): String?

    suspend fun delete(
        did: String,
        names: Collection<String>,
    )

    /** Removes old images no draft in [referenced] points at. Only call with names from a complete listing. */
    suspend fun sweep(
        did: String,
        referenced: Set<String>,
    )

    suspend fun clearAccount(did: String)
}

/**
 * [DraftImageStore] over [DraftImageFiles], rooted at `noBackupFilesDir`:
 * Android never backs that directory up or transfers it to a new device, so a
 * restored install can't end up with a draft's images but not its device id.
 */
@Singleton
internal class DefaultDraftImageStore
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        encoder: ImageEncoder,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
    ) : DraftImageStore {
        private val files = DraftImageFiles(root = context.noBackupFilesDir, encoder = encoder, clock = System::currentTimeMillis)

        override suspend fun write(
            did: String,
            attachment: ComposerAttachment,
        ): String? =
            withContext(dispatcher) {
                val uri = attachment.uri
                // Confused-deputy guard, as for shared images: never read a
                // content:// that points back at one of our own providers.
                if (uri.isOwnProvider()) return@withContext null
                val declared = if (uri.scheme == ContentResolver.SCHEME_CONTENT) context.contentResolver.getType(uri) else null
                files.write(did = did, declaredMime = declared ?: attachment.mimeType) { context.contentResolver.openInputStream(uri) }
            }

        override fun resolve(
            did: String,
            name: String,
        ): Uri? = files.resolve(did, name)?.let(Uri::fromFile)

        override fun nameOf(
            did: String,
            uri: Uri,
        ): String? {
            if (uri.scheme != ContentResolver.SCHEME_FILE) return null
            val path = uri.path ?: return null
            return files.nameOf(did, File(path))
        }

        override suspend fun delete(
            did: String,
            names: Collection<String>,
        ) = withContext(dispatcher) { files.delete(did, names) }

        override suspend fun sweep(
            did: String,
            referenced: Set<String>,
        ) = withContext(dispatcher) { files.sweep(did, referenced) }

        override suspend fun clearAccount(did: String) = withContext(dispatcher) { files.clearAccount(did) }

        private fun Uri.isOwnProvider(): Boolean {
            if (scheme != ContentResolver.SCHEME_CONTENT) return false
            val authority = authority ?: return false
            return authority == context.packageName || authority.startsWith("${context.packageName}.")
        }
    }
