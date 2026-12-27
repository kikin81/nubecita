package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.embed.RecordView
import io.github.kikin81.atproto.app.bsky.feed.PostView
import kotlinx.serialization.json.Json
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.EmbedUi.RecordCard.Kind
import net.kikin.nubecita.data.models.EmbedUi.RecordUnavailable.Reason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

/**
 * A post can embed a record that is not a post. Those used to fall into the
 * "Quoted post unavailable" chip, which claimed something was gone when it was
 * there (nubecita-vszf).
 */
internal class RecordCardMappingTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Test
    fun `a moderation list maps to its card`() {
        assertEquals(
            EmbedUi.RecordCard(
                uri = "at://did:plc:creator/app.bsky.graph.list/abc",
                kind = Kind.ModerationList,
                title = "deadenders & vote-shamers",
                creatorHandle = "creator.example",
                description = "Who is on it, and why",
                avatarUrl = "https://cdn.example/list.jpg",
            ),
            map(list(purpose = "app.bsky.graph.defs#modlist")),
        )
    }

    @Test
    fun `every other list purpose is a plain list`() {
        listOf("curatelist", "referencelist", "somethingnew").forEach { purpose ->
            assertEquals(Kind.List, card(list(purpose = "app.bsky.graph.defs#$purpose")).kind, purpose)
        }
    }

    @Test
    fun `a feed maps to its card`() {
        assertEquals(
            EmbedUi.RecordCard(
                uri = "at://did:plc:creator/app.bsky.feed.generator/cats",
                kind = Kind.Feed,
                title = "Cats",
                creatorHandle = "creator.example",
                description = "Only cats",
                avatarUrl = "https://cdn.example/feed.jpg",
            ),
            map(
                """
                {
                  "${'$'}type": "app.bsky.feed.defs#generatorView",
                  "uri": "at://did:plc:creator/app.bsky.feed.generator/cats",
                  "cid": "$CID",
                  "did": "did:web:feeds.example",
                  "creator": $CREATOR,
                  "displayName": "Cats",
                  "description": "Only cats",
                  "avatar": "https://cdn.example/feed.jpg",
                  "indexedAt": "2026-12-01T12:00:00Z"
                }
                """,
            ),
        )
    }

    @Test
    fun `a starter pack takes its name and description from the pack record`() {
        assertEquals(
            EmbedUi.RecordCard(
                uri = "at://did:plc:creator/app.bsky.graph.starterpack/xyz",
                kind = Kind.StarterPack,
                title = "Android people",
                creatorHandle = "creator.example",
                description = "Folks who build apps",
            ),
            map(starterPack(""""name": " Android people ", "description": "Folks who build apps", """)),
        )
    }

    @Test
    fun `a labeler is named after its account`() {
        assertEquals(
            EmbedUi.RecordCard(
                uri = "at://did:plc:creator/app.bsky.labeler.service/self",
                kind = Kind.Labeler,
                title = "The Creator",
                creatorHandle = "creator.example",
                description = "Makes things",
                avatarUrl = "https://cdn.example/creator.jpg",
            ),
            map(LABELER),
        )
    }

    @Test
    fun `a record without a usable name is titled with its creator's handle`() {
        assertEquals("creator.example", card(list(name = "  ")).title)
        assertEquals("creator.example", card(starterPack("")).title)
    }

    @Test
    fun `a blank description counts as none`() {
        assertEquals(null, card(list(description = " \\n ")).description)
    }

    @Test
    fun `a record type this version does not know is unsupported, not unavailable`() {
        assertEquals(
            EmbedUi.RecordUnavailable(Reason.UnsupportedType),
            map("""{ "${'$'}type": "app.bsky.future.defs#thingView", "uri": "at://did:plc:creator/app.bsky.future.thing/1" }"""),
        )
    }

    @Test
    fun `a post that fails to decode is still an unavailable post`() {
        assertEquals(
            EmbedUi.RecordUnavailable(Reason.Unknown),
            map(
                """
                {
                  "${'$'}type": "app.bsky.embed.record#viewRecord",
                  "uri": "at://did:plc:creator/app.bsky.feed.post/1",
                  "cid": "$CID",
                  "author": $CREATOR,
                  "value": { "${'$'}type": "app.bsky.feed.post" },
                  "indexedAt": "2026-12-01T12:00:00Z"
                }
                """,
            ),
        )
    }

    @Test
    fun `a guest does not see a labeler whose account asks for signed-in viewers`() {
        val labeler =
            LABELER.replace(
                CREATOR,
                CREATOR.dropLast(1) +
                    """, "labels": [{ "src": "did:plc:creator", "uri": "did:plc:creator", "val": "!no-unauthenticated", "cts": "2026-12-01T12:00:00Z" }] }""",
            )

        assertEquals(EmbedUi.RecordUnavailable(Reason.SignedInOnly), map(labeler, viewerIsGuest = true))
        assertEquals(Kind.Labeler, card(labeler).kind)
    }

    @Test
    fun `a list beside the post's own pictures keeps both`() {
        val post =
            json.decodeFromString(
                PostView.serializer(),
                """
                {
                  "uri": "at://did:plc:author/app.bsky.feed.post/1",
                  "cid": "$CID",
                  "author": $CREATOR,
                  "record": {},
                  "indexedAt": "2026-12-01T12:00:00Z",
                  "embed": {
                    "${'$'}type": "app.bsky.embed.recordWithMedia#view",
                    "record": { "record": ${list()} },
                    "media": {
                      "${'$'}type": "app.bsky.embed.images#view",
                      "images": [{ "thumb": "https://cdn.example/t.jpg", "fullsize": "https://cdn.example/f.jpg", "alt": "" }]
                    }
                  }
                }
                """,
            )

        val embed = assertInstanceOf(EmbedUi.RecordWithMedia::class.java, post.embed.toEmbedUi())
        assertEquals(Kind.List, assertInstanceOf(EmbedUi.RecordCard::class.java, embed.record).kind)
        assertInstanceOf(EmbedUi.Images::class.java, embed.media)
    }

    private fun card(record: String): EmbedUi.RecordCard = assertInstanceOf(EmbedUi.RecordCard::class.java, map(record))

    private fun map(
        record: String,
        viewerIsGuest: Boolean = false,
    ): EmbedUi.RecordOrUnavailable =
        json
            .decodeFromString(RecordView.serializer(), """{ "record": $record }""")
            .toRecordOrUnavailable(viewerIsGuest)

    private fun list(
        name: String = "deadenders & vote-shamers",
        purpose: String = "app.bsky.graph.defs#curatelist",
        description: String = "Who is on it, and why",
    ): String =
        """
        {
          "${'$'}type": "app.bsky.graph.defs#listView",
          "uri": "at://did:plc:creator/app.bsky.graph.list/abc",
          "cid": "$CID",
          "creator": $CREATOR,
          "name": "$name",
          "purpose": "$purpose",
          "description": "$description",
          "avatar": "https://cdn.example/list.jpg",
          "listItemCount": 287,
          "indexedAt": "2026-12-01T12:00:00Z"
        }
        """

    private fun starterPack(recordFields: String): String =
        """
        {
          "${'$'}type": "app.bsky.graph.defs#starterPackViewBasic",
          "uri": "at://did:plc:creator/app.bsky.graph.starterpack/xyz",
          "cid": "$CID",
          "creator": $CREATOR,
          "record": { $recordFields "${'$'}type": "app.bsky.graph.starterpack" },
          "listItemCount": 12,
          "indexedAt": "2026-12-01T12:00:00Z"
        }
        """

    private companion object {
        const val CID = "bafyreifakecid000000000000000000000000000000000"

        const val CREATOR =
            """{ "did": "did:plc:creator", "handle": "creator.example", "displayName": "The Creator", "description": "Makes things", "avatar": "https://cdn.example/creator.jpg" }"""

        const val LABELER = """
            {
              "${'$'}type": "app.bsky.labeler.defs#labelerView",
              "uri": "at://did:plc:creator/app.bsky.labeler.service/self",
              "cid": "$CID",
              "creator": $CREATOR,
              "indexedAt": "2026-12-01T12:00:00Z"
            }
            """
    }
}
