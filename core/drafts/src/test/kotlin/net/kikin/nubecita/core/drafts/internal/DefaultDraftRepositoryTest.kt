package net.kikin.nubecita.core.drafts.internal

import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedCaption
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedImage
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedLocalRef
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedVideo
import io.github.kikin81.atproto.app.bsky.draft.DraftPost
import io.github.kikin81.atproto.app.bsky.draft.DraftView
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Language
import io.github.kikin81.atproto.runtime.Tid
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.posting.PostAudience
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException

internal class DefaultDraftRepositoryTest {
    private val remote = FakeDraftRemote()

    @Test
    fun `getDrafts maps a page and asks for 100`() =
        runTest {
            remote.seed("d1", "one")
            remote.seed("d2", "two")
            remote.pageSize = 1

            val page = repo().getDrafts(cursor = null).getOrThrow()

            assertEquals(listOf("list(null,100)"), remote.calls)
            assertEquals(listOf("d1"), page.drafts.map { it.id })
            assertEquals("one", page.drafts.single().previewText)
            assertEquals("1", page.cursor)
        }

    @Test
    fun `getDrafts passes the cursor on`() =
        runTest {
            remote.seed("d1", "one")
            remote.seed("d2", "two")
            remote.pageSize = 1

            val page = repo().getDrafts(cursor = "1").getOrThrow()

            assertEquals(listOf("list(1,100)"), remote.calls)
            assertEquals(listOf("d2"), page.drafts.map { it.id })
            assertEquals(null, page.cursor)
        }

    @Test
    fun `a first save creates and returns the new id`() =
        runTest {
            val id = repo().save(content("hello")).getOrThrow()

            assertEquals(listOf("create"), remote.calls)
            assertEquals(
                remote.drafts
                    .single()
                    .id.raw,
                id,
            )
            assertEquals(
                DEVICE.id,
                remote.drafts
                    .single()
                    .draft.deviceId,
            )
            assertEquals(
                DEVICE.name,
                remote.drafts
                    .single()
                    .draft.deviceName,
            )
            assertEquals(
                "hello",
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .text,
            )
        }

    @Test
    fun `save over 1000 graphemes fails with TooLong and calls nothing`() =
        runTest {
            val result = repo().save(content("a".repeat(1001)))

            assertEquals(DraftError.TooLong, result.exceptionOrNull())
            assertEquals(emptyList<String>(), remote.calls)
        }

    @Test
    fun `exactly 1000 graphemes is saved`() =
        runTest {
            assertTrue(repo().save(content("a".repeat(1000))).isSuccess)
        }

    @Test
    fun `DraftLimitReached becomes LimitReached`() =
        runTest {
            remote.failNext = XrpcError("DraftLimitReached", "too many", 400)

            assertEquals(DraftError.LimitReached, repo().save(content("x")).exceptionOrNull())
        }

    @Test
    fun `any other failure becomes Failed`() =
        runTest {
            val boom = IOException("offline")
            remote.failNext = boom

            assertEquals(DraftError.Failed(boom), repo().save(content("x")).exceptionOrNull())
            remote.failNext = boom
            assertEquals(DraftError.Failed(boom), repo().getDrafts().exceptionOrNull())
            remote.failNext = boom
            assertEquals(DraftError.Failed(boom), repo().delete("d1").exceptionOrNull())
        }

