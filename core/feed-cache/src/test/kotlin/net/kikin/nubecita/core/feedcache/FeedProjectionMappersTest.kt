package net.kikin.nubecita.core.feedcache

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import net.kikin.nubecita.core.database.model.CachedPostEntity
import net.kikin.nubecita.core.database.model.FeedItemEntity
import net.kikin.nubecita.core.database.model.FeedItemMemberEntity
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.data.models.ThreadPositionUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private val json =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

private fun postViewJson(
    uri: String,
    signedInOnlyAuthor: Boolean = false,
): JsonObject =
    buildJsonObject {
        put("\$type", "app.bsky.feed.defs#postView")
        put("uri", uri)
        put("cid", "bafyreiekyd2wqraqliwm3qolheg6txryqncxhf7zkdlqbogqlj6szorvhq")
        putJsonObject("author") {
            put("did", "did:plc:author")
            put("handle", "alice.bsky.social")
            put("displayName", "Alice")
            if (signedInOnlyAuthor) {
                putJsonArray("labels") {
                    addJsonObject {
                        put("src", "did:plc:author")
                        put("uri", "at://did:plc:author/app.bsky.actor.profile/self")
                        put("val", "!no-unauthenticated")
                        put("cts", "2026-04-15T19:51:13.000Z")
                    }
                }
            }
        }
        putJsonObject("record") {
            put("\$type", "app.bsky.feed.post")
            put("text", "body of $uri")
            put("createdAt", "2026-04-15T19:51:12.861Z")
        }
        put("indexedAt", "2026-04-15T19:51:13.000Z")
    }

private fun storedPost(
    uri: String,
    signedInOnlyAuthor: Boolean = false,
) = CachedPostEntity(
    accountDid = ACCOUNT,
    uri = uri,
    cid = "cid-$uri",
    authorDid = "did:plc:author",
    text = "body of $uri",
    postBlob = json.encodeToString(JsonObject.serializer(), postViewJson(uri, signedInOnlyAuthor)),
)

private fun tombstone(
    uri: String,
    kind: String,
    author: String? = "did:plc:blocked",
) = CachedPostEntity(accountDid = ACCOUNT, uri = uri, authorDid = author, unavailable = kind)

private const val ACCOUNT = "did:plc:me"

private fun item(
    variant: String?,
    key: String,
    memberUris: List<String>,
    suppressed: Int = 0,
    ellipsis: Boolean? = null,
    rowType: String = FeedItemEntity.ROW_TYPE_ITEM,
): Pair<FeedItemEntity, List<FeedItemMemberEntity>> {
    val entity =
        FeedItemEntity(
            accountDid = ACCOUNT,
            feedType = "FOLLOWING",
            feedUri = "",
            position = 0,
            rowType = rowType,
            variant = variant,
            itemKey = key,
            leafUri = memberUris.lastOrNull(),
            suppressedReplyCount = suppressed,
            hasEllipsis = ellipsis,
        )
    val members =
        memberUris.mapIndexed { i, uri ->
            FeedItemMemberEntity(ACCOUNT, "FOLLOWING", "", 0, i, uri)
        }
    return entity to members
}

private fun rehydrate(
    pair: Pair<FeedItemEntity, List<FeedItemMemberEntity>>,
    posts: List<CachedPostEntity>,
    viewerDid: String? = ACCOUNT,
    viewerIsGuest: Boolean = false,
): FeedItemUi? =
    pair.first.toFeedItemUi(
        members = pair.second,
        postsByUri = posts.associateBy { it.uri },
        viewerDid = viewerDid,
        prefs = ModerationPrefs.DEFAULT,
        viewerIsGuest = viewerIsGuest,
    )

internal class FeedProjectionMappersTest {
    @Test
    fun `a guest does not get a row whose post is by a signed-in-only author`() {
        val row = item("single", "at://p1", listOf("at://p1"))
        val posts = listOf(storedPost("at://p1", signedInOnlyAuthor = true))

        assertNull(rehydrate(row, posts, viewerDid = null, viewerIsGuest = true))
        assertInstanceOf(FeedItemUi.Single::class.java, rehydrate(row, posts))
        // Loading: no viewer DID yet, and not a guest.
        assertInstanceOf(FeedItemUi.Single::class.java, rehydrate(row, posts, viewerDid = null, viewerIsGuest = false))
    }

