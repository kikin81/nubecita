package net.kikin.nubecita.core.posting

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Instant

internal class OutgoingPostTest {
    private val error = ComposerError.Network(RuntimeException("offline"))

    @Test
    fun `failedThreadIds returns one id for a failed thread of three`() {
        val posts =
            listOf(
                entry("a0", "thread-a", 0, 3, OutgoingPostStatus.Failed(error)),
                entry("a1", "thread-a", 1, 3, OutgoingPostStatus.Failed(error)),
                entry("a2", "thread-a", 2, 3, OutgoingPostStatus.Failed(error)),
            )

        assertEquals(setOf("thread-a"), posts.failedThreadIds())
    }

    @Test
    fun `failedThreadIds skips threads that are sending or sent`() {
        val posts =
            listOf(
                entry("a0", "thread-a", 0, 1, OutgoingPostStatus.Sending),
                entry("b0", "thread-b", 0, 1, OutgoingPostStatus.Sent("at://b0")),
                entry("c0", "thread-c", 0, 2, OutgoingPostStatus.Failed(error)),
                entry("c1", "thread-c", 1, 2, OutgoingPostStatus.Failed(error)),
            )

        assertEquals(setOf("thread-c"), posts.failedThreadIds())
    }

    private fun entry(
        localId: String,
        threadId: String,
        index: Int,
        size: Int,
        status: OutgoingPostStatus,
    ) = OutgoingPost(
        localId = localId,
        draft = PostDraft(text = "t", attachments = emptyList(), replyTo = null, replyToUri = null),
        post =
            PostUi(
                id = "local:$localId",
                cid = "",
                author = AuthorUi(did = "did:plc:me", handle = "me.test", displayName = "me", avatarUrl = null),
                createdAt = Instant.parse("2026-12-18T12:00:00Z"),
                text = "t",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(isOwnPost = true),
                repostedBy = null,
            ),
        status = status,
        threadId = threadId,
        threadIndex = index,
        threadSize = size,
    )
}