    @Test
    fun `an update starts from the listed copy`() =
        runTest {
            val captions = listOf(DraftEmbedCaption(content = "WEBVTT", lang = Language("en")))
            remote.seed(
                "d1",
                Draft(
                    deviceId = "dev-other",
                    deviceName = "Google Pixel 8",
                    posts =
                        listOf(
                            DraftPost(
                                text = "old",
                                embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("x.jpg"))),
                                embedVideos = listOf(DraftEmbedVideo(captions = captions, localRef = DraftEmbedLocalRef("v.mp4"))),
                            ),
                        ),
                ),
            )
            val repo = repo()
            repo.getDrafts().getOrThrow()

            repo.save(content("new"), draftId = "d1").getOrThrow()

            val sent = remote.updated.single().second
            assertEquals("new", sent.posts.single().text)
            assertEquals(
                captions,
                sent.posts
                    .single()
                    .embedVideos
                    ?.single()
                    ?.captions,
            )
            assertEquals(
                "x.jpg",
                sent.posts
                    .single()
                    .embedImages
                    ?.single()
                    ?.localRef
                    ?.path,
            )
            assertEquals("dev-other", sent.deviceId)
            assertEquals("Google Pixel 8", sent.deviceName)
        }

    @Test
    fun `dropOtherDeviceMedia reaches the update`() =
        runTest {
            remote.seed(
                "d1",
                Draft(
                    deviceId = "dev-other",
                    posts = listOf(DraftPost(text = "old", embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("x.jpg"))))),
                ),
            )
            val repo = repo()
            repo.getDrafts().getOrThrow()

            repo.save(content("new"), draftId = "d1", dropOtherDeviceMedia = true).getOrThrow()

            assertEquals(
                null,
                remote.updated
                    .single()
                    .second.posts
                    .single()
                    .embedImages,
            )
        }

    @Test
    fun `an update confirms and returns the same id`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.calls.clear()

            val id = repo.save(content("new"), draftId = "d1").getOrThrow()

            assertEquals("d1", id)
            assertEquals(listOf("update(d1)", "list(null,100)"), remote.calls)
            assertEquals(
                "new",
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .text,
            )
        }

    @Test
    fun `save creates a new draft when the updated id is gone`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            // Another app deletes (or posts) the draft; the server will now
            // swallow the update and still answer success.
            remote.drafts.clear()
            remote.calls.clear()

            val id = repo.save(content("still here"), draftId = "d1").getOrThrow()

            assertEquals(listOf("update(d1)", "list(null,100)", "create"), remote.calls)
            assertNotEquals("d1", id)
            assertEquals(
                id,
                remote.drafts
                    .single()
                    .id.raw,
            )
            assertEquals(
                "still here",
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .text,
            )
        }

    @Test
    fun `a save after the fallback create updates the new draft`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.drafts.clear()
            val newId = repo.save(content("v2"), draftId = "d1").getOrThrow()
            remote.calls.clear()

            val again = repo.save(content("v3"), draftId = newId).getOrThrow()

            assertEquals(newId, again)
            assertEquals(listOf("update($newId)", "list(null,100)"), remote.calls)
        }

    @Test
    fun `confirmation pages until it finds the id`() =
        runTest {
            remote.seed("d0", "first page")
            remote.seed("d1", "second page")
            remote.pageSize = 1
            val repo = repo()
            repo.getDrafts(cursor = "1").getOrThrow()
            remote.calls.clear()

            val id = repo.save(content("new"), draftId = "d1").getOrThrow()

            assertEquals("d1", id)
            assertEquals(listOf("update(d1)", "list(null,100)", "list(1,100)"), remote.calls)
        }

    @Test
    fun `an id that was never listed is looked up first`() =
        runTest {
            remote.seed("d1", "old")

            val id = repo().save(content("new"), draftId = "d1").getOrThrow()

            assertEquals("d1", id)
            assertEquals(listOf("list(null,100)", "update(d1)", "list(null,100)"), remote.calls)
        }

    @Test
    fun `an id that was never listed and is not found is created`() =
        runTest {
            val id = repo().save(content("new"), draftId = "ghost").getOrThrow()

            assertEquals(listOf("list(null,100)", "create"), remote.calls)
            assertNotEquals("ghost", id)
        }

    @Test
    fun `a failed confirmation fails the save`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            val boom = IOException("dropped")
            remote.failOn = "list" to boom

            val result = repo.save(content("new"), draftId = "d1")

            assertEquals(DraftError.Failed(boom), result.exceptionOrNull())
        }

    @Test
    fun `delete calls the remote and forgets the draft`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.calls.clear()

            repo.delete("d1").getOrThrow()
            remote.seed("d1", "recreated elsewhere")
            repo.save(content("new"), draftId = "d1").getOrThrow()

            // The second list is the lookup: the repository no longer trusts
            // what it had cached for the deleted id.
            assertEquals(listOf("delete(d1)", "list(null,100)", "update(d1)", "list(null,100)"), remote.calls)
        }

    @Test
    fun `cancellation is rethrown`() =
        runTest {
            remote.failNext = CancellationException("cancelled")

            assertThrows<CancellationException> { repo().save(content("x")) }
        }

    private fun TestScope.repo() =
        DefaultDraftRepository(
            remote = remote,
            deviceIdentity =
                object : DraftDeviceIdentity {
                    override suspend fun get() = DEVICE
                },
            dispatcher = StandardTestDispatcher(testScheduler),
        )

    private fun content(text: String) = DraftContent(text = text, langs = null, audience = PostAudience.DEFAULT, quote = null, linkUri = null)

    private companion object {
        val DEVICE = DeviceIdentity(id = "dev-ours", name = "Test Device")
    }
}

/** An in-memory server: newest first, pages of [pageSize], and it swallows updates to ids it doesn't have. */
internal class FakeDraftRemote : DraftRemote {
    val drafts = mutableListOf<DraftView>()
    val calls = mutableListOf<String>()
    val updated = mutableListOf<Pair<String, Draft>>()
    var pageSize = 100

    /** Thrown by the next call, whatever it is. */
    var failNext: Throwable? = null

    /** Thrown by every call whose name is the first value. */
    var failOn: Pair<String, Throwable>? = null
    private var created = 0

    fun seed(
        id: String,
        text: String,
    ) = seed(id, Draft(posts = listOf(DraftPost(text = text))))

    fun seed(
        id: String,
        draft: Draft,
    ) {
        drafts += view(id, draft)
    }

    override suspend fun list(
        cursor: String?,
        limit: Int,
    ): DraftRemotePage {
        calls += "list($cursor,$limit)"
        maybeFail("list")
        val from = cursor?.toInt() ?: 0
        val to = minOf(from + pageSize, drafts.size)
        return DraftRemotePage(drafts = drafts.subList(from, to).toList(), cursor = to.takeIf { it < drafts.size }?.toString())
    }

    override suspend fun create(draft: Draft): String {
        calls += "create"
        maybeFail("create")
        val id = "new-${++created}"
        drafts.add(0, view(id, draft))
        return id
    }

    override suspend fun update(
        id: String,
        draft: Draft,
    ) {
        calls += "update($id)"
        maybeFail("update")
        updated += id to draft
        val index = drafts.indexOfFirst { it.id.raw == id }
        if (index >= 0) drafts[index] = view(id, draft)
    }

    override suspend fun delete(id: String) {
        calls += "delete($id)"
        maybeFail("delete")
        drafts.removeAll { it.id.raw == id }
    }

    private fun maybeFail(call: String) {
        failNext?.let {
            failNext = null
            throw it
        }
        failOn?.takeIf { it.first == call }?.let { throw it.second }
    }

    private fun view(
        id: String,
        draft: Draft,
    ) = DraftView(createdAt = Datetime(NOW), draft = draft, id = Tid(id), updatedAt = Datetime(NOW))

    private companion object {
        const val NOW = "2026-11-29T12:00:00Z"
    }
}