    /**
     * A guest's own partition is never written with such a cluster: the write
     * path maps the page with the same flag and stores the reply on its own.
     * This is the read path's answer if it ever meets one anyway — the same as
     * for any other cluster with an unreadable slot.
     */
    @Test
    fun `a guest does not get a cluster with a signed-in-only author's post in it`() {
        val row = item("cluster", "at://leaf", listOf("at://root", "at://parent", "at://leaf"))
        val posts = listOf(storedPost("at://root"), storedPost("at://parent", signedInOnlyAuthor = true), storedPost("at://leaf"))

        assertNull(rehydrate(row, posts, viewerDid = null, viewerIsGuest = true))
        assertInstanceOf(FeedItemUi.ReplyCluster::class.java, rehydrate(row, posts))
    }

    @Test
    fun `a single round-trips with its suppressed count`() {
        val result = rehydrate(item("single", "at://p1", listOf("at://p1"), suppressed = 3), listOf(storedPost("at://p1")))

        val single = assertInstanceOf(FeedItemUi.Single::class.java, result)
        assertEquals("at://p1", single.post.id)
        assertEquals(3, single.suppressedReplyCount)
    }

    @Test
    fun `a cluster round-trips root parent leaf in ordinal order`() {
        val uris = listOf("at://root", "at://parent", "at://leaf")
        val result = rehydrate(item("cluster", "at://leaf", uris, ellipsis = true), uris.map(::storedPost))

        val cluster = assertInstanceOf(FeedItemUi.ReplyCluster::class.java, result)
        assertEquals("at://root", cluster.root.id)
        assertEquals("at://parent", cluster.parent.id)
        assertEquals("at://leaf", cluster.leaf.id)
        assertTrue(cluster.hasEllipsis)
    }

    @Test
    fun `hasEllipsis defaults to false when it was never stored`() {
        val uris = listOf("at://root", "at://parent", "at://leaf")
        val result = rehydrate(item("cluster", "at://leaf", uris, ellipsis = null), uris.map(::storedPost))

        assertEquals(false, assertInstanceOf(FeedItemUi.ReplyCluster::class.java, result).hasEllipsis)
    }

    @Test
    fun `a chain round-trips every post in render order`() {
        val uris = listOf("at://c1", "at://c2", "at://c3")
        val result = rehydrate(item("chain", "at://c3", uris), uris.map(::storedPost))

        val chain = assertInstanceOf(FeedItemUi.SelfThreadChain::class.java, result)
        assertEquals(uris, chain.posts.map { it.id })
    }

    @Test
    fun `member order comes from the ordinal, not the list order`() {
        // The write path may hand members over in any order; ordinal is the
        // contract, and a chain rendered out of order would be wrong rather
        // than merely untidy.
        val (entity, members) = item("chain", "at://c3", listOf("at://c1", "at://c2", "at://c3"))
        val shuffled = listOf(members[2], members[0], members[1])

        val chain =
            assertInstanceOf(
                FeedItemUi.SelfThreadChain::class.java,
                entity.toFeedItemUi(
                    members = shuffled,
                    postsByUri = listOf("at://c1", "at://c2", "at://c3").map(::storedPost).associateBy { it.uri },
                    viewerDid = ACCOUNT,
                    prefs = ModerationPrefs.DEFAULT,
                ),
            )

        assertEquals(listOf("at://c1", "at://c2", "at://c3"), chain.posts.map { it.id })
    }

    @Test
    fun `a chain drops a post deleted out of its middle`() {
        // A deleted post stays in the store as a tombstone, so the member row
        // still resolves — to something unreadable, which must not render.
        val uris = listOf("at://c1", "at://c2", "at://c3")
        val result =
            rehydrate(
                item("chain", "at://c3", uris),
                listOf(storedPost("at://c1"), tombstone("at://c2", UNAVAILABLE_NOT_FOUND, author = null), storedPost("at://c3")),
            )

        val chain = assertInstanceOf(FeedItemUi.SelfThreadChain::class.java, result)
        assertEquals(listOf("at://c1", "at://c3"), chain.posts.map { it.id })
    }

