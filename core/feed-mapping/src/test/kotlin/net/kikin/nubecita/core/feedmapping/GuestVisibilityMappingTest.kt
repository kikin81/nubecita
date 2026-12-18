package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.feed.FeedViewPost
import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.github.kikin81.atproto.com.atproto.label.Label
import kotlinx.serialization.json.Json
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FeedItemUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the `!no-unauthenticated` rule: an account can ask not to be shown to
 * logged-out readers, and the public AppView returns its posts to them anyway,
 * so the client has to withhold them.
 *
 * The two directions are not symmetric:
 *
 * - Hiding too little shows a guest someone who asked not to be shown.
 * - Hiding too much takes posts away from a signed-in reader. The flag is
 *   therefore explicit: it is never inferred from a missing viewer DID, which
 *   is also what a signed-in reader's cold start looks like while the session
 *   is still loading.
 */
internal class GuestVisibilityMappingTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Test
    fun `a guest is not shown a post whose author asks for signed-in viewers`() {
        val view = decode(post(authorLabels = SIGNED_IN_ONLY))

        assertNull(view.toPostUiCore(viewerIsGuest = true))
        assertNull(view.toFlatFeedItemUiSingle(viewerIsGuest = true))
    }

    @Test
    fun `a signed-in reader is shown the same post`() {
        val view = decode(post(authorLabels = SIGNED_IN_ONLY))

        assertNotNull(view.toPostUiCore(viewerDid = "did:plc:reader", viewerIsGuest = false))
    }

    /**
     * What a cold start looks like before the session has loaded: no viewer DID
     * yet, and not a guest. Nothing may be withheld.
     */
    @Test
    fun `a missing viewer did alone hides nothing`() {
        val view = decode(post(authorLabels = SIGNED_IN_ONLY))

        assertNotNull(view.toPostUiCore(viewerDid = null, viewerIsGuest = false))
    }

    @Test
    fun `a guest is shown a post by an author with no such label`() {
        assertNotNull(decode(post(authorLabels = "")).toPostUiCore(viewerIsGuest = true))
        assertNotNull(decode(post(authorLabels = label("porn"))).toPostUiCore(viewerIsGuest = true))
    }

    /**
     * The label is an account label. The same value on the post's own label
     * list is not the author's request and does not hide the post.
     */
    @Test
    fun `the label on the post rather than the author does not hide it`() {
        val view = decode(post(authorLabels = "", postLabels = SIGNED_IN_ONLY))

        assertNotNull(view.toPostUiCore(viewerIsGuest = true))
    }

    @Test
    fun `a negated label does not hide the post`() {
        val view = decode(post(authorLabels = label(NO_UNAUTHENTICATED_LABEL, negated = true)))

        assertNotNull(view.toPostUiCore(viewerIsGuest = true))
    }

    @Test
    fun `a guest sees a quoted post by such an author as unavailable`() {
        val view = decode(post(authorLabels = "", embed = quote(quotedAuthorLabels = SIGNED_IN_ONLY)))

        val post = requireNotNull(view.toPostUiCore(viewerIsGuest = true))

        val embed = assertInstanceOf(EmbedUi.RecordUnavailable::class.java, post.embed)
        assertEquals(EmbedUi.RecordUnavailable.Reason.SignedInOnly, embed.reason)
    }

    @Test
    fun `a signed-in reader sees the same quoted post`() {
        val view = decode(post(authorLabels = "", embed = quote(quotedAuthorLabels = SIGNED_IN_ONLY)))

        val post = requireNotNull(view.toPostUiCore(viewerDid = "did:plc:reader", viewerIsGuest = false))

        assertInstanceOf(EmbedUi.Record::class.java, post.embed)
    }

    @Test
    fun `a guest sees the media of a quote-with-media but not the quoted post`() {
        val view = decode(post(authorLabels = "", embed = quoteWithMedia(quotedAuthorLabels = SIGNED_IN_ONLY)))

        val post = requireNotNull(view.toPostUiCore(viewerIsGuest = true))

        val embed = assertInstanceOf(EmbedUi.RecordWithMedia::class.java, post.embed)
        val record = assertInstanceOf(EmbedUi.RecordUnavailable::class.java, embed.record)
        assertEquals(EmbedUi.RecordUnavailable.Reason.SignedInOnly, record.reason)
    }

    @Test
    fun `a guest's feed page leaves out such an author's entry and keeps the rest`() {
        val page =
            listOf(
                entry(post(uri = "at://p1", authorLabels = "")),
                entry(post(uri = "at://p2", authorLabels = SIGNED_IN_ONLY)),
                entry(post(uri = "at://p3", authorLabels = "")),
            )

        val guest = page.toFeedItemsUi(viewerIsGuest = true)
        val signedIn = page.toFeedItemsUi(viewerDid = "did:plc:reader", viewerIsGuest = false)
        val loading = page.toFeedItemsUi(viewerDid = null, viewerIsGuest = false)

        assertEquals(listOf("at://p1", "at://p3"), guest.map { (it as FeedItemUi.Single).post.id })
        assertEquals(3, signedIn.size)
        assertEquals(3, loading.size)
    }

    /**
     * The reply is by someone who did not ask to be hidden, so it stays. The
     * post it answers is withheld, and a cluster with a hole in it is not a
     * cluster, so it is shown on its own.
     */
    @Test
    fun `a guest sees a reply to such an author without the post it answers`() {
        val reply =
            entry(
                post = post(uri = "at://leaf", authorLabels = ""),
                root = post(uri = "at://root", authorLabels = SIGNED_IN_ONLY),
                parent = post(uri = "at://root", authorLabels = SIGNED_IN_ONLY),
            )

        val guest = reply.toFeedItemUiOrNull(viewerIsGuest = true)
        val signedIn = reply.toFeedItemUiOrNull(viewerDid = "did:plc:reader", viewerIsGuest = false)

        assertEquals("at://leaf", assertInstanceOf(FeedItemUi.Single::class.java, guest).post.id)
        assertInstanceOf(FeedItemUi.ReplyCluster::class.java, signedIn)
    }

    @Test
    fun `the predicate reads only the signed-in-only label and ignores negations`() {
        assertTrue(labels(SIGNED_IN_ONLY).asksForSignedInViewers())
        assertTrue(labels(label("porn") + "," + SIGNED_IN_ONLY).asksForSignedInViewers())
        assertFalse(labels(label("porn")).asksForSignedInViewers())
        assertFalse(labels(label(NO_UNAUTHENTICATED_LABEL, negated = true)).asksForSignedInViewers())
        assertFalse(emptyList<Label>().asksForSignedInViewers())
        assertFalse((null as List<Label>?).asksForSignedInViewers())
    }

    private fun decode(jsonString: String): PostView = json.decodeFromString(PostView.serializer(), jsonString)

    private fun entry(
        post: String,
        root: String? = null,
        parent: String? = null,
    ): FeedViewPost {
        val reply =
            if (root != null && parent != null) {
                """, "reply": { "root": ${root.asPostViewMember()}, "parent": ${parent.asPostViewMember()} }"""
            } else {
                ""
            }
        return json.decodeFromString(FeedViewPost.serializer(), """{ "post": $post $reply }""")
    }

    /** A union slot is matched on its `$type`, which a bare post object does not carry. */
    private fun String.asPostViewMember(): String = """{ "${'$'}type": "app.bsky.feed.defs#postView", """ + trim().removePrefix("{")

    private fun labels(inner: String): List<Label> = decode(post(authorLabels = inner)).author.labels.orEmpty()

    private companion object {
        fun label(
            value: String,
            negated: Boolean = false,
        ): String =
            """
            {
              "src": "did:plc:author",
              "uri": "at://did:plc:author/app.bsky.actor.profile/self",
              "val": "$value",
              ${if (negated) "\"neg\": true," else ""}
              "cts": "2026-01-01T12:00:00.000Z"
            }
            """

        val SIGNED_IN_ONLY = label(NO_UNAUTHENTICATED_LABEL)

        fun author(
            did: String,
            labels: String,
        ): String =
            """
            {
              "did": "$did",
              "handle": "${did.substringAfterLast(':')}.bsky.social",
              "labels": [$labels]
            }
            """

        const val RECORD = """
            {
              "${'$'}type": "app.bsky.feed.post",
              "text": "hello",
              "createdAt": "2026-01-01T12:00:00.000Z"
            }
        """

        fun post(
            authorLabels: String,
            postLabels: String = "",
            embed: String? = null,
            uri: String = "at://did:plc:author/app.bsky.feed.post/p1",
        ): String =
            """
            {
              "uri": "$uri",
              "cid": "bafyfake",
              "author": ${author("did:plc:author", authorLabels)},
              "record": $RECORD,
              ${if (embed != null) "\"embed\": $embed," else ""}
              "labels": [$postLabels],
              "indexedAt": "2026-01-01T12:00:00.000Z"
            }
            """

        fun quotedRecord(quotedAuthorLabels: String): String =
            """
            {
              "${'$'}type": "app.bsky.embed.record#viewRecord",
              "uri": "at://did:plc:quoted/app.bsky.feed.post/q1",
              "cid": "bafyquoted",
              "author": ${author("did:plc:quoted", quotedAuthorLabels)},
              "value": $RECORD,
              "indexedAt": "2026-01-01T12:00:00.000Z"
            }
            """

        fun quote(quotedAuthorLabels: String): String =
            """
            {
              "${'$'}type": "app.bsky.embed.record#view",
              "record": ${quotedRecord(quotedAuthorLabels)}
            }
            """

        fun quoteWithMedia(quotedAuthorLabels: String): String =
            """
            {
              "${'$'}type": "app.bsky.embed.recordWithMedia#view",
              "record": { "record": ${quotedRecord(quotedAuthorLabels)} },
              "media": {
                "${'$'}type": "app.bsky.embed.images#view",
                "images": [
                  { "thumb": "https://cdn.example/t.jpg", "fullsize": "https://cdn.example/f.jpg", "alt": "" }
                ]
              }
            }
            """
    }
}
