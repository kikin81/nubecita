package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.feed.PostView
import kotlinx.serialization.json.Json
import net.kikin.nubecita.data.models.EmbedUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * Pins `postView.editedAt` / `embed.record#viewRecord.editedAt` →
 * [net.kikin.nubecita.data.models.PostUi.editedAt] /
 * [net.kikin.nubecita.data.models.QuotedPostUi.editedAt].
 *
 * The edit timestamp only drives a marker, so a malformed value must lose the
 * marker, never the post (unlike `createdAt`, which is load-bearing).
 */
internal class PostEditedAtMappingTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Test
    fun `an edited post carries its edit time`() {
        val mapped = decode(postJson(editedAt = """"editedAt": "2026-12-17T12:03:00Z",""")).toPostUiCore()
        assertNotNull(mapped)
        assertEquals(Instant.parse("2026-12-17T12:03:00Z"), mapped!!.editedAt)
    }

    @Test
    fun `an edit keeps the original posting time`() {
        val mapped = decode(postJson(editedAt = """"editedAt": "2026-12-17T12:03:00Z",""")).toPostUiCore()
        assertEquals(Instant.parse("2026-12-17T12:00:00Z"), mapped!!.createdAt)
    }

    @Test
    fun `an unedited post has no edit time`() {
        val mapped = decode(postJson(editedAt = "")).toPostUiCore()
        assertNotNull(mapped)
        assertNull(mapped!!.editedAt)
    }

    @Test
    fun `a malformed edit time drops the marker, not the post`() {
        val mapped = decode(postJson(editedAt = """"editedAt": "not a date",""")).toPostUiCore()
        assertNotNull(mapped)
        assertNull(mapped!!.editedAt)
    }

    @Test
    fun `an edited quoted post carries its edit time`() {
        val mapped = decode(postJson(editedAt = "", embed = quoteEmbed(""""editedAt": "2026-12-17T11:58:00Z","""))).toPostUiCore()
        val quoted = assertInstanceOf(EmbedUi.Record::class.java, mapped!!.embed).quotedPost
        assertEquals(Instant.parse("2026-12-17T11:58:00Z"), quoted.editedAt)
    }

    @Test
    fun `an unedited quoted post has no edit time`() {
        val mapped = decode(postJson(editedAt = "", embed = quoteEmbed(""))).toPostUiCore()
        val quoted = assertInstanceOf(EmbedUi.Record::class.java, mapped!!.embed).quotedPost
        assertNull(quoted.editedAt)
    }

    private fun decode(jsonString: String): PostView = json.decodeFromString(PostView.serializer(), jsonString)

    private fun quoteEmbed(editedAt: String): String =
        """
        "embed": {
          "${'$'}type": "app.bsky.embed.record#view",
          "record": {
            "${'$'}type": "app.bsky.embed.record#viewRecord",
            "uri": "at://did:plc:quoted/app.bsky.feed.post/q1",
            "cid": "bafyreiquotedcid00000000000000000000000000000000",
            "author": { "did": "did:plc:quoted", "handle": "quoted.bsky.social" },
            "value": {
              "${'$'}type": "app.bsky.feed.post",
              "text": "quoted",
              "createdAt": "2026-12-17T11:55:00Z"
            },
            $editedAt
            "indexedAt": "2026-12-17T11:55:00Z"
          }
        },
        """.trimIndent()

    private fun postJson(
        editedAt: String,
        embed: String = "",
    ): String =
        """
        {
          "uri": "at://did:plc:fake/app.bsky.feed.post/p1",
          "cid": "bafyreifakecid000000000000000000000000000000000",
          "author": {
            "did": "did:plc:fake",
            "handle": "fake.bsky.social"
          },
          $embed
          $editedAt
          "indexedAt": "2026-12-17T12:00:00Z",
          "record": {
            "${'$'}type": "app.bsky.feed.post",
            "text": "hello",
            "createdAt": "2026-12-17T12:00:00Z"
          }
        }
        """.trimIndent()
}
