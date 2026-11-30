package net.kikin.nubecita.core.drafts.internal

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.util.UUID

internal class DraftDeviceIdentityTest {
    @Test
    fun `the id is a uuid and is stable across instances`(
        @TempDir dir: File,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val first = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", dispatcher).get()
        val second = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", dispatcher).get()

        assertEquals(first.id, second.id)
        assertEquals(first.id, UUID.fromString(first.id).toString())
        assertEquals("Google Pixel 9", first.name)
    }

    @Test
    fun `a corrupt id file is replaced`(
        @TempDir dir: File,
    ) = runTest {
        File(dir, "draft_device_id").writeText("not-a-uuid")

        val id = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", StandardTestDispatcher(testScheduler)).get().id

        assertEquals(id, UUID.fromString(id).toString())
        assertEquals(id, File(dir, "draft_device_id").readText().trim())
    }

    @Test
    fun `an id file that can't be read fails instead of replacing the id`(
        @TempDir dir: File,
    ) = runTest {
        // A directory where the file should be: it exists, and reading it throws.
        // Replacing the id here would turn every image this install saved into
        // "another device's" for good.
        val blocked = File(dir, "draft_device_id").apply { mkdir() }

        assertThrows<IOException> { DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", StandardTestDispatcher(testScheduler)).get() }

        assertTrue(blocked.isDirectory)
    }

    @Test
    fun `concurrent first callers agree on one id`(
        @TempDir dir: File,
    ) = runTest {
        val identity = DefaultDraftDeviceIdentity(dir, "Google", "Pixel 9", StandardTestDispatcher(testScheduler))

        val ids = List(8) { async { identity.get().id } }.awaitAll()

        assertEquals(1, ids.toSet().size)
    }

    @Test
    fun `a missing directory is created`(
        @TempDir dir: File,
    ) = runTest {
        val nested = File(dir, "no_backup")

        val id = DefaultDraftDeviceIdentity(nested, "Google", "Pixel 9", StandardTestDispatcher(testScheduler)).get().id

        assertEquals(id, File(nested, "draft_device_id").readText().trim())
    }

    @Test
    fun `two installs get different ids`(
        @TempDir a: File,
        @TempDir b: File,
    ) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        assertNotEquals(
            DefaultDraftDeviceIdentity(a, "Google", "Pixel 9", dispatcher).get().id,
            DefaultDraftDeviceIdentity(b, "Google", "Pixel 9", dispatcher).get().id,
        )
    }

    @Test
    fun `device name is manufacturer and model`() {
        assertEquals("Google Pixel 9 Pro Fold", deviceNameOf("Google", "Pixel 9 Pro Fold"))
        assertEquals("Samsung SM-S918B", deviceNameOf("samsung", "SM-S918B"))
        assertEquals("OnePlus 8 Pro", deviceNameOf("OnePlus", "OnePlus 8 Pro"))
        assertEquals("Pixel 9", deviceNameOf("", "Pixel 9"))
        assertEquals(100, deviceNameOf("x".repeat(80), "y".repeat(80)).length)
    }
}
