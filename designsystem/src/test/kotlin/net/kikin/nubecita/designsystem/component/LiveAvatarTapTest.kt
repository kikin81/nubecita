package net.kikin.nubecita.designsystem.component

import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

class LiveAvatarTapTest {
    private val ends = Instant.parse("2026-12-19T12:00:00Z")
    private val before = Instant.parse("2026-12-19T11:00:00Z")
    private val after = Instant.parse("2026-12-19T13:00:00Z")

    private fun author(live: Boolean = true) =
        AuthorUi(
            did = "did:plc:marisol",
            handle = "marisol.dev",
            displayName = "Marisol",
            avatarUrl = null,
            liveStatus = if (live) LiveStatusUiFixtures.live(expiresAt = ends) else null,
        )

    private val wired = PostCallbacks(onLiveAvatarTap = {})

    @Test
    fun `live and wired opens the card`() {
        assertTrue(avatarTapOpensLiveCard(author(), before, wired))
    }

    @Test
    fun `a status that ended while the post sat in a list opens the profile`() {
        assertFalse(avatarTapOpensLiveCard(author(), after, wired))
    }

    @Test
    fun `the instant it ends counts as ended`() {
        assertFalse(avatarTapOpensLiveCard(author(), ends, wired))
    }

    @Test
    fun `a screen that did not wire the card opens the profile`() {
        assertFalse(avatarTapOpensLiveCard(author(), before, PostCallbacks()))
    }

    @Test
    fun `an author who is not live opens the profile`() {
        assertFalse(avatarTapOpensLiveCard(author(live = false), before, wired))
    }

    @Test
    fun `avatarTap calls exactly one of the two callbacks`() {
        val calls = mutableListOf<String>()
        val callbacks = PostCallbacks(onAuthorTap = { calls += "profile" }, onLiveAvatarTap = { calls += "card" })

        callbacks.avatarTap(author(), now = before)
        callbacks.avatarTap(author(), now = after)
        callbacks.avatarTap(author(live = false), now = before)
        PostCallbacks(onAuthorTap = { calls += "profile" }).avatarTap(author(), now = before)

        assertEquals(listOf("card", "profile", "profile", "profile"), calls)
    }

    @Test
    fun `a live avatar's focus ring clears the burst and stops short of the name`() {
        // 2dp of stroke inside the outset must still be outside the lobe tips,
        // and the name starts 12dp from the avatar.
        assertTrue(LiveAvatarFocusRingOutset.value - 2f > LiveBurstPeakOutset.value)
        assertTrue(LiveAvatarFocusRingOutset.value < 12f)
    }
}
