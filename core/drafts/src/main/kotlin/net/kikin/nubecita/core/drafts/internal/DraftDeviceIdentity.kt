package net.kikin.nubecita.core.drafts.internal

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/** What a draft records about the install that saved it. */
internal data class DeviceIdentity(
    val id: String,
    val name: String,
)

internal interface DraftDeviceIdentity {
    suspend fun get(): DeviceIdentity
}

/**
 * The id is a random UUID kept in a one-line file under [dir], which callers
 * point at `noBackupFilesDir`: Android never backs that directory up or
 * transfers it, so a restored install gets its own id and can't claim another
 * device's images. It belongs to the install, not the account.
 *
 * The name is the manufacturer and model. It is deliberately not the device
 * name from system settings, which often holds a person's name and would be
 * stored on the account.
 */
internal class DefaultDraftDeviceIdentity(
    private val dir: File,
    manufacturer: String,
    model: String,
    private val dispatcher: CoroutineDispatcher,
) : DraftDeviceIdentity {
    private val name = deviceNameOf(manufacturer, model)
    private val mutex = Mutex()

    @Volatile
    private var cached: DeviceIdentity? = null

    override suspend fun get(): DeviceIdentity =
        cached ?: mutex.withLock {
            cached ?: withContext(dispatcher) { DeviceIdentity(id = readOrCreateId(), name = name) }.also { cached = it }
        }

    private fun readOrCreateId(): String {
        val file = File(dir, ID_FILE)
        // Only a missing file or one holding something that isn't an id is
        // replaced. A file that is there but can't be read right now throws:
        // minting a new id would permanently turn every image this install
        // saved into "another device's".
        if (file.exists()) {
            val existing = file.readText().trim()
            if (existing.isUuid()) return existing
        }
        val fresh = UUID.randomUUID().toString()
        // Best effort: if the write fails the id still works for this process,
        // and the next start tries again.
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "$ID_FILE.tmp")
            temp.writeText(fresh)
            if (!temp.renameTo(file)) temp.delete()
        }
        return fresh
    }

    private fun String.isUuid(): Boolean = runCatching { UUID.fromString(this).toString() == this }.getOrDefault(false)

    private companion object {
        const val ID_FILE = "draft_device_id"
    }
}

private const val MAX_DEVICE_NAME = 100

/** "Google Pixel 9"; the model alone when it already starts with the manufacturer. */
internal fun deviceNameOf(
    manufacturer: String,
    model: String,
): String {
    val maker = manufacturer.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    val device = model.trim()
    val name =
        when {
            maker.isEmpty() -> device
            device.startsWith(maker, ignoreCase = true) -> device
            else -> "$maker $device"
        }
    return name.take(MAX_DEVICE_NAME)
}
