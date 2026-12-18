package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.runtime.AtUri
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.database.dao.CachedPostDao
import net.kikin.nubecita.core.database.model.CachedPostEntity
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.EditablePost
import net.kikin.nubecita.core.posting.EditedPostRecord
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.postinteractions.PostEditOverlay
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.ActorProfile
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class DefaultPostEditorTest {
    private val did = "did:plc:me"
    private val postedAt = Instant.parse("2026-12-17T10:00:00Z")
    private var now = postedAt + 1.minutes
    private val clock =
        object : Clock {
            override fun now(): Instant = now
        }
    private val postRepository = mockk<PostRepository>()
    private val postingRepository = mockk<PostingRepository>()
    private val actorProfileRepository = mockk<ActorProfileRepository>()
    private val cache = mockk<PostInteractionsCache>(relaxed = true)
    private val dao = mockk<CachedPostDao>(relaxed = true)
    private val sentPostEdits = mockk<SentPostEdits>(relaxed = true)
    private val editor =
        DefaultPostEditor(
            postRepository = postRepository,
            postingRepository = postingRepository,
            actorProfileRepository = actorProfileRepository,
            sessionStateProvider =
                object : SessionStateProvider {
                    override val state: StateFlow<SessionState> = MutableStateFlow(SessionState.SignedIn(handle = "me.test", did = did))

                    override suspend fun refresh() = Unit
                },
            postInteractionsCache = cache,
            cachedPostDao = dao,
            sentPostEdits = sentPostEdits,
            clock = clock,
        )

    init {
        coEvery { actorProfileRepository.fetchProfile(any()) } returns
            Result.success(ActorProfile(did = did, handle = "me.test", displayName = null, avatarUrl = null, createdAt = postedAt - 30.days))
        coEvery { dao.byUri(any(), any()) } returns null
    }

    @Test
    fun load_ownRecentUneditedPost_opensWithItsTextAndLangs() =
        runTest {
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(post())

            val editable = editor.load(POST_URI).getOrThrow()

            assertEquals(EditablePost(POST_URI, "bafold", "helo", listOf("en"), postedAt, hasEmbed = false), editable)
        }

    @Test
    fun load_refusesEachRuleWithItsReason() =
        runTest {
            suspend fun loadReason(post: PostUi): EditBlockReason? {
                coEvery { postRepository.getPost(POST_URI) } returns Result.success(post)
                return (editor.load(POST_URI).exceptionOrNull() as? ComposerError.EditNotAllowed)?.reason
            }
            assertEquals(EditBlockReason.NotOwnPost, loadReason(post().copy(viewer = ViewerStateUi(isOwnPost = false))))
            assertEquals(EditBlockReason.AlreadyEdited, loadReason(post().copy(editedAt = postedAt + 2.minutes)))
            now = postedAt + 6.minutes
            assertEquals(EditBlockReason.WindowClosed, loadReason(post()))
        }

    @Test
    fun load_accountUnderAWeekOld_isRefused() =
        runTest {
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(post())
            coEvery { actorProfileRepository.fetchProfile(did) } returns
                Result.success(ActorProfile(did = did, handle = "me.test", displayName = null, avatarUrl = null, createdAt = postedAt - 2.days))

            val error = editor.load(POST_URI).exceptionOrNull()

            assertEquals(ComposerError.EditNotAllowed(EditBlockReason.AccountTooNew), error)
        }

    @Test
    fun save_waitsForTheNewVersion_thenShowsItEverywhere() =
        runTest {
            coEvery { postingRepository.editPost(AtUri(POST_URI), "bafold", "hello", listOf("en")) } returns
                Result.success(EditedPostRecord(cid = "bafnew", text = "hello", facets = emptyList(), langs = listOf("en")))
            val editedAt = postedAt + 90.seconds
            // The AppView serves the old version twice before the edit lands.
            coEvery { postRepository.getPost(POST_URI) } returnsMany
                listOf(
                    Result.success(post()),
                    Result.success(post()),
                    Result.success(post().copy(cid = "bafnew", text = "hello", editedAt = editedAt)),
                )

            editor.save(editable(), "hello", listOf("en")).getOrThrow()

            coVerify(exactly = 3) { postRepository.getPost(POST_URI) }
            verify {
                cache.markEdited(
                    POST_URI,
                    PostEditOverlay(cid = "bafnew", text = "hello", facets = persistentListOf(), langs = persistentListOf("en"), editedAt = editedAt),
                )
            }
        }

    /**
     * A post sent from this process shows from the outgoing store until its
     * screen reloads, and the interaction cache never reaches it: the served
     * version has to go there too.
     */
    @Test
    fun save_handsTheServedVersionToTheSentPosts() =
        runTest {
            coEvery { postingRepository.editPost(any(), any(), any(), any()) } returns
                Result.success(EditedPostRecord(cid = "bafnew", text = "hello", facets = emptyList(), langs = emptyList()))
            val served = post().copy(cid = "bafnew", text = "hello", editedAt = postedAt + 90.seconds)
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(served)

            editor.save(editable(), "hello", emptyList()).getOrThrow()

            verify { sentPostEdits.onPostEdited(served) }
        }

    @Test
    fun save_neverServed_failsUnconfirmed_andShowsNothing() =
        runTest {
            coEvery { postingRepository.editPost(any(), any(), any(), any()) } returns
                Result.success(EditedPostRecord(cid = "bafnew", text = "hello", facets = emptyList(), langs = emptyList()))
            coEvery { postRepository.getPost(POST_URI) } returns Result.success(post())

            val error = editor.save(editable(), "hello", emptyList()).exceptionOrNull()

            assertEquals(ComposerError.EditNotConfirmed, error)
            verify(exactly = 0) { cache.markEdited(any(), any()) }
            verify(exactly = 0) { sentPostEdits.onPostEdited(any()) }
        }

    @Test
    fun save_pastTheGrace_isRefusedWithoutWriting() =
        runTest {
            now = postedAt + 5.minutes + 31.seconds

            val error = editor.save(editable(), "hello", emptyList()).exceptionOrNull()

            assertEquals(ComposerError.EditNotAllowed(EditBlockReason.WindowClosed), error)
            coVerify(exactly = 0) { postingRepository.editPost(any(), any(), any(), any()) }
        }

    @Test
    fun save_rewritesTheStoredCopy_keepingEveryOtherField() =
        runTest {
            coEvery { postingRepository.editPost(any(), any(), any(), any()) } returns
                Result.success(EditedPostRecord(cid = "bafnew", text = "hello", facets = emptyList(), langs = emptyList()))
            coEvery { postRepository.getPost(POST_URI) } returns
                Result.success(post().copy(cid = "bafnew", text = "hello", editedAt = postedAt + 2.minutes))
            val blob =
                """{"uri":"$POST_URI","cid":"bafold","likeCount":7,""" +
                    """"record":{"${'$'}type":"app.bsky.feed.post","text":"helo","langs":["en"],"createdAt":"2026-12-17T10:00:00Z"}}"""
            coEvery { dao.byUri(did, POST_URI) } returns
                CachedPostEntity(accountDid = did, uri = POST_URI, cid = "bafold", text = "helo", postBlob = blob)
            val written = slot<List<CachedPostEntity>>()
            coEvery { dao.upsert(capture(written)) } returns Unit

            editor.save(editable(), "hello", emptyList()).getOrThrow()

            val row = written.captured.single()
            assertEquals("bafnew", row.cid)
            assertEquals("hello", row.text)
            val stored = Json.parseToJsonElement(requireNotNull(row.postBlob)).jsonObject
            assertEquals("bafnew", stored.getValue("cid").jsonPrimitive.content)
            assertEquals("7", stored.getValue("likeCount").jsonPrimitive.content)
            assertTrue(stored.containsKey("editedAt"))
            val record = stored.getValue("record").jsonObject
            assertEquals("hello", record.getValue("text").jsonPrimitive.content)
            assertEquals("2026-12-17T10:00:00Z", record.getValue("createdAt").jsonPrimitive.content)
            assertTrue("langs" !in record)
        }

    private fun editable() = EditablePost(POST_URI, "bafold", "helo", listOf("en"), postedAt, hasEmbed = false)

    private fun post() =
        PostUi(
            id = POST_URI,
            cid = "bafold",
            author = AuthorUi(did = did, handle = "me.test", displayName = "Me", avatarUrl = null),
            createdAt = postedAt,
            text = "helo",
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(isOwnPost = true),
            repostedBy = null,
            langs = persistentListOf("en"),
            indexedAt = postedAt,
        )

    private companion object {
        const val POST_URI = "at://did:plc:me/app.bsky.feed.post/3abc"
    }
}
