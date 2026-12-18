package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.app.bsky.actor.ProfileViewBasic
import io.github.kikin81.atproto.app.bsky.feed.BlockedAuthor
import io.github.kikin81.atproto.app.bsky.feed.BlockedPost
import io.github.kikin81.atproto.app.bsky.feed.NotFoundPost
import io.github.kikin81.atproto.app.bsky.feed.PostView
import io.github.kikin81.atproto.app.bsky.feed.ThreadViewPost
import io.github.kikin81.atproto.app.bsky.feed.ThreadViewPostParentUnion
import io.github.kikin81.atproto.app.bsky.feed.ThreadViewPostRepliesUnion
import io.github.kikin81.atproto.com.atproto.label.Label
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Handle
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.kikin.nubecita.core.database.model.ThreadSnapshotKind
import net.kikin.nubecita.core.moderation.ModerationPrefs
import net.kikin.nubecita.data.models.ThreadItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class PostThreadMapperTest {
    @Test
    fun `top-level threadViewPost with no parent and no replies yields single Focus`() {
        val thread = threadViewPost(uri = "at://focus", text = "focus body")

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(1, items.size)
        val focus = items.single()
        assertTrue(focus is ThreadItem.Focus)
        assertEquals("at://focus", (focus as ThreadItem.Focus).post.id)
    }

    @Test
    fun `single-level parent renders as Ancestor before Focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent = threadViewPost(uri = "at://parent", text = "parent"),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(2, items.size)
        val ancestor = items[0] as ThreadItem.Ancestor
        val focus = items[1] as ThreadItem.Focus
        assertEquals("at://parent", ancestor.post.id)
        assertEquals("at://focus", focus.post.id)
    }

    @Test
    fun `multi-level parent chain emits Ancestors root-most first`() {
        val grandparent = threadViewPost(uri = "at://gp", text = "grandparent")
        val parent =
            threadViewPost(
                uri = "at://p",
                text = "parent",
                parent = grandparent,
            )
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent = parent,
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(3, items.size)
        assertEquals("at://gp", (items[0] as ThreadItem.Ancestor).post.id)
        assertEquals("at://p", (items[1] as ThreadItem.Ancestor).post.id)
        assertEquals("at://focus", (items[2] as ThreadItem.Focus).post.id)
    }

    @Test
    fun `top-level replies emit Reply with depth=1`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                replies =
                    listOf(
                        threadViewPost(uri = "at://r1", text = "r1"),
                        threadViewPost(uri = "at://r2", text = "r2"),
                    ),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(3, items.size)
        assertTrue(items[0] is ThreadItem.Focus)
        val r1 = items[1] as ThreadItem.Reply
        val r2 = items[2] as ThreadItem.Reply
        assertEquals("at://r1", r1.post.id)
        assertEquals(1, r1.depth)
        assertEquals("at://r2", r2.post.id)
        assertEquals(1, r2.depth)
    }

    @Test
    fun `nested replies emit depth-first traversal with incrementing depth`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                replies =
                    listOf(
                        threadViewPost(
                            uri = "at://r1",
                            text = "r1",
                            replies =
                                listOf(
                                    threadViewPost(uri = "at://r1c1", text = "r1c1"),
                                    threadViewPost(uri = "at://r1c2", text = "r1c2"),
                                ),
                        ),
                        threadViewPost(uri = "at://r2", text = "r2"),
                    ),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        // focus, r1 (d=1), r1c1 (d=2), r1c2 (d=2), r2 (d=1)
        assertEquals(5, items.size)
        assertEquals("at://focus", (items[0] as ThreadItem.Focus).post.id)
        (items[1] as ThreadItem.Reply).run {
            assertEquals("at://r1", post.id)
            assertEquals(1, depth)
        }
        (items[2] as ThreadItem.Reply).run {
            assertEquals("at://r1c1", post.id)
            assertEquals(2, depth)
        }
        (items[3] as ThreadItem.Reply).run {
            assertEquals("at://r1c2", post.id)
            assertEquals(2, depth)
        }
        (items[4] as ThreadItem.Reply).run {
            assertEquals("at://r2", post.id)
            assertEquals(1, depth)
        }
    }

    @Test
    fun `blockedPost in parent slot emits Blocked then Focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent = blockedPost(uri = "at://blocked-parent"),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(2, items.size)
        val blocked = items[0] as ThreadItem.Blocked
        assertEquals("at://blocked-parent", blocked.uri)
        assertEquals("did:plc:blocked", blocked.authorDid)
        assertEquals("at://focus", (items[1] as ThreadItem.Focus).post.id)
    }

    @Test
    fun `notFoundPost in parent slot emits NotFound then Focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent = notFoundPost(uri = "at://nf-parent"),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(2, items.size)
        val notFound = items[0] as ThreadItem.NotFound
        assertEquals("at://nf-parent", notFound.uri)
        assertEquals("at://focus", (items[1] as ThreadItem.Focus).post.id)
    }

    @Test
    fun `blockedPost in replies slot emits Blocked after Focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                replies = listOf(blockedPost(uri = "at://blocked-reply")),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(2, items.size)
        assertTrue(items[0] is ThreadItem.Focus)
        val blocked = items[1] as ThreadItem.Blocked
        assertEquals("at://blocked-reply", blocked.uri)
        assertEquals("did:plc:blocked", blocked.authorDid)
    }

    @Test
    fun `notFoundPost in replies slot emits NotFound after Focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                replies = listOf(notFoundPost(uri = "at://nf-reply")),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(2, items.size)
        assertTrue(items[0] is ThreadItem.Focus)
        val notFound = items[1] as ThreadItem.NotFound
        assertEquals("at://nf-reply", notFound.uri)
    }

    @Test
    fun `top-level blockedPost yields single Blocked item`() {
        val thread = blockedPost(uri = "at://blocked-focus")

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(1, items.size)
        val blocked = items.single() as ThreadItem.Blocked
        assertEquals("at://blocked-focus", blocked.uri)
        assertEquals("did:plc:blocked", blocked.authorDid)
    }

    @Test
    fun `top-level notFoundPost yields single NotFound item`() {
        val thread = notFoundPost(uri = "at://nf-focus")

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(1, items.size)
        val notFound = items.single() as ThreadItem.NotFound
        assertEquals("at://nf-focus", notFound.uri)
    }

    @Test
    fun `focus with malformed record JSON yields empty list`() {
        // PostView record without the required `text` / `createdAt` fields.
        // toPostUiCore returns null; the mapper's ThreadViewPost branch
        // bails out with persistentListOf() — same surface the VM treats
        // as a NotFound thread.
        val thread =
            ThreadViewPost(
                post =
                    postView(
                        uri = "at://focus",
                        record = buildJsonObject { put("\$type", "app.bsky.feed.post") },
                    ),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertTrue(items.isEmpty())
    }

    // ---------- moderation wiring (twmt.4) ----------

    // Post-detail is NOT a list surface: applyModeration runs with
    // dropFiltered=false, so even a HARD-filtered (porn + adult-off) post must
    // stay in the thread — dropping it would tear a hole in the reply chain.

    @Test
    fun `a hard-filtered focus stays in the thread and is not dropped`() {
        val thread =
            threadViewPost(
                uri = "at://did:plc:test/app.bsky.feed.post/focus",
                text = "labeled focus",
                labels = labels("porn"),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        assertEquals(1, items.size)
        assertTrue(items.single() is ThreadItem.Focus, "the focus must survive moderation in post-detail")
    }

    @Test
    fun `a hard-filtered reply stays in the thread and is not dropped`() {
        val thread =
            threadViewPost(
                uri = "at://did:plc:test/app.bsky.feed.post/focus",
                text = "clean focus",
                replies =
                    listOf(
                        threadViewPost(
                            uri = "at://did:plc:test/app.bsky.feed.post/reply",
                            text = "labeled reply",
                            labels = labels("porn"),
                        ),
                    ),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null)

        // Focus + the labeled reply both present — the reply is covered, not cut.
        assertEquals(2, items.size)
        assertTrue(items[0] is ThreadItem.Focus)
        assertTrue(items[1] is ThreadItem.Reply, "a hard-filtered reply must stay in the thread")
    }

    @Test
    fun `raw entries carry kind, uri and depth in thread order`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent = threadViewPost(uri = "at://parent", text = "parent"),
                replies =
                    listOf(
                        threadViewPost(
                            uri = "at://r1",
                            text = "r1",
                            replies = listOf(threadViewPost(uri = "at://r1c1", text = "r1c1")),
                        ),
                        notFoundPost(uri = "at://gone"),
                    ),
            )

        val raw = thread.toRawThreadEntries()

        assertEquals(
            listOf(
                Triple(ThreadSnapshotKind.ANCESTOR, "at://parent", 0),
                Triple(ThreadSnapshotKind.FOCUS, "at://focus", 0),
                Triple(ThreadSnapshotKind.REPLY, "at://r1", 1),
                Triple(ThreadSnapshotKind.REPLY, "at://r1c1", 2),
                Triple(ThreadSnapshotKind.NOT_FOUND, "at://gone", 1),
            ),
            raw.map { Triple(it.kind, it.uri, it.depth) },
        )
    }

    @Test
    fun `raw entries keep the wire post and its labels, so moderation can be re-applied later`() {
        val thread = threadViewPost(uri = "at://focus", text = "focus", labels = labels("nudity"))

        val focus = thread.toRawThreadEntries().single()

        assertEquals(
            "nudity",
            focus.post
                ?.labels
                ?.single()
                ?.`val`,
        )
    }

    @Test
    fun `raw blocked entry carries the blocked author`() {
        val raw = blockedPost(uri = "at://blocked").toRawThreadEntries().single()

        assertEquals(ThreadSnapshotKind.BLOCKED, raw.kind)
        assertEquals("did:plc:blocked", raw.authorDid)
        assertEquals(null, raw.post)
    }

    // ---------- accounts that ask for signed-in viewers ----------

    @Test
    fun `a guest opening a signed-in-only author's post gets the signed-in-only result alone`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                authorLabels = signedInOnly,
                parent = threadViewPost(uri = "at://parent", text = "parent"),
                replies = listOf(threadViewPost(uri = "at://reply", text = "reply")),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null, viewerIsGuest = true)

        assertEquals(listOf(ThreadItem.SignedInOnly(uri = "at://focus")), items)
    }

    @Test
    fun `a signed-in reader opening the same post gets the thread`() {
        val thread = threadViewPost(uri = "at://focus", text = "focus", authorLabels = signedInOnly)

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = "did:plc:reader", viewerIsGuest = false)

        assertEquals("at://focus", (items.single() as ThreadItem.Focus).post.id)
    }

    /** A cold start before the session has loaded: no viewer DID, not a guest. */
    @Test
    fun `a missing viewer did alone withholds nothing from the thread`() {
        val thread = threadViewPost(uri = "at://focus", text = "focus", authorLabels = signedInOnly)

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null, viewerIsGuest = false)

        assertTrue(items.single() is ThreadItem.Focus)
    }

    /** The label is an account label; on the post's own list it is not the author's request. */
    @Test
    fun `the label on the focused post rather than its author does not withhold it`() {
        val thread = threadViewPost(uri = "at://focus", text = "focus", labels = signedInOnly)

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null, viewerIsGuest = true)

        assertTrue(items.single() is ThreadItem.Focus)
    }

    @Test
    fun `a guest does not see a signed-in-only author's post above the focus`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                parent =
                    threadViewPost(
                        uri = "at://parent",
                        text = "parent",
                        authorLabels = signedInOnly,
                        parent = threadViewPost(uri = "at://root", text = "root"),
                    ),
            )

        val items = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null, viewerIsGuest = true)

        assertEquals(listOf("ancestor:at://root", "focus:at://focus"), items.map { it.key })
    }

    @Test
    fun `a guest does not see a signed-in-only author's reply or the replies under it`() {
        val thread =
            threadViewPost(
                uri = "at://focus",
                text = "focus",
                replies =
                    listOf(
                        threadViewPost(
                            uri = "at://hidden",
                            text = "hidden",
                            authorLabels = signedInOnly,
                            replies = listOf(threadViewPost(uri = "at://under-hidden", text = "under")),
                        ),
                        threadViewPost(uri = "at://shown", text = "shown"),
                    ),
            )

        val guest = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = null, viewerIsGuest = true)
        val signedIn = thread.toThreadItems(ModerationPrefs.DEFAULT, viewerDid = "did:plc:reader", viewerIsGuest = false)

        assertEquals(listOf("focus:at://focus", "reply:at://shown"), guest.map { it.key })
        assertEquals(
            listOf("focus:at://focus", "reply:at://hidden", "reply:at://under-hidden", "reply:at://shown"),
            signedIn.map { it.key },
        )
    }

    // ---------- fixture helpers ----------

    private val signedInOnly: List<Label> get() = labels("!no-unauthenticated")

    private fun threadViewPost(
        uri: String,
        text: String,
        parent: ThreadViewPostParentUnion? = null,
        replies: List<ThreadViewPostRepliesUnion>? = null,
        labels: List<Label>? = null,
        authorLabels: List<Label>? = null,
    ): ThreadViewPost =
        ThreadViewPost(
            parent = parent,
            post = postView(uri = uri, record = postRecord(text = text), labels = labels, authorLabels = authorLabels),
            replies = replies,
        )

    private fun postView(
        uri: String,
        record: JsonObject,
        labels: List<Label>? = null,
        authorLabels: List<Label>? = null,
    ): PostView =
        PostView(
            author =
                ProfileViewBasic(
                    did = Did("did:plc:test"),
                    handle = Handle("test.bsky.social"),
                    displayName = "Test User",
                    labels = authorLabels,
                ),
            cid = Cid("bafyreitestcidvalue"),
            indexedAt = Datetime("2026-04-25T12:00:00Z"),
            record = record,
            uri = AtUri(uri),
            labels = labels,
        )

    private fun labels(value: String): List<Label> =
        Json.decodeFromString(
            ListSerializer(Label.serializer()),
            """[{"src":"did:plc:labeler","uri":"at://did:plc:test/app.bsky.feed.post/x","val":"$value","cts":"2026-04-25T12:00:00Z"}]""",
        )

    private fun postRecord(
        text: String,
        createdAt: String = "2026-04-25T12:00:00Z",
    ): JsonObject =
        buildJsonObject {
            put("\$type", "app.bsky.feed.post")
            put("text", text)
            put("createdAt", createdAt)
        }

    private fun blockedPost(uri: String): BlockedPost =
        BlockedPost(
            author = BlockedAuthor(did = Did("did:plc:blocked")),
            blocked = true,
            uri = AtUri(uri),
        )

    private fun notFoundPost(uri: String): NotFoundPost =
        NotFoundPost(
            notFound = true,
            uri = AtUri(uri),
        )
}
