package net.kikin.nubecita.core.posting.internal

import io.github.kikin81.atproto.app.bsky.feed.PostEmbedUnion
import io.github.kikin81.atproto.com.atproto.repo.ApplyWritesCreate
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtField
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.computeRecordCid
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.ReplyRefs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class ThreadBatchTest {
    private val did = "did:plc:abc"
    private val rkey = "3lddddddddd2a"
    private val now = Instant.parse("2026-12-18T12:00:00Z")
    private val postUri = "at://$did/app.bsky.feed.post/$rkey"

    private val prepared =
        PreparedPost(
            text = "hello",
            facets = emptyList(),
            embed = AtField.Missing as AtField<PostEmbedUnion>,
            langs = listOf("en-US"),
        )

    private fun batch(
        audience: PostAudience = PostAudience.DEFAULT,
        replyTo: ReplyRefs? = null,
    ) = buildThreadBatch(did, listOf(prepared), listOf(rkey), replyTo, audience, now)

    private fun ThreadBatch.creates() = writes.map { it as ApplyWritesCreate }

    private fun ThreadBatch.create(collection: String) = creates().single { it.collection.raw == collection }

    @Test
    fun `single post is one create at the given rkey`() {
        val writes = batch().creates()

        val create = writes.single()
        assertEquals("app.bsky.feed.post", create.collection.raw)
        assertEquals(
            AtField.Defined(
                io.github.kikin81.atproto.runtime
                    .RecordKey(rkey),
            ),
            create.rkey,
        )
        assertEquals(
            "2026-12-18T12:00:00Z",
            create.value
                .getValue("createdAt")
                .jsonPrimitive.content,
        )
        assertEquals(
            "app.bsky.feed.post",
            create.value
                .getValue("\$type")
                .jsonPrimitive.content,
        )
        assertEquals(
            "hello",
            create.value
                .getValue("text")
                .jsonPrimitive.content,
        )
    }

    @Test
    fun `computed reference matches the sent JSON`() {
        val batch = batch()

        val record = batch.creates().single().value
        assertEquals(StrongRef(uri = AtUri(postUri), cid = computeRecordCid(record)), batch.posts.single())
    }

    @Test
    fun `limited replies add a threadgate at the post rkey`() {
        val batch = batch(PostAudience(ReplyAudience.Nobody, allowQuotes = true))

        assertEquals(listOf("app.bsky.feed.post", "app.bsky.feed.threadgate"), batch.creates().map { it.collection.raw })
        val gate = batch.create("app.bsky.feed.threadgate")
        assertEquals(
            AtField.Defined(
                io.github.kikin81.atproto.runtime
                    .RecordKey(rkey),
            ),
            gate.rkey,
        )
        assertEquals(
            postUri,
            gate.value
                .getValue("post")
                .jsonPrimitive.content,
        )
        assertEquals(JsonArray(emptyList()), gate.value.getValue("allow"))
    }

    @Test
    fun `combination reply audience writes only the checked rules`() {
        val batch =
            batch(
                PostAudience(
                    ReplyAudience.Combination(followers = true, following = false, mentioned = true),
                    allowQuotes = true,
                ),
            )

        val allow = batch.create("app.bsky.feed.threadgate").value.getValue("allow") as JsonArray
        assertEquals(
            listOf("app.bsky.feed.threadgate#followerRule", "app.bsky.feed.threadgate#mentionRule"),
            allow.map {
                it.jsonObject
                    .getValue("\$type")
                    .jsonPrimitive.content
            },
        )
    }

    @Test
    fun `quotes off adds a postgate at the post rkey`() {
        val batch = batch(PostAudience(ReplyAudience.Everyone, allowQuotes = false))

        assertEquals(listOf("app.bsky.feed.post", "app.bsky.feed.postgate"), batch.creates().map { it.collection.raw })
        val gate = batch.create("app.bsky.feed.postgate")
        assertEquals(
            AtField.Defined(
                io.github.kikin81.atproto.runtime
                    .RecordKey(rkey),
            ),
            gate.rkey,
        )
        assertEquals(
            postUri,
            gate.value
                .getValue("post")
                .jsonPrimitive.content,
        )
        val rules = gate.value.getValue("embeddingRules") as JsonArray
        assertEquals(
            "app.bsky.feed.postgate#disableRule",
            rules
                .single()
                .jsonObject
                .getValue("\$type")
                .jsonPrimitive.content,
        )
    }

    @Test
    fun `default audience adds no gate`() {
        assertEquals(listOf("app.bsky.feed.post"), batch(PostAudience.DEFAULT).creates().map { it.collection.raw })
    }

    @Test
    fun `a reply target adds no gate whatever the audience`() {
        val ref = StrongRef(uri = AtUri("at://did:plc:alice/app.bsky.feed.post/root"), cid = Cid("bafroot"))

        val batch = batch(PostAudience(ReplyAudience.Nobody, allowQuotes = false), replyTo = ReplyRefs(parent = ref, root = ref))

        assertEquals(listOf("app.bsky.feed.post"), batch.creates().map { it.collection.raw })
    }

    @Test
    fun `reply target is written as the post's reply`() {
        val parent = StrongRef(uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"), cid = Cid("bafparent"))
        val root = StrongRef(uri = AtUri("at://did:plc:alice/app.bsky.feed.post/root"), cid = Cid("bafroot"))

        val reply =
            batch(replyTo = ReplyRefs(parent = parent, root = root))
                .creates()
                .single()
                .value
                .getValue("reply")
                .jsonObject

        assertEquals(refJson(root), reply.getValue("root"))
        assertEquals(refJson(parent), reply.getValue("parent"))
    }

    @Test
    fun `more than one post is rejected for now`() {
        assertThrows(IllegalArgumentException::class.java) {
            buildThreadBatch(did, listOf(prepared, prepared), listOf(rkey, "3lddddddddd2b"), null, PostAudience.DEFAULT, now)
        }
    }

    private fun refJson(ref: StrongRef): JsonObject = JsonObject(mapOf("cid" to JsonPrimitive(ref.cid.raw), "uri" to JsonPrimitive(ref.uri.raw)))
}
