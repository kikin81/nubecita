package net.kikin.nubecita.core.posting.internal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class RkeysTest {
    private val frozen = { 1_800_000_000_000_000L }

    @Test
    fun `newRkeys returns strictly increasing tids`() {
        val rkeys = chainedRkeys(count = 25, nowMicros = frozen)

        assertEquals(25, rkeys.size)
        assertEquals(25, rkeys.toSet().size)
        assertEquals(true, rkeys.zipWithNext().all { (earlier, later) -> earlier < later })
    }

    @Test
    fun `one rkey is one key`() {
        assertEquals(1, chainedRkeys(count = 1, nowMicros = frozen).size)
    }

    @Test
    fun `no keys is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { chainedRkeys(count = 0) }
    }
}
