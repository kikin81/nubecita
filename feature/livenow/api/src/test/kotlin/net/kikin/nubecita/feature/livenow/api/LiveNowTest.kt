package net.kikin.nubecita.feature.livenow.api

import kotlinx.serialization.json.Json
import net.kikin.nubecita.core.common.navigation.isGuestAccessible
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import net.kikin.nubecita.data.models.VerifiedBadge
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LiveNowTest {
    private val status = LiveStatusUiFixtures.live(thumbUrl = "https://cdn.example/thumb.jpg")
    private val author =
        AuthorUi(
            did = "did:plc:marisol",
            handle = "marisol.dev",
            displayName = "Marisol Vega",
            avatarUrl = "https://cdn.example/avatar.jpg",
            verifiedBadge = VerifiedBadge.Verified,
            liveStatus = status,
        )

    @Test
    fun `from copies the author and the status`() {
        assertEquals(
            LiveNow(
                did = "did:plc:marisol",
                handle = "marisol.dev",
                displayName = "Marisol Vega",
                avatarUrl = "https://cdn.example/avatar.jpg",
                verifiedBadge = VerifiedBadge.Verified,
                statusUri = "at://did:plc:marisol/app.bsky.actor.status/self",
                statusCid = "bafyreibenchlivestatus",
                link = "https://stream.place/marisol.dev",
                domain = "stream.place",
                title = "Shape morphing in Compose, from scratch",
                thumbUrl = "https://cdn.example/thumb.jpg",
                openedFromProfile = false,
            ),
            LiveNow.from(author, status),
        )
        assertTrue(LiveNow.from(author, status, openedFromProfile = true).openedFromProfile)
    }

    @Test
    fun `a status without a cid or a preview keeps them null`() {
        val route = LiveNow.from(author, LiveStatusUiFixtures.live(cid = null))
        assertEquals(null, route.statusCid)
        assertEquals(null, route.thumbUrl)
    }

    @Test
    fun `it survives a round trip through json, as the back stack saves it`() {
        val route = LiveNow.from(author, status, openedFromProfile = true)
        assertEquals(route, Json.decodeFromString(LiveNow.serializer(), Json.encodeToString(LiveNow.serializer(), route)))
    }

    @Test
    fun `a guest may open it`() {
        assertTrue(LiveNow.from(author, status).isGuestAccessible)
    }
}
