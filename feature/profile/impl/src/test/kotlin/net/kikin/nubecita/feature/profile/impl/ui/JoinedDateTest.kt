package net.kikin.nubecita.feature.profile.impl.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.Locale
import kotlin.time.Instant

class JoinedDateTest {
    private val june2026 = Instant.parse("2026-06-15T12:00:00Z")

    @Test
    fun `English pattern gives month and year`() {
        assertEquals("June 2026", formatJoinedMonthYear(june2026, Locale.US, "MMMM y"))
    }

    @Test
    fun `Spanish pattern gives a lowercase month joined by de`() {
        assertEquals(
            "junio de 2026",
            formatJoinedMonthYear(june2026, Locale.forLanguageTag("es-419"), "MMMM 'de' y"),
        )
    }

    @Test
    fun `Portuguese pattern gives a lowercase month joined by de`() {
        assertEquals(
            "junho de 2026",
            formatJoinedMonthYear(june2026, Locale.forLanguageTag("pt-BR"), "MMMM 'de' y"),
        )
    }

    @Test
    fun `month is read in UTC whatever the device zone`() {
        // 23:30 UTC on 30 June is already July east of UTC.
        val lastEveningOfJune = Instant.parse("2026-06-30T23:30:00Z")
        assertEquals("June 2026", formatJoinedMonthYear(lastEveningOfJune, Locale.US, "MMMM y"))
    }

    @Test
    fun `a pattern java time cannot read falls back to month and year`() {
        assertEquals("June 2026", formatJoinedMonthYear(june2026, Locale.US, "MMMM r"))
    }
}