    @Test
    fun `a chain reduced to one readable post becomes a Single`() {
        // Moderation or a missing row can thin a chain. A one-link chain is not
        // a chain, and rendering it as one would draw thread connectors around
        // a lone post.
        val uris = listOf("at://c1", "at://c2")
        val result = rehydrate(item("chain", "at://c2", uris), listOf(storedPost("at://c1")))

        assertInstanceOf(FeedItemUi.Single::class.java, result)
    }

    @Test
    fun `a cluster missing a slot is skipped rather than rendered partial`() {
        val uris = listOf("at://root", "at://parent", "at://leaf")
        // parent absent from the store
        val result = rehydrate(item("cluster", "at://leaf", uris), listOf(storedPost("at://root"), storedPost("at://leaf")))

        assertNull(result)
    }

    @Test
    fun `a blocked tombstone round-trips with its author`() {
        val result = rehydrate(item("blocked", "blocked:at://gone", listOf("at://gone")), listOf(tombstone("at://gone", "blocked")))

        val blocked = assertInstanceOf(FeedItemUi.Blocked::class.java, result)
        assertEquals("at://gone", blocked.uri)
        assertEquals("did:plc:blocked", blocked.authorDid)
    }

    @Test
    fun `a not-found tombstone round-trips`() {
        val result =
            rehydrate(item("notfound", "notfound:at://missing", listOf("at://missing")), listOf(tombstone("at://missing", "notfound", author = null)))

        assertEquals("at://missing", assertInstanceOf(FeedItemUi.NotFound::class.java, result).uri)
    }

    @Test
    fun `a seam row is not a FeedItemUi`() {
        // A seam is a row in this table but has no place in the shared sealed
        // type; the consuming feature maps it to its own UI item.
        val result = rehydrate(item(null, "seam:-1", emptyList(), rowType = FeedItemEntity.ROW_TYPE_SEAM), emptyList())

        assertNull(result)
    }

    @Test
    fun `an unreadable blob yields null rather than throwing`() {
        val broken = storedPost("at://p1").copy(postBlob = "{ not valid json")
        assertNull(rehydrate(item("single", "at://p1", listOf("at://p1")), listOf(broken)))
    }

    @Test
    fun `an unrecognized variant yields null`() {
        assertNull(rehydrate(item("something-new", "at://p1", listOf("at://p1")), listOf(storedPost("at://p1"))))
    }

    @Test
    fun `each member post gets the thread position stored on its row`() {
        val uris = listOf("at://root", "at://parent", "at://leaf")
        val (entity, members) = item("cluster", "at://leaf", uris)
        val numbered =
            members.mapIndexed { i, member -> member.copy(opThreadIndex = i + 1, opThreadCount = 5) }

        val cluster = assertInstanceOf(FeedItemUi.ReplyCluster::class.java, rehydrate(entity to numbered, uris.map(::storedPost)))

        assertEquals(ThreadPositionUi(index = 1, count = 5), cluster.root.threadPosition)
        assertEquals(ThreadPositionUi(index = 2, count = 5), cluster.parent.threadPosition)
        assertEquals(ThreadPositionUi(index = 3, count = 5), cluster.leaf.threadPosition)
    }

    @Test
    fun `a row written before positions were stored reads as a post without one`() {
        val result = rehydrate(item("single", "at://p1", listOf("at://p1")), listOf(storedPost("at://p1")))

        assertNull(assertInstanceOf(FeedItemUi.Single::class.java, result).post.threadPosition)
    }

    @Test
    fun `an out-of-range stored position reads as no position`() {
        val (entity, members) = item("single", "at://p1", listOf("at://p1"))
        val bad = members.map { it.copy(opThreadIndex = 7, opThreadCount = 5) }

        val result = rehydrate(entity to bad, listOf(storedPost("at://p1")))

        assertNull(assertInstanceOf(FeedItemUi.Single::class.java, result).post.threadPosition)
    }
}
