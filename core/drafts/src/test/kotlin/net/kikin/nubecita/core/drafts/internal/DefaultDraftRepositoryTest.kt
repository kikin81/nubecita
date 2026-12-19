package net.kikin.nubecita.core.drafts.internal

import android.net.Uri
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
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.PostAudience
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal class DefaultDraftRepositoryTest {
    private val remote = FakeDraftRemote()
    private val images = FakeDraftImageStore()
    private val session = MutableStateFlow<SessionState>(SessionState.SignedIn(handle = "me.test", did = DID))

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
    fun `an empty page ends the list even when it carries a cursor`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.cursorAtEnd = true
            val repo = repo()

            val first = repo.getDrafts(cursor = null).getOrThrow()
            // One draft and a cursor: nothing says yet that this was the last page.
            assertEquals("1", first.cursor)

            val second = repo.getDrafts(first.cursor).getOrThrow()

            assertEquals(emptyList<String>(), second.drafts.map { it.id })
            assertEquals(null, second.cursor)
            // The end of the list is the end of the listing too, so the sweep runs.
            assertEquals(listOf("sweep[a.jpg]"), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a cursor that does not advance ends the list`() =
        runTest {
            remote.seed("d1", "one")
            remote.stuckCursor = "same"
            val repo = repo()

            val first = repo.getDrafts(cursor = null).getOrThrow()
            assertEquals("same", first.cursor)

            val second = repo.getDrafts(first.cursor).getOrThrow()

            assertEquals(null, second.cursor)
        }

    @Test
    fun `a repeated page stops the paging but is no proof the listing is whole`() =
        runTest {
            // The server answers every request with the same page and the same
            // cursor. There may be drafts it never showed, so nothing may be
            // swept on the strength of it.
            remote.seed("d1", ourDraft("a.jpg"))
            remote.stuckCursor = "same"
            val repo = repo()

            val first = repo.getDrafts(cursor = null).getOrThrow()
            val second = repo.getDrafts(first.cursor).getOrThrow()

            assertEquals(null, second.cursor)
            assertEquals(emptyList<String>(), images.calls.filter { it.startsWith("sweep") })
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

    // ---- threads -----------------------------------------------------------

    @Test
    fun `save fails with ChangedElsewhere when the base has a different post count than opened, and sends nothing`() =
        runTest {
            remote.seed("d1", twoPostDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.calls.clear()
            images.calls.clear()

            val result = repo.save(content("edited", attachment()), draftId = "d1", openedPostCount = 1)

            assertEquals(DraftError.ChangedElsewhere, result.exceptionOrNull())
            assertEquals(emptyList<String>(), remote.calls.toList())
            assertEquals(emptyList<String>(), images.calls.toList())
        }

    @Test
    fun `save with a matching count updates`() =
        runTest {
            remote.seed("d1", twoPostDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()

            val id =
                repo
                    .save(
                        thread(DraftPostContent(text = "one!", origin = 0), DraftPostContent(text = "two!", origin = 1)),
                        draftId = "d1",
                        openedPostCount = 2,
                    ).getOrThrow()

            assertEquals("d1", id)
            assertEquals(
                listOf("one!", "two!"),
                remote.updated
                    .single()
                    .second.posts
                    .map { it.text },
            )
        }

    @Test
    fun `TooLong is checked on every post`() =
        runTest {
            val result = repo().save(thread(DraftPostContent(text = "fine"), DraftPostContent(text = "a".repeat(1001))))

            assertEquals(DraftError.TooLong, result.exceptionOrNull())
            assertEquals(emptyList<String>(), remote.calls)
        }

    @Test
    fun `a new thread draft is created with every post's images written`() =
        runTest {
            repo()
                .save(
                    thread(
                        DraftPostContent(text = "one", attachments = persistentListOf(attachment("a"))),
                        DraftPostContent(text = "two"),
                        DraftPostContent(text = "three", attachments = persistentListOf(attachment("b"), attachment("c"))),
                    ),
                ).getOrThrow()

            assertEquals(listOf("write(1)", "write(2)", "write(3)", "create"), log())
            val posts =
                remote.drafts
                    .single()
                    .draft.posts
            assertEquals(listOf(listOf("img-1.jpg"), null, listOf("img-2.jpg", "img-3.jpg")), posts.map { post -> post.embedImages?.map { it.localRef.path } })
        }

    @Test
    fun `images dropped from any post are deleted after an update`() =
        runTest {
            val kept = attachment()
            images.adopt(kept.uri, "a.jpg")
            images.adopt(mockk(), "b.jpg")
            remote.seed("d1", twoPostDraft(first = "a.jpg", second = "b.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            images.calls.clear()

            repo
                .save(
                    thread(
                        DraftPostContent(text = "one", attachments = persistentListOf(kept), origin = 0),
                        DraftPostContent(text = "two", origin = 1),
                    ),
                    draftId = "d1",
                    openedPostCount = 2,
                ).getOrThrow()

            assertEquals(listOf("delete[b.jpg]"), images.calls)
            assertEquals(setOf("a.jpg"), images.stored)
        }

    // ---- images ------------------------------------------------------------

    @Test
    fun `a create writes images before the server call`() =
        runTest {
            val first = attachment(alt = "a cat")
            val second = attachment()

            repo().save(content("pics", first, second)).getOrThrow()

            assertEquals(listOf("write(1)", "write(2)", "create"), log())
            val refs =
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .embedImages
            assertEquals(listOf("img-1.jpg", "img-2.jpg"), refs?.map { it.localRef.path })
            assertEquals(listOf("a cat", null), refs?.map { it.alt })
            assertEquals(
                DEVICE.id,
                remote.drafts
                    .single()
                    .draft.deviceId,
            )
        }

    @Test
    fun `an unreadable image fails the save and leaves no files`() =
        runTest {
            images.unreadable = 2

            val result = repo().save(content("pics", attachment(), attachment(), attachment()))

            assertTrue(result.exceptionOrNull() is DraftError.Failed)
            assertEquals(listOf("write(1)", "write(2)", "delete[img-1.jpg]"), log())
            assertEquals(emptySet<String>(), images.stored)
            assertTrue(remote.drafts.isEmpty())
        }

    @Test
    fun `a create the server rejected deletes the files it wrote`() =
        runTest {
            remote.failOn = "create" to XrpcError("InvalidRequest", "bad draft", 400)

            val result = repo().save(content("pics", attachment(), attachment()))

            assertTrue(result.isFailure)
            assertEquals(emptySet<String>(), images.stored)
        }

    @Test
    fun `a create that never reached the server deletes the files it wrote`() =
        runTest {
            remote.failOn = "create" to UnknownHostException("bsky.social")

            val result = repo().save(content("pics", attachment()))

            assertTrue(result.isFailure)
            assertEquals(emptySet<String>(), images.stored)
        }

    @Test
    fun `a create that may have landed keeps the files`() =
        runTest {
            // A timeout after the request went out: the server may have created
            // the draft, and that draft names these files.
            remote.failOn = "create" to SocketTimeoutException("read timed out")

            val result = repo().save(content("pics", attachment(), attachment()))

            assertTrue(result.isFailure)
            assertEquals(setOf("img-1.jpg", "img-2.jpg"), images.stored)
        }

    @Test
    fun `an update that may have landed keeps the files`() =
        runTest {
            remote.seed("d1", ourDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.failOn = "update" to SocketTimeoutException("read timed out")

            val result = repo.save(content("pics", attachment()), draftId = "d1")

            assertTrue(result.isFailure)
            assertEquals(setOf("img-1.jpg"), images.stored)
        }

    @Test
    fun `a cancelled save keeps the files`() =
        runTest {
            remote.failOn = "create" to CancellationException("composer closed")

            assertThrows<CancellationException> { repo().save(content("pics", attachment())) }

            // The request may already be on the wire; the sweep takes the files if it wasn't.
            assertEquals(setOf("img-1.jpg"), images.stored)
        }

    @Test
    fun `an image the updated draft already names is referenced, not copied`() =
        runTest {
            val stored = attachment()
            images.adopt(stored.uri, "kept.jpg")
            remote.seed("d1", ourDraft("kept.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            events.clear()
            val fresh = attachment()

            repo.save(content("pics", stored, fresh), draftId = "d1").getOrThrow()

            assertEquals(listOf("write(1)", "update(d1)"), log().take(2))
            assertEquals(
                listOf("kept.jpg", "img-1.jpg"),
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .embedImages
                    ?.map { it.localRef.path },
            )
        }

    @Test
    fun `a new draft copies an image another draft owns`() =
        runTest {
            val theirs = attachment()
            images.adopt(theirs.uri, "theirs.jpg")

            repo().save(content("pics", theirs)).getOrThrow()

            assertEquals(listOf("write(1)", "create"), log())
            assertEquals(
                listOf("img-1.jpg"),
                remote.drafts
                    .single()
                    .draft.posts
                    .single()
                    .embedImages
                    ?.map { it.localRef.path },
            )
        }

    @Test
    fun `a failed update deletes only the files this save wrote`() =
        runTest {
            val kept = attachment()
            images.adopt(kept.uri, "kept.jpg")
            remote.seed("d1", ourDraft("kept.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.failOn = "update" to XrpcError("InvalidRequest", "bad draft", 400)

            val result = repo.save(content("pics", kept, attachment()), draftId = "d1")

            assertTrue(result.isFailure)
            assertEquals(setOf("kept.jpg"), images.stored)
        }

    @Test
    fun `images written for an update survive a failed confirmation`() =
        runTest {
            remote.seed("d1", ourDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()
            images.calls.clear()
            // The update lands; the list request that would confirm it doesn't.
            remote.failOn = "list" to IOException("dropped")

            val result = repo.save(content("pics", attachment()), draftId = "d1")

            assertTrue(result.isFailure)
            // The server's draft now references the new file: deleting it would
            // turn a failed confirmation into a lost image.
            assertEquals(setOf("img-1.jpg"), images.stored)
            assertEquals(listOf("write(1)"), images.calls)
        }

    @Test
    fun `a successful update deletes files the draft no longer references`() =
        runTest {
            val a = attachment()
            images.adopt(a.uri, "a.jpg")
            images.adopt(mockk(), "b.jpg")
            remote.seed("d1", ourDraft("a.jpg", "b.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            images.calls.clear()

            repo.save(content("pics", a), draftId = "d1").getOrThrow()

            assertEquals(listOf("delete[b.jpg]"), images.calls)
            assertEquals(setOf("a.jpg"), images.stored)
        }

    @Test
    fun `a fallback create keeps the files`() =
        runTest {
            remote.seed("d1", ourDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.drafts.clear()
            images.calls.clear()

            val id = repo.save(content("pics", attachment()), draftId = "d1").getOrThrow()

            assertEquals(listOf("write(1)"), images.calls)
            assertEquals(
                listOf("img-1.jpg"),
                remote.drafts
                    .single { it.id.raw == id }
                    .draft.posts
                    .single()
                    .embedImages
                    ?.map { it.localRef.path },
            )
        }

    @Test
    fun `a failed fallback create deletes the files this save wrote`() =
        runTest {
            remote.seed("d1", ourDraft())
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.drafts.clear()
            remote.failOn = "create" to XrpcError("DraftLimitReached", "too many", 400)

            val result = repo.save(content("pics", attachment()), draftId = "d1")

            assertTrue(result.isFailure)
            assertEquals(emptySet<String>(), images.stored)
        }

    @Test
    fun `images are not written for a draft that keeps another device's media`() =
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
            images.calls.clear()

            repo.save(content("new", attachment()), draftId = "d1").getOrThrow()

            assertEquals(emptyList<String>(), images.calls)
        }

    @Test
    fun `delete removes the draft's images`() =
        runTest {
            images.adopt(mockk(), "a.jpg")
            images.adopt(mockk(), "b.jpg")
            remote.seed("d1", ourDraft("a.jpg", "b.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            events.clear()

            repo.delete("d1").getOrThrow()

            assertEquals(listOf("delete(d1)", "delete[a.jpg, b.jpg]"), log())
            assertEquals(emptySet<String>(), images.stored)
        }

    @Test
    fun `a failed delete keeps the draft's images`() =
        runTest {
            images.adopt(mockk(), "a.jpg")
            remote.seed("d1", ourDraft("a.jpg"))
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.failOn = "delete" to IOException("offline")

            assertTrue(repo.delete("d1").isFailure)
            assertEquals(setOf("a.jpg"), images.stored)
        }

    @Test
    fun `delete of a draft with another device's images touches no files`() =
        runTest {
            remote.seed(
                "d1",
                Draft(deviceId = "dev-other", posts = listOf(DraftPost(text = "t", embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("a.jpg")))))),
            )
            images.adopt(mockk(), "a.jpg")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            images.calls.clear()

            repo.delete("d1").getOrThrow()

            assertEquals(emptyList<String>(), images.calls)
        }

    @Test
    fun `a listed draft's images resolve through the store`() =
        runTest {
            val here = mockk<Uri>()
            images.adopt(here, "a.jpg")
            remote.seed("d1", ourDraft("a.jpg", "gone.jpg"))

            val draft =
                repo()
                    .getDrafts()
                    .getOrThrow()
                    .drafts
                    .single()

            assertEquals(
                listOf(here),
                draft.content
                    ?.posts
                    ?.single()
                    ?.attachments
                    ?.map { it.uri },
            )
            assertEquals(DraftMedia.OnThisDevice(imageCount = 1, missingCount = 1), draft.media)
        }

    // ---- the orphan sweep ----------------------------------------------------

    @Test
    fun `listing to the end sweeps with every referenced name`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.seed("d2", ourDraft("b.jpg", "c.jpg"))
            remote.pageSize = 1
            val repo = repo()

            val first = repo.getDrafts().getOrThrow()
            assertEquals(emptyList<String>(), images.calls.filter { it.startsWith("sweep") })

            repo.getDrafts(first.cursor).getOrThrow()

            assertEquals(listOf("sweep[a.jpg, b.jpg, c.jpg]"), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a one-page listing sweeps straight away`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))

            repo().getDrafts().getOrThrow()

            assertEquals(listOf("sweep[a.jpg]"), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a partial listing does not sweep`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.seed("d2", ourDraft("b.jpg"))
            remote.pageSize = 1

            repo().getDrafts().getOrThrow()

            assertEquals(emptyList<String>(), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a listing that does not start at the beginning does not sweep`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.seed("d2", ourDraft("b.jpg"))
            remote.pageSize = 1

            repo().getDrafts(cursor = "1").getOrThrow()

            assertEquals(emptyList<String>(), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a listing that spans an account change does not sweep`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.seed("d2", ourDraft("b.jpg"))
            remote.pageSize = 1
            val repo = repo()
            val first = repo.getDrafts().getOrThrow()

            session.value = SessionState.SignedIn(handle = "other.test", did = "did:plc:other")
            repo.getDrafts(first.cursor).getOrThrow()

            assertEquals(emptyList<String>(), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `other devices' refs are not counted as ours`() =
        runTest {
            remote.seed("d1", ourDraft("a.jpg"))
            remote.seed(
                "d2",
                Draft(deviceId = "dev-other", posts = listOf(DraftPost(text = "t", embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("b.jpg")))))),
            )

            repo().getDrafts().getOrThrow()

            assertEquals(listOf("sweep[a.jpg]"), images.calls.filter { it.startsWith("sweep") })
        }

    @Test
    fun `a blocked draft's images still count as referenced`() =
        runTest {
            remote.seed(
                "thread",
                Draft(
                    deviceId = DEVICE.id,
                    posts =
                        listOf(
                            DraftPost(text = "one", embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("a.jpg")))),
                            DraftPost(text = "two", embedImages = listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef("b.jpg")))),
                        ),
                ),
            )

            repo().getDrafts().getOrThrow()

            assertEquals(listOf("sweep[a.jpg, b.jpg]"), images.calls.filter { it.startsWith("sweep") })
        }

    // ---- the account ---------------------------------------------------------

    @Test
    fun `no signed-in account fails every call without touching anything`() =
        runTest {
            session.value = SessionState.SignedOut
            val repo = repo()

            assertTrue(repo.save(content("x", attachment())).exceptionOrNull() is DraftError.Failed)
            assertTrue(repo.getDrafts().exceptionOrNull() is DraftError.Failed)
            assertTrue(repo.delete("d1").exceptionOrNull() is DraftError.Failed)
            assertEquals(emptyList<String>(), log())
        }

    @Test
    fun `another account's drafts are forgotten when the account changes`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.calls.clear()

            session.value = SessionState.SignedIn(handle = "other.test", did = "did:plc:other")
            repo.save(content("new"), draftId = "d1").getOrThrow()

            // Looked up again instead of trusting the copy listed under the other account.
            assertEquals("list(null,100)", remote.calls.first())
        }

    @Test
    fun `forget drops what was listed`() =
        runTest {
            remote.seed("d1", "old")
            val repo = repo()
            repo.getDrafts().getOrThrow()
            remote.calls.clear()

            repo.forget()
            repo.save(content("new"), draftId = "d1").getOrThrow()

            assertEquals("list(null,100)", remote.calls.first())
        }

    /** Remote and image-store calls in the order they happened, minus the sweeps. */
    private fun log(): List<String> = events.filterNot { it.startsWith("sweep") }

    private val events = mutableListOf<String>()

    private fun TestScope.repo(): DefaultDraftRepository {
        remote.calls = Recording(remote.calls, events)
        images.calls = Recording(images.calls, events)
        return DefaultDraftRepository(
            remote = remote,
            deviceIdentity =
                object : DraftDeviceIdentity {
                    override suspend fun get() = DEVICE
                },
            imageStore = images,
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state = session

                    override suspend fun refresh() = Unit
                },
            dispatcher = StandardTestDispatcher(testScheduler),
        )
    }

    private fun content(
        text: String,
        vararg attachments: ComposerAttachment,
    ) = DraftContent(
        posts = persistentListOf(DraftPostContent(text = text, attachments = attachments.toList().toImmutableList(), origin = 0)),
        langs = null,
        audience = PostAudience.DEFAULT,
    )

    private fun thread(vararg posts: DraftPostContent) = DraftContent(posts = posts.toList().toImmutableList(), langs = null, audience = PostAudience.DEFAULT)

    private fun twoPostDraft(
        first: String? = null,
        second: String? = null,
    ) = Draft(
        deviceId = DEVICE.id,
        deviceName = DEVICE.name,
        posts =
            listOf(
                DraftPost(text = "one", embedImages = first?.let { listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef(it))) }),
                DraftPost(text = "two", embedImages = second?.let { listOf(DraftEmbedImage(localRef = DraftEmbedLocalRef(it))) }),
            ),
    )

    private fun attachment(alt: String = "") = ComposerAttachment(uri = mockk<Uri>(), mimeType = "image/jpeg", alt = alt)

    /** A one-post draft saved by this device, referencing [names]. */
    private fun ourDraft(vararg names: String) =
        Draft(
            deviceId = DEVICE.id,
            deviceName = DEVICE.name,
            posts =
                listOf(
                    DraftPost(
                        text = "ours",
                        embedImages = names.takeIf { it.isNotEmpty() }?.map { DraftEmbedImage(localRef = DraftEmbedLocalRef(it)) },
                    ),
                ),
        )

    private companion object {
        const val DID = "did:plc:me"
        val DEVICE = DeviceIdentity(id = "dev-ours", name = "Test Device")
    }
}

/** A list that also appends to [shared], so calls on two fakes can be read in one order. */
internal class Recording(
    private val own: MutableList<String>,
    private val shared: MutableList<String>,
) : MutableList<String> by own {
    override fun add(element: String): Boolean {
        shared.add(element)
        return own.add(element)
    }
}

/** An in-memory image store: `img-N.jpg` per write, [unreadable] makes the Nth write fail. */
internal class FakeDraftImageStore : DraftImageStore {
    var calls: MutableList<String> = mutableListOf()
    val stored = mutableSetOf<String>()
    var unreadable = 0
    private val byUri = mutableMapOf<Uri, String>()
    private var writes = 0

    /** Pretend [uri] already is the stored image [name]. */
    fun adopt(
        uri: Uri,
        name: String,
    ) {
        byUri[uri] = name
        stored += name
    }

    override suspend fun write(
        did: String,
        attachment: ComposerAttachment,
    ): String? {
        writes++
        calls.add("write($writes)")
        if (writes == unreadable) return null
        return "img-$writes.jpg".also { stored += it }
    }

    override fun resolve(
        did: String,
        name: String,
    ): Uri? = byUri.entries.firstOrNull { it.value == name && name in stored }?.key

    override fun nameOf(
        did: String,
        uri: Uri,
    ): String? = byUri[uri]?.takeIf { it in stored }

    override suspend fun delete(
        did: String,
        names: Collection<String>,
    ) {
        calls.add("delete${names.sorted()}")
        stored -= names.toSet()
    }

    override suspend fun sweep(
        did: String,
        referenced: Set<String>,
    ) {
        calls.add("sweep${referenced.sorted()}")
    }

    override suspend fun clearAccount(did: String) {
        calls.add("clearAccount($did)")
        stored.clear()
    }
}

/** An in-memory server: newest first, pages of [pageSize], and it swallows updates to ids it doesn't have. */
internal class FakeDraftRemote : DraftRemote {
    val drafts = mutableListOf<DraftView>()
    var calls: MutableList<String> = mutableListOf()
    val updated = mutableListOf<Pair<String, Draft>>()
    var pageSize = 100

    /** Hand back a cursor even when nothing is left, the way the real server does. */
    var cursorAtEnd = false

    /** When set, every page is the whole list with this cursor: a server that ignores the cursor. */
    var stuckCursor: String? = null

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
        stuckCursor?.let { return DraftRemotePage(drafts = drafts.toList(), cursor = it) }
        val from = cursor?.toInt() ?: 0
        val to = minOf(from + pageSize, drafts.size)
        return DraftRemotePage(
            drafts = drafts.subList(from, to).toList(),
            cursor = to.takeIf { cursorAtEnd || it < drafts.size }?.toString(),
        )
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
