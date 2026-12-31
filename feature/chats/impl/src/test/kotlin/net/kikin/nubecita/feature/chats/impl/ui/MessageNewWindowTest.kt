package net.kikin.nubecita.feature.chats.impl.ui

import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.navigation.AppWindowOpener
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.feature.chats.impl.MessageUi
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

internal class MessageNewWindowTest {
    private val opened = mutableListOf<NavKey>()
    private val opener = AppWindowOpener { opened += it }

    @Test
    fun `a shared post opens in a new window`() {
        message(EmbedUi.Record(quotedPost("at://post"))).newWindowActionOrNull(opener)?.invoke()

        assertEquals(listOf<NavKey>(PostDetailRoute("at://post")), opened)
    }

    @Test
    fun `a message without a post has nothing to open`() {
        assertNull(message(embed = null).newWindowActionOrNull(opener))
        assertNull(message(EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound)).newWindowActionOrNull(opener))
    }

    @Test
    fun `nothing is offered where a second window has no room`() {
        assertNull(message(EmbedUi.Record(quotedPost("at://post"))).newWindowActionOrNull(opener = null))
    }

    private fun message(embed: EmbedUi.RecordOrUnavailable?) =
        MessageUi(
            id = "m1",
            senderDid = "did:plc:alice",
            isOutgoing = false,
            text = "",
            isDeleted = false,
            sentAt = Instant.parse("2026-01-01T12:00:00Z"),
            embed = embed,
        )

    private fun quotedPost(uri: String) =
        QuotedPostUi(
            uri = uri,
            cid = "bafy",
            author = AuthorUi(did = "did:plc:bob", handle = "bob.bsky.social", displayName = "Bob", avatarUrl = null),
            createdAt = Instant.parse("2026-01-01T12:00:00Z"),
            text = "hello",
            facets = persistentListOf(),
            embed = QuotedEmbedUi.Empty,
        )
}
