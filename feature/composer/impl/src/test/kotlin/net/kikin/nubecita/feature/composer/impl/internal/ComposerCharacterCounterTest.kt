package net.kikin.nubecita.feature.composer.impl.internal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ComposerCharacterCounterTest {
    @Test
    fun `within the limit the label is the remaining count`() {
        assertEquals("290", labelFor(graphemeCount = 10, limit = 300, isOverLimit = false))
    }

    @Test
    fun `over the grapheme limit the label is the negative overshoot`() {
        assertEquals("-12", labelFor(graphemeCount = 312, limit = 300, isOverLimit = true))
    }

    @Test
    fun `over the byte limit only the label is the remaining count`() {
        assertEquals("50", labelFor(graphemeCount = 250, limit = 300, isOverLimit = true))
    }

    @Test
    fun `over the byte limit at exactly 300 graphemes the label is zero`() {
        assertEquals("0", labelFor(graphemeCount = 300, limit = 300, isOverLimit = true))
    }

    @Test
    fun `the announcement follows which limit is exceeded`() {
        assertEquals(CounterAnnouncement.Remaining, counterAnnouncement(graphemeCount = 10, limit = 300, isOverLimit = false))
        assertEquals(CounterAnnouncement.OverGraphemes, counterAnnouncement(graphemeCount = 301, limit = 300, isOverLimit = true))
        assertEquals(CounterAnnouncement.TextTooLong, counterAnnouncement(graphemeCount = 300, limit = 300, isOverLimit = true))
        assertEquals(CounterAnnouncement.TextTooLong, counterAnnouncement(graphemeCount = 120, limit = 300, isOverLimit = true))
    }
}
