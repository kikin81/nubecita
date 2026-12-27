package net.kikin.nubecita.designsystem.component

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.ZoneId
import java.util.Locale
import kotlin.time.Instant

class PublishedDateTest {
    private val utc = ZoneId.of("UTC")
    private val losAngeles = ZoneId.of("America/Los_Angeles")

    @Test
    fun `this year has no year`() {
        assertEquals("Dec 21", format("2026-12-21T12:00:00Z"))
    }

    @Test
    fun `another year is spelled out`() {
        assertEquals("Dec 21, 2024", format("2024-12-21T12:00:00Z"))
    }

    @Test
    fun `the day is the reader's own`() {
        assertEquals("Dec 21", format("2026-12-21T02:00:00Z", zone = utc))
        assertEquals("Dec 20", format("2026-12-21T02:00:00Z", zone = losAngeles))
    }

    @Test
    fun `the year is the reader's own too`() {
        // New Year has passed in UTC, but not where this reader is.
        val now = "2027-01-01T03:00:00Z"
        assertEquals("Dec 31", format("2027-01-01T02:00:00Z", now = now, zone = losAngeles))
        assertEquals("Dec 31, 2026", format("2026-12-31T12:00:00Z", now = now, zone = utc))
    }

    private fun format(
        publishedAt: String,
        now: String = "2026-12-26T12:00:00Z",
        zone: ZoneId = utc,
    ): String =
        formatPublishedDate(Instant.parse(publishedAt), Instant.parse(now), zone, Locale.US) { skeleton ->
            // What Android returns for these skeletons in English.
            mapOf("MMMd" to "MMM d", "yMMMd" to "MMM d, y").getValue(skeleton)
        }
}
