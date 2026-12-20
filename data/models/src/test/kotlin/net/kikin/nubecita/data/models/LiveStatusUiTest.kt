package net.kikin.nubecita.data.models

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

internal class LiveStatusUiTest {
    private val noon = Instant.parse("2026-12-19T12:00:00Z")
    private val status = LiveStatusUiFixtures.live(expiresAt = noon)
    private val author =
        AuthorUi(did = "did:plc:a", handle = "a.test", displayName = "A", avatarUrl = null)

    @Test
    fun `live strictly before expiry`() {
        assertTrue(status.isLiveAt(Instant.parse("2026-12-19T11:59:59Z")))
        assertFalse(status.isLiveAt(noon))
        assertFalse(status.isLiveAt(Instant.parse("2026-12-19T12:00:01Z")))
    }

    @Test
    fun `an author is live only while their status is`() {
        val live = author.copy(liveStatus = status)

        assertTrue(live.isLiveAt(Instant.parse("2026-12-19T11:00:00Z")))
        assertFalse(live.isLiveAt(Instant.parse("2026-12-19T13:00:00Z")))
    }

    @Test
    fun `an author with no status is never live`() {
        assertFalse(author.isLiveAt(Instant.DISTANT_PAST))
    }

    @Test
    fun `the fixture is live for the foreseeable future and shows its site`() {
        val fixture = LiveStatusUiFixtures.live()

        assertTrue(fixture.isLiveAt(Instant.parse("2090-01-01T00:00:00Z")))
        assertEquals("stream.place", fixture.domain)
    }
}
