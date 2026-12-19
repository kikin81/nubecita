package net.kikin.nubecita.core.posting.internal

import android.net.Uri
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetFeaturesUnion
import io.github.kikin81.atproto.app.bsky.richtext.FacetMention
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.NoAuth
import io.github.kikin81.atproto.runtime.XrpcClient
import io.github.kikin81.atproto.runtime.computeRecordCid
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import net.kikin.nubecita.core.analytics.CreatePost
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.XrpcClientProvider
import net.kikin.nubecita.core.image.EncodedImage
import net.kikin.nubecita.core.image.ImageByteSource
import net.kikin.nubecita.core.image.ImageDimensionDecoder
import net.kikin.nubecita.core.image.ImageDimensions
import net.kikin.nubecita.core.image.ImageEncoder
import net.kikin.nubecita.core.logging.CrashReporter
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.ComposerError
import net.kikin.nubecita.core.posting.ComposerVideoEmbed
import net.kikin.nubecita.core.posting.EditBlockReason
import net.kikin.nubecita.core.posting.ExternalLinkMetadataRepository
import net.kikin.nubecita.core.posting.FacetExtractor
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.LocaleProvider
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.core.posting.ReplyRefs
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.posting.ThreadSubmission
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unit tests for [DefaultPostingRepository].
 *
 * Strategy: stand up a real [XrpcClient] backed by a Ktor [MockEngine]
 * so the SDK's full `RepoService.uploadBlob(...)` →
 * `RepoService.applyWrites(...)` codepath runs end-to-end against
 * deterministic responses. Asserts work on the recorded HTTP request
 * history (`engine.requestHistory`) and on captured request bodies.
 *
 * `android.net.Uri` is mockk-relaxed since the test's fake
 * [ImageByteSource] ignores the URI and returns canned bytes —
 * we just need a non-null [Uri] reference for [ComposerAttachment]'s
 * constructor.
 *
 * Coverage:
 *   - Happy path with text only (no blob uploads, single applyWrites)
 *   - Parallel-then-serial ordering (3 attachments → all 3 uploadBlob
 *     calls complete before applyWrites begins)
 *   - Blob upload failure aborts before applyWrites (no applyWrites
 *     call made; ComposerError.UploadFailed surfaced with the failing
 *     attachment index)
 *   - Reply mode carries both parent and root refs into the record's
 *     reply field
 *   - Unauthorized signed-out state short-circuits without touching
 *     the network
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultPostingRepositoryTest {
    private val testDid = "did:plc:abc"

    // Recording analytics sink so create_post emission can be asserted.
    // A fresh instance per test method (JUnit instantiates the class per
    // test) keeps `events` isolated between cases.
    private val analytics = RecordingAnalyticsClient()

    private val crashReporter = mockk<CrashReporter>(relaxed = true)

    @Test
    fun textOnlyPost_succeeds_andHitsApplyWritesOnce() =
        runTest {
            val sentRkey = CompletableDeferred<String>()
            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        sentRkey.complete(requestJson(request.body.toBodyString()).writes().single().string("rkey"))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "hello world", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            assertEquals(AtUri("at://$testDid/app.bsky.feed.post/${sentRkey.await()}"), result.getOrNull())
            assertEquals(1, engine.requestHistory.size)
            assertTrue(
                engine.requestHistory
                    .single()
                    .url.encodedPath
                    .endsWith("applyWrites"),
            )
        }

    @Test
    fun threeAttachments_allUploadsCompleteBeforeApplyWrites() =
        runTest {
            // Verifies the ordering contract from the spec: every
            // uploadBlob completes before applyWrites begins. The
            // applyWrites handler asserts the gate has fired, which
            // only happens once all 3 uploads have responded.
            //
            // Note on strict wall-clock parallelism: this test does
            // not pin "all 3 uploads suspended in flight at the same
            // instant" — Ktor's MockEngine handler runs on
            // Dispatchers.IO (real OS threads), not on the test
            // scheduler, so a `testScheduler.runCurrent()`-style sync
            // point can't observe their concurrent suspension
            // deterministically. The implementation contract that
            // matters is "uploads complete before applyWrites" — i.e.
            // record creation never receives a partial blob set.
            // Whether the uploads physically overlap on the wire is an
            // implementation detail of `coroutineScope { ... awaitAll() }`
            // that the SDK's own tests cover.
            val applyWritesGate = CompletableDeferred<Unit>()
            val uploadCount = AtomicInteger(0)

            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") -> {
                            val n = uploadCount.incrementAndGet()
                            if (n == 3) applyWritesGate.complete(Unit)
                            okJson(
                                """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                            )
                        }
                        request.url.encodedPath.endsWith("applyWrites") -> {
                            assertTrue(
                                applyWritesGate.isCompleted,
                                "applyWrites ran before all uploadBlobs finished",
                            )
                            okJson(applyWritesOk)
                        }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "post with images",
                    attachments =
                        listOf(
                            attachment("image/jpeg"),
                            attachment("image/jpeg"),
                            attachment("image/png"),
                        ),
                    replyTo = null,
                )

            assertTrue(result.isSuccess)
            assertEquals(3, uploadCount.get())
            // 3 uploads + 1 applyWrites
            assertEquals(4, engine.requestHistory.size)
            assertTrue(
                engine.requestHistory
                    .last()
                    .url.encodedPath
                    .endsWith("applyWrites"),
            )
            assertEquals(
                3,
                engine.requestHistory.count { it.url.encodedPath.endsWith("uploadBlob") },
            )
        }

    @Test
    fun fourAttachments_emitImagesEmbed() =
        runTest {
            // Interop: 1..4 images stay app.bsky.embed.images for maximum
            // compatibility (a gallery is invisible on clients without support).
            val body = captureCreatedRecordBody(attachmentCount = 4)
            assertTrue(body.contains("app.bsky.embed.images"), "expected images embed: $body")
            assertFalse(body.contains("app.bsky.embed.gallery"), "must not emit gallery at 4: $body")
        }

    @Test
    fun fiveAttachments_emitGalleryEmbed() =
        runTest {
            // Crossing 4 promotes to app.bsky.embed.gallery.
            val body = captureCreatedRecordBody(attachmentCount = 5)
            assertTrue(body.contains("app.bsky.embed.gallery"), "expected gallery embed: $body")
            assertFalse(body.contains("app.bsky.embed.images"), "must not emit images at 5: $body")
        }

    @Test
    fun galleryImages_carryAltTextAndAspectRatio() =
        runTest {
            // dimensionDecoder is fixed at 1200x800 -> aspectRatio width/height
            // must be serialized, and the per-image alt must be carried through.
            val body =
                captureCreatedRecordBody(
                    attachments = (0 until 5).map { attachment("image/jpeg", alt = "described $it") },
                )
            assertTrue(body.contains("app.bsky.embed.gallery"), "expected gallery embed: $body")
            assertTrue(body.contains("described 0"), "alt text missing: $body")
            assertTrue(body.contains("aspectRatio"), "aspectRatio missing: $body")
            assertTrue(body.contains("1200") && body.contains("800"), "aspect width/height missing: $body")
        }

    @Test
    fun quoteWithFiveImages_emitsRecordWithMediaGallery() =
        runTest {
            val quote =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/quoted"),
                    cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                )
            val body = captureCreatedRecordBody(attachmentCount = 5, quote = quote)
            assertTrue(body.contains("app.bsky.embed.recordWithMedia"), "expected recordWithMedia: $body")
            assertTrue(body.contains("app.bsky.embed.gallery"), "expected gallery media: $body")
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/quoted"), "quote uri missing: $body")
        }

    @Test
    fun video_emitsVideoEmbed() =
        runTest {
            val body = captureVideoRecordBody(aVideo())
            assertTrue(body.contains("app.bsky.embed.video"), "expected video embed: $body")
            assertTrue(body.contains("bafkreibb2l73sdvefo4huucn736bo2hst6pht7kebmj4ubxalf55h7jd3e"), "video blob missing: $body")
        }

    @Test
    fun videoWithQuote_emitsRecordWithMediaVideo() =
        runTest {
            val quote =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/quoted"),
                    cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                )
            val body = captureVideoRecordBody(aVideo(), quote = quote)
            assertTrue(body.contains("app.bsky.embed.recordWithMedia"), "expected recordWithMedia: $body")
            assertTrue(body.contains("app.bsky.embed.video"), "expected video media: $body")
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/quoted"), "quote uri missing: $body")
        }

    /**
     * Precedence, asserted rather than assumed. The composer's mutual-exclusion
     * rules make this unreachable through the UI, so the test guards the
     * resolver directly: if a reachable state ever produced both, silently
     * dropping the video — the only attachment that cost a transcode and an
     * upload — is the worst outcome available.
     */
    @Test
    fun videoWithImages_videoWinsTheMediaSlot() =
        runTest {
            val body =
                captureVideoRecordBody(
                    aVideo(),
                    attachments = (0 until 4).map { attachment("image/jpeg") },
                )
            assertTrue(body.contains("app.bsky.embed.video"), "video must win: $body")
            assertFalse(body.contains("app.bsky.embed.images"), "images must not take the slot: $body")
            assertFalse(body.contains("app.bsky.embed.gallery"), "gallery must not take the slot: $body")
        }

    @Test
    fun videoAlt_isCarriedThrough() =
        runTest {
            val body = captureVideoRecordBody(aVideo(alt = "sunset over the bay"))
            assertTrue(body.contains("sunset over the bay"), "alt text missing: $body")
        }

    /** Blank alt omits the key rather than writing an empty string. */
    @Test
    fun blankVideoAlt_isOmitted() =
        runTest {
            val body = captureVideoRecordBody(aVideo(alt = ""))
            assertTrue(body.contains("app.bsky.embed.video"), "expected video embed: $body")
            assertFalse(body.contains("\"alt\""), "blank alt must be omitted: $body")
        }

    @Test
    fun videoAspectRatio_isSerializedWhenPresent() =
        runTest {
            val body =
                captureVideoRecordBody(
                    aVideo(
                        aspectRatio =
                            io.github.kikin81.atproto.app.bsky.embed
                                .AspectRatio(width = 1080, height = 1920),
                    ),
                )
            assertTrue(body.contains("aspectRatio"), "aspectRatio missing: $body")
            assertTrue(body.contains("1080") && body.contains("1920"), "aspect dims missing: $body")
        }

    /**
     * Mirrors imagesWithNonPositiveDimensions_omitAspectRatio. The pipeline
     * already omits these upstream, but ComposerVideoEmbed is public and this
     * module cannot rely on an invariant it does not own.
     */
    @Test
    fun videoWithNonPositiveAspectRatio_omitsTheField() =
        runTest {
            val zero =
                captureVideoRecordBody(
                    aVideo(
                        aspectRatio =
                            io.github.kikin81.atproto.app.bsky.embed
                                .AspectRatio(width = 0, height = 0),
                    ),
                )
            assertTrue(zero.contains("app.bsky.embed.video"), "expected video embed: $zero")
            assertFalse(zero.contains("aspectRatio"), "zero dims must omit aspectRatio: $zero")

            val negative =
                captureVideoRecordBody(
                    aVideo(
                        aspectRatio =
                            io.github.kikin81.atproto.app.bsky.embed
                                .AspectRatio(width = -1080, height = 1920),
                    ),
                )
            assertFalse(negative.contains("aspectRatio"), "negative dims must omit aspectRatio: $negative")
        }

    /**
     * Null ratio omits the field. A substituted placeholder would be rendered
     * by every AT Protocol client; an absent one lets each measure for itself.
     */
    @Test
    fun videoWithoutAspectRatio_omitsTheField() =
        runTest {
            val body = captureVideoRecordBody(aVideo(aspectRatio = null))
            assertTrue(body.contains("app.bsky.embed.video"), "expected video embed: $body")
            assertFalse(body.contains("aspectRatio"), "null ratio must omit the field: $body")
        }

    @Test
    fun imagesWithNonPositiveDimensions_omitAspectRatio() =
        runTest {
            // Defensive guard: a 0/negative dimension would render as NaN/Infinity
            // and crash Modifier.aspectRatio. On the images path the field is
            // optional, so it must be omitted entirely.
            val body = captureCreatedRecordBody(attachmentCount = 4, dimensionDecoder = fixedDimensions(width = 0, height = 0))
            assertTrue(body.contains("app.bsky.embed.images"), "expected images embed: $body")
            assertFalse(body.contains("aspectRatio"), "non-positive dims must omit aspectRatio: $body")
        }

    @Test
    fun galleryWithNonPositiveDimensions_fallsBackToSquareAspectRatio() =
        runTest {
            // gallery#image requires a non-null aspectRatio, so a degenerate
            // dimension falls back to 1:1 rather than being dropped.
            val body = captureCreatedRecordBody(attachmentCount = 5, dimensionDecoder = fixedDimensions(width = 0, height = 0))
            assertTrue(body.contains("app.bsky.embed.gallery"), "expected gallery embed: $body")
            assertTrue(body.contains("aspectRatio"), "gallery must still carry an aspectRatio: $body")
        }

    @Test
    fun blobUploadFailure_abortsBeforeApplyWrites() =
        runTest {
            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            respond(
                                ByteReadChannel("""{"error":"BlobTooLarge","message":"blob exceeds 2MB"}"""),
                                HttpStatusCode.BadRequest,
                                headersOf("Content-Type", ContentType.Application.Json.toString()),
                            )
                        request.url.encodedPath.endsWith("applyWrites") ->
                            error("applyWrites must not run after a blob upload failure")
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "ok",
                    attachments = listOf(attachment("image/jpeg")),
                    replyTo = null,
                )

            assertTrue(result.isFailure)
            val cause = result.exceptionOrNull() as? ComposerError.UploadFailed
            assertNotNull(cause, "Expected ComposerError.UploadFailed, got: ${result.exceptionOrNull()}")
            assertEquals(0, cause!!.attachmentIndex)
            // Critically: no applyWrites call was made.
            assertTrue(engine.requestHistory.none { it.url.encodedPath.endsWith("applyWrites") })
        }

    @Test
    fun replyMode_carriesBothParentAndRootRefs() =
        runTest {
            val parentRef =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"),
                    cid = Cid("bafyreifg47lkv4zc3jg3aio7uyqbobagdysdowon73ctv5s5eer2rowedi"),
                )
            val rootRef =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/root"),
                    cid = Cid("bafyreibd3g457jxlsrr52oimcrehebyxdvgyrstmzlnfmdgfxhtcmfzide"),
                )
            val capturedBody = CompletableDeferred<String>()

            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "this is a reply",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentRef, root = rootRef),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            // Both parent and root URIs + CIDs appear in the serialized
            // record's reply field. (We don't parse the JSON — substring
            // checks are sufficient and avoid coupling to the SDK's
            // exact serializer output shape.)
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/parent"), "parent uri missing: $body")
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/root"), "root uri missing: $body")
            assertTrue(body.contains("bafyreifg47lkv4zc3jg3aio7uyqbobagdysdowon73ctv5s5eer2rowedi"), "parent cid missing: $body")
            assertTrue(body.contains("bafyreibd3g457jxlsrr52oimcrehebyxdvgyrstmzlnfmdgfxhtcmfzide"), "root cid missing: $body")
        }

    @Test
    fun quoteOnly_writesRecordEmbed() =
        runTest {
            val quoteRef =
                StrongRef(
                    uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"),
                    cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                )
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "quoting bob",
                    attachments = emptyList(),
                    replyTo = null,
                    quote = quoteRef,
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("app.bsky.embed.record"), "record embed missing: $body")
            assertTrue(!body.contains("recordWithMedia"), "plain record, not recordWithMedia: $body")
            assertTrue(body.contains("at://did:plc:bob/app.bsky.feed.post/quoted"), "quoted uri missing: $body")
            assertTrue(body.contains("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"), "quoted cid missing: $body")
        }

    @Test
    fun quotePlusImages_writesRecordWithMediaEmbed() =
        runTest {
            val quoteRef =
                StrongRef(
                    uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"),
                    cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                )
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            okJson(
                                """{"blob":{"ref":{"${'$'}link":"bafkreic4aoh34pqhcynz7tm5ukbtk67rrrs5z2s7e4kuwhly6no3unyc3y"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                            )
                        request.url.encodedPath.endsWith("applyWrites") -> {
                            capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                            okJson(applyWritesOk)
                        }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "quote with a picture",
                    attachments = listOf(attachment("image/jpeg")),
                    replyTo = null,
                    quote = quoteRef,
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("app.bsky.embed.recordWithMedia"), "recordWithMedia embed missing: $body")
            assertTrue(body.contains("at://did:plc:bob/app.bsky.feed.post/quoted"), "quoted uri missing: $body")
            assertTrue(body.contains("bafkreic4aoh34pqhcynz7tm5ukbtk67rrrs5z2s7e4kuwhly6no3unyc3y"), "image blob missing from media: $body")
        }

    @Test
    fun imagesOnly_writesImagesEmbedNotRecord() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            okJson(
                                """{"blob":{"ref":{"${'$'}link":"bafkreihdmha2tv6bxh5ofqdcv7ph25baihlvwylzkvw6nxhiq3gb6pvvwu"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                            )
                        request.url.encodedPath.endsWith("applyWrites") -> {
                            capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                            okJson(applyWritesOk)
                        }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "just a photo",
                    attachments = listOf(attachment("image/jpeg")),
                    replyTo = null,
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("app.bsky.embed.images"), "images embed missing: $body")
            assertTrue(!body.contains("app.bsky.embed.record"), "images-only must not write a record embed: $body")
        }

    // ---- External link card (nubecita-gfli.3) ----

    @Test
    fun externalOnly_writesExternalEmbed() =
        runTest {
            val body = captureExternalRecordBody(aLinkPreview(imageUrl = null))
            assertTrue(body.contains("app.bsky.embed.external"), "external embed missing: $body")
            assertTrue(body.contains("https://example.com/article"), "external uri missing: $body")
            assertFalse(body.contains("app.bsky.embed.record"), "external-only must not write a record: $body")
            assertFalse(body.contains("app.bsky.embed.images"), "external-only must not write images: $body")
        }

    @Test
    fun externalPlusQuote_writesRecordWithMedia() =
        runTest {
            val quote = StrongRef(uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"), cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"))
            val body = captureExternalRecordBody(aLinkPreview(imageUrl = null), quote = quote)
            assertTrue(body.contains("app.bsky.embed.recordWithMedia"), "recordWithMedia missing: $body")
            assertTrue(body.contains("app.bsky.embed.external"), "external media missing: $body")
        }

    @Test
    fun externalPlusImages_dropsExternal_imagesWin() =
        runTest {
            val body =
                captureExternalRecordBody(
                    aLinkPreview(imageUrl = null),
                    attachments = listOf(attachment("image/jpeg")),
                )
            assertTrue(body.contains("app.bsky.embed.images"), "images embed missing: $body")
            assertFalse(body.contains("app.bsky.embed.external"), "external must be dropped when images present: $body")
        }

    @Test
    fun externalThumb_uploadedWhenAvailable() =
        runTest {
            val body =
                captureExternalRecordBody(
                    aLinkPreview(imageUrl = "https://cardyb.bsky.app/v1/image?url=x"),
                    thumb = EncodedImage(bytes = byteArrayOf(1, 2, 3), mimeType = "image/jpeg"),
                )
            assertTrue(body.contains("app.bsky.embed.external"), "external embed missing: $body")
            assertTrue(body.contains("thumb"), "thumb blob missing: $body")
            assertTrue(body.contains("bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"), "uploaded thumb blob ref missing: $body")
        }

    @Test
    fun externalThumb_failure_postsCardWithoutThumb() =
        runTest {
            // downloadThumb returns null (the fake's default) — the post still
            // succeeds and carries the card with no thumb.
            val body = captureExternalRecordBody(aLinkPreview(imageUrl = "https://cardyb.bsky.app/v1/image?url=x"))
            assertTrue(body.contains("app.bsky.embed.external"), "external embed missing: $body")
            assertFalse(body.contains("thumb"), "no thumb expected when the download yields nothing: $body")
        }

    @Test
    fun textOnly_writesNoEmbedField() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "no embed here", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(!body.contains("\"embed\""), "text-only post must omit the embed field: $body")
        }

    @Test
    fun replyWithQuote_writesBothReplyRefAndRecordEmbed() =
        runTest {
            val parentRef =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"),
                    cid = Cid("bafyreifg47lkv4zc3jg3aio7uyqbobagdysdowon73ctv5s5eer2rowedi"),
                )
            val quoteRef =
                StrongRef(
                    uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"),
                    cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                )
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "replying and quoting",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentRef, root = parentRef),
                    quote = quoteRef,
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            // reply (threading) and embed (content) are orthogonal — both present.
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/parent"), "reply parent ref missing: $body")
            assertTrue(body.contains("app.bsky.embed.record"), "quote record embed missing: $body")
            assertTrue(body.contains("at://did:plc:bob/app.bsky.feed.post/quoted"), "quoted uri missing: $body")
        }

    @Test
    fun quotePost_emitsCreatePost_withIsQuoteTrue() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            repo.createPost(
                text = "quoting bob",
                attachments = emptyList(),
                replyTo = null,
                quote =
                    StrongRef(
                        uri = AtUri("at://did:plc:bob/app.bsky.feed.post/quoted"),
                        cid = Cid("bafyreialw3w5cx4hf53erswahepy4uh4e3ejvvypn7a5vchqmianmdfiei"),
                    ),
            )

            assertEquals(
                listOf(CreatePost(hasMedia = false, isReply = false, isQuote = true, hasExternal = false, threadPosts = "1")),
                analytics.events,
            )
        }

    @Test
    fun facetExtractor_nonEmptyResult_reachesApplyWritesBody() =
        runTest {
            // Wire-through assertion: a non-empty FacetExtractor output
            // must land in the serialized Post.facets field that goes
            // out on applyWrites. The FacetExtractor's own parsing /
            // resolution is exercised by DefaultFacetExtractorTest;
            // here we just prove the orchestration plumbs the result.
            val capturingExtractor =
                object : FacetExtractor {
                    override suspend fun extract(text: String) =
                        persistentListOf(
                            Facet(
                                index = FacetByteSlice(byteStart = 0, byteEnd = 6),
                                features =
                                    listOf<FacetFeaturesUnion>(
                                        FacetMention(did = Did("did:plc:fixturealice")),
                                    ),
                            ),
                        )
                }
            val capturedBody = CompletableDeferred<String>()

            val (_, repo) =
                newRepo(signedIn = true, facetExtractor = capturingExtractor) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "@alice", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            // The facets field is on the wire with the resolved DID +
            // the byte slice. Substring checks (rather than JSON parse)
            // mirror the existing reply-mode test's strategy.
            assertTrue(body.contains("\"facets\""), "facets field missing on wire: $body")
            assertTrue(body.contains("did:plc:fixturealice"), "facet mention DID missing: $body")
            assertTrue(body.contains("\"byteStart\""), "facet byteSlice missing: $body")
        }

    @Test
    fun facetExtractor_emptyResult_omitsFacetsFieldFromRecord() =
        runTest {
            // AtField.Missing convention: an empty facets list MUST NOT
            // emit a `"facets":[]` shape on the wire. The default
            // passthrough extractor returns `persistentListOf()`, and
            // the kotlinx-serialization @EncodeDefault(NEVER) on
            // Post.facets should keep it out of the JSON entirely.
            val capturedBody = CompletableDeferred<String>()

            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "no mentions or links", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(!body.contains("\"facets\""), "empty facets must not appear on wire: $body")
        }

    @Test
    fun ioErrorOnApplyWrites_mapsToNetworkVariant() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        throw java.io.IOException("simulated socket failure")
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "x", attachments = emptyList(), replyTo = null)

            assertTrue(result.isFailure)
            val cause = result.exceptionOrNull()
            assertTrue(
                cause is ComposerError.Network,
                "Expected ComposerError.Network, got: ${cause?.javaClass?.simpleName}",
            )
        }

    @Test
    fun noSessionAtClientResolution_mapsToUnauthorized() =
        runTest {
            // SessionState says SignedIn but XrpcClientProvider raises
            // NoSessionException — simulates the race where the session
            // is invalidated between the state check and the client
            // resolution. The mapper must surface Unauthorized, not
            // RecordCreationFailed, so the UI routes to sign-in.
            val engine = MockEngine { error("network must not be touched") }
            val xrpcClient = HttpClient(engine)
            val repo =
                DefaultPostingRepository(
                    xrpcClientProvider =
                        object : XrpcClientProvider {
                            override suspend fun authenticated(): XrpcClient = throw NoSessionException()
                        },
                    sessionStateProvider =
                        object : SessionStateProvider {
                            override val state: StateFlow<SessionState> =
                                MutableStateFlow(SessionState.SignedIn(handle = "alice.test", did = testDid))

                            override suspend fun refresh() = Unit
                        },
                    byteSource =
                        object : ImageByteSource {
                            override suspend fun read(uri: Uri): ByteArray = byteArrayOf(1)
                        },
                    encoder = passthroughEncoder(),
                    dimensionDecoder = fixedDimensions(),
                    facetExtractor = passthroughFacetExtractor(),
                    localeProvider = fixedLocaleProvider("en-US"),
                    externalLinkMetadataRepository = fakeExternalLinkMetadata(),
                    analytics = analytics,
                    crashReporter = crashReporter,
                    dispatcher = UnconfinedTestDispatcher(),
                )

            val result = repo.createPost(text = "x", attachments = emptyList(), replyTo = null)

            xrpcClient.close()
            assertTrue(result.isFailure)
            assertEquals(ComposerError.Unauthorized, result.exceptionOrNull())
        }

    @Test
    fun signedOut_returnsUnauthorized_withoutTouchingNetwork() =
        runTest {
            val (engine, repo) =
                newRepo(signedIn = false) {
                    error("Unauthorized path must not hit the network")
                }

            val result = repo.createPost(text = "x", attachments = emptyList(), replyTo = null)

            assertTrue(result.isFailure)
            assertEquals(ComposerError.Unauthorized, result.exceptionOrNull())
            assertEquals(0, engine.requestHistory.size)
        }

    // ---------- harness ----------

    // ---- Audience gates (nubecita-33bw.3) ----
    //
    // The post and its gates travel in ONE `applyWrites` request, so they are
    // distinguished by the `collection` of each entry in `writes`. Every entry
    // reuses the post's rkey, which the repository now generates (a TID).

    private val applyWritesOk = "{}"

    /** Every captured request must target the signed-in repo and ask the PDS to validate. */
    private fun assertRequestShape(body: String) {
        val request = requestJson(body)
        assertEquals(testDid, request.string("repo"))
        assertEquals(JsonPrimitive(true), request.getValue("validate"))
    }

    private fun JsonObject.writes(): List<JsonObject> = getValue("writes").jsonArray.map { it.jsonObject }

    private fun JsonObject.collections(): List<String> = writes().map { it.string("collection") }

    /** The request body parsed back to JSON, so assertions read the wire shape rather than substrings. */
    private fun requestJson(body: String): JsonObject = Json.parseToJsonElement(body).jsonObject

    private suspend fun createWithAudience(
        audience: PostAudience,
        replyTo: ReplyRefs? = null,
    ): Pair<List<JsonObject>, Result<AtUri>> {
        val requests = CopyOnWriteArrayList<JsonObject>()
        val (engine, repo) =
            newRepo(signedIn = true) { request ->
                if (request.url.encodedPath.endsWith("applyWrites")) {
                    requests.add(requestJson(request.body.toBodyString()))
                    okJson(applyWritesOk)
                } else {
                    error("Unexpected request: ${request.url}")
                }
            }
        val result = repo.createPost(text = "hi", attachments = emptyList(), replyTo = replyTo, audience = audience)
        assertTrue(engine.requestHistory.none { it.url.encodedPath.endsWith("createRecord") }, "no createRecord on the create path")
        return requests to result
    }

    @Test
    fun defaultAudience_sendsOnePostWriteAndNoGates() =
        runTest {
            val (requests, result) = createWithAudience(PostAudience.DEFAULT)

            assertTrue(result.isSuccess)
            val request = requests.single()
            assertEquals(testDid, request.string("repo"))
            assertEquals(JsonPrimitive(true), request.getValue("validate"))
            assertEquals(listOf("app.bsky.feed.post"), request.collections())
        }

    @Test
    fun gatesTravelInTheSameRequestAsThePost() =
        runTest {
            val (requests, result) = createWithAudience(PostAudience(ReplyAudience.Nobody, allowQuotes = false))

            assertTrue(result.isSuccess)
            val request = requests.single()
            assertEquals(
                listOf("app.bsky.feed.post", "app.bsky.feed.threadgate", "app.bsky.feed.postgate"),
                request.collections(),
            )
            // All three records share the post's rkey, and the result is the post's URI at that rkey.
            val rkeys = request.writes().map { it.string("rkey") }.toSet()
            assertEquals(1, rkeys.size, "post and gates must share one rkey: $rkeys")
            assertEquals(AtUri("at://$testDid/app.bsky.feed.post/${rkeys.single()}"), result.getOrNull())
            val threadgate = request.writes()[1].getValue("value").jsonObject
            assertEquals(result.getOrNull()?.raw, threadgate.string("post"))
            assertEquals(JsonArray(emptyList()), threadgate.getValue("allow"))
            val postgate = request.writes()[2].getValue("value").jsonObject
            assertEquals(result.getOrNull()?.raw, postgate.string("post"))
            assertEquals(
                listOf("app.bsky.feed.postgate#disableRule"),
                postgate.getValue("embeddingRules").jsonArray.map { it.jsonObject.string("\$type") },
            )
        }

    @Test
    fun combinationAudience_writesOnlyTheCheckedThreadgateRules() =
        runTest {
            val (requests, result) =
                createWithAudience(
                    PostAudience(
                        ReplyAudience.Combination(followers = true, following = false, mentioned = true),
                        allowQuotes = true,
                    ),
                )

            assertTrue(result.isSuccess)
            val allow =
                requests
                    .single()
                    .writes()[1]
                    .getValue("value")
                    .jsonObject
                    .getValue("allow")
                    .jsonArray
            assertEquals(
                listOf("app.bsky.feed.threadgate#followerRule", "app.bsky.feed.threadgate#mentionRule"),
                allow.map { it.jsonObject.string("\$type") },
            )
        }

    @Test
    fun quotesDisabled_writesPostgateAndNoThreadgate() =
        runTest {
            val (requests, result) = createWithAudience(PostAudience(ReplyAudience.Everyone, allowQuotes = false))

            assertTrue(result.isSuccess)
            assertEquals(listOf("app.bsky.feed.post", "app.bsky.feed.postgate"), requests.single().collections())
        }

    @Test
    fun replyWithNonDefaultAudience_writesNoGates() =
        runTest {
            // Gates are top-level only — a threadgate's rkey must match the thread
            // ROOT, so a non-default audience on a reply must NOT write any gate.
            val ref =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/root"),
                    cid = Cid("bafyreibd3g457jxlsrr52oimcrehebyxdvgyrstmzlnfmdgfxhtcmfzide"),
                )

            val (requests, result) =
                createWithAudience(
                    PostAudience(ReplyAudience.Nobody, allowQuotes = false),
                    replyTo = ReplyRefs(parent = ref, root = ref),
                )

            assertTrue(result.isSuccess)
            assertEquals(listOf("app.bsky.feed.post"), requests.single().collections())
        }

    @Test
    fun allFalseCombination_writesEmptyThreadgate() =
        runTest {
            // The picker prevents an all-false combination, but the repository is
            // defensive: it degenerates to an empty allow (== Nobody).
            val (requests, result) =
                createWithAudience(
                    PostAudience(
                        ReplyAudience.Combination(followers = false, following = false, mentioned = false),
                        allowQuotes = true,
                    ),
                )

            assertTrue(result.isSuccess)
            assertEquals(
                JsonArray(emptyList()),
                requests
                    .single()
                    .writes()[1]
                    .getValue("value")
                    .jsonObject
                    .getValue("allow"),
            )
        }

    @Test
    fun failedBatch_failsTheWholePublish() =
        runTest {
            // The batch is atomic: if applyWrites fails, the post and its gates all failed.
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        throw java.io.IOException("simulated failure")
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "hi",
                    attachments = emptyList(),
                    replyTo = null,
                    audience = PostAudience(ReplyAudience.Nobody, allowQuotes = true),
                )

            assertTrue(result.exceptionOrNull() is ComposerError.Network)
        }

    // ---- Computed CID (record references) ----

    @Test
    fun matchingReturnedCid_isNotReported() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    val sent = requestJson(request.body.toBodyString())
                    val write = sent.writes().first()
                    val cid = computeRecordCid(write.getValue("value").jsonObject)
                    okJson(createResponse("at://$testDid/app.bsky.feed.post/${write.string("rkey")}", cid.raw))
                }

            val result = repo.createPost(text = "hi", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            verify(exactly = 0) { crashReporter.recordException(any()) }
        }

    @Test
    fun mismatchingReturnedCid_isReported_andThePostStillSucceeds() =
        runTest {
            val sentCid = CompletableDeferred<Cid>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    val write = requestJson(request.body.toBodyString()).writes().first()
                    sentCid.complete(computeRecordCid(write.getValue("value").jsonObject))
                    okJson(createResponse("at://$testDid/app.bsky.feed.post/${write.string("rkey")}", otherCid))
                }
            val reported = slot<Throwable>()
            every { crashReporter.recordException(capture(reported)) } returns Unit

            val result = repo.createPost(text = "hi", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            val mismatch = reported.captured as PostCidMismatchException
            assertEquals(0, mismatch.position)
            assertEquals(sentCid.await().raw, mismatch.computed)
            assertEquals(otherCid, mismatch.returned)
            assertEquals(null, mismatch.embedType)
        }

    @Test
    fun aResultUnderADifferentUri_isReported_andThePostStillSucceeds() =
        runTest {
            val sent = CompletableDeferred<Pair<String, Cid>>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    val write = requestJson(request.body.toBodyString()).writes().first()
                    sent.complete(write.string("rkey") to computeRecordCid(write.getValue("value").jsonObject))
                    // Same CID the device computed, but filed under another record.
                    okJson(createResponse("at://$testDid/app.bsky.feed.post/3lotherrkey2a", sent.await().second.raw))
                }

            val result = repo.createPost(text = "hi", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            assertEquals(AtUri("at://$testDid/app.bsky.feed.post/3lotherrkey2a"), result.getOrNull())
            verify(exactly = 1) { crashReporter.recordException(ofType<PostCidMismatchException>()) }
        }

    private val otherCid = "bafyreigdyrzt5sfp7udm7hu76uh7y26nf3efuylqabf3oclgtqy55fbzdi"

    @Test
    fun absentResults_returnsTheComputedUri() =
        runTest {
            val rkeys = CopyOnWriteArrayList<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    rkeys.add(requestJson(request.body.toBodyString()).writes().first().string("rkey"))
                    okJson("""{"commit":{"cid":"bafcommit","rev":"r"}}""")
                }

            val result = repo.createPost(text = "hi", attachments = emptyList(), replyTo = null)

            assertEquals(AtUri("at://$testDid/app.bsky.feed.post/${rkeys.single()}"), result.getOrNull())
            verify(exactly = 0) { crashReporter.recordException(any()) }
        }

    private fun createResponse(
        uri: String,
        cid: String,
    ) = """{"results":[{"${'$'}type":"com.atproto.repo.applyWrites#createResult","uri":"$uri","cid":"$cid"}]}"""

    // ---------- threads ----------

    private fun submission(
        count: Int = 3,
        replyTo: ReplyRefs? = null,
        langs: List<String>? = null,
        audience: PostAudience = PostAudience.DEFAULT,
        contents: List<ThreadPostContent> = List(count) { ThreadPostContent(text = "post ${it + 1}") },
    ) = ThreadSubmission(
        posts = contents,
        rkeys = List(contents.size) { "3lddddddddd2${'a' + it}" },
        replyTo = replyTo,
        langs = langs,
        audience = audience,
    )

    /** An applyWrites response that confirms every write with the CID of the JSON that was sent. */
    private fun echoedResults(
        sent: JsonObject,
        cidFor: (index: Int, sentCid: Cid) -> String = { _, cid -> cid.raw },
    ): String =
        sent
            .writes()
            .mapIndexed { index, write ->
                val uri = "at://$testDid/${write.string("collection")}/${write.string("rkey")}"
                val cid = cidFor(index, computeRecordCid(write.getValue("value").jsonObject))
                """{"${'$'}type":"com.atproto.repo.applyWrites#createResult","uri":"$uri","cid":"$cid"}"""
            }.joinToString(prefix = """{"results":[""", postfix = "]}")

    @Test
    fun `publishThread sends one applyWrites and returns uris in order`() =
        runTest {
            val bodies = CopyOnWriteArrayList<JsonObject>()
            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    val sent = requestJson(request.body.toBodyString())
                    bodies += sent
                    okJson(echoedResults(sent))
                }
            val thread = submission()

            val result = repo.publishThread(thread)

            assertEquals(thread.rkeys.map { AtUri("at://$testDid/app.bsky.feed.post/$it") }, result.getOrThrow())
            assertEquals(1, engine.requestHistory.size)
            val writes = bodies.single().writes()
            assertEquals(List(3) { "app.bsky.feed.post" }, writes.map { it.string("collection") })
            assertEquals(thread.rkeys, writes.map { it.string("rkey") })
            // Post 3 replies to post 2 and roots at post 1, by CIDs recomputed from the JSON that was sent.
            val first = writes[0].getValue("value").jsonObject
            val second = writes[1].getValue("value").jsonObject
            val reply =
                writes[2]
                    .getValue("value")
                    .jsonObject
                    .getValue("reply")
                    .jsonObject
            assertEquals(computeRecordCid(first).raw, reply.getValue("root").jsonObject.string("cid"))
            assertEquals(computeRecordCid(second).raw, reply.getValue("parent").jsonObject.string("cid"))
            assertEquals(
                "at://$testDid/app.bsky.feed.post/${thread.rkeys[1]}",
                reply.getValue("parent").jsonObject.string("uri"),
            )
            verify(exactly = 0) { crashReporter.recordException(any()) }
        }

    @Test
    fun `a mismatch is reported at the position of the post that differs`() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    okJson(echoedResults(requestJson(request.body.toBodyString())) { index, cid -> if (index == 1) otherCid else cid.raw })
                }
            val reported = CopyOnWriteArrayList<Throwable>()
            every { crashReporter.recordException(capture(reported)) } returns Unit

            val result = repo.publishThread(submission())

            assertTrue(result.isSuccess)
            val mismatch = reported.single() as PostCidMismatchException
            assertEquals(1, mismatch.position)
            assertEquals(otherCid, mismatch.returned)
        }

    @Test
    fun `a thread returns the server's uri for a post it filed elsewhere`() =
        runTest {
            val elsewhere = "at://$testDid/app.bsky.feed.post/3lotherrkey2a"
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    val sent = requestJson(request.body.toBodyString())
                    val results = echoedResults(sent).replace("""/${sent.writes()[1].string("rkey")}""", "/3lotherrkey2a")
                    okJson(results)
                }
            val thread = submission()

            val result = repo.publishThread(thread).getOrThrow()

            assertEquals(
                listOf(
                    AtUri("at://$testDid/app.bsky.feed.post/${thread.rkeys[0]}"),
                    AtUri(elsewhere),
                    AtUri("at://$testDid/app.bsky.feed.post/${thread.rkeys[2]}"),
                ),
                result,
            )
            verify(exactly = 1) { crashReporter.recordException(ofType<PostCidMismatchException>()) }
        }

    @Test
    fun `gates do not shift which result belongs to which post`() =
        runTest {
            // Threadgate and postgates sit after the posts; their results must not be read as posts'.
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    okJson(echoedResults(requestJson(request.body.toBodyString())))
                }

            val result = repo.publishThread(submission(audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false)))

            assertTrue(result.isSuccess)
            verify(exactly = 0) { crashReporter.recordException(any()) }
        }

    @Test
    fun `upload failure in a later post sends nothing and names the post`() =
        runTest {
            val uploads = AtomicInteger(0)
            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            if (uploads.incrementAndGet() < 3) {
                                okJson(
                                    """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                                )
                            } else {
                                respond(
                                    ByteReadChannel("""{"error":"BlobTooLarge","message":"too big"}"""),
                                    HttpStatusCode.BadRequest,
                                    headersOf("Content-Type", ContentType.Application.Json.toString()),
                                )
                            }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }
            val withImage = ThreadPostContent(text = "pic", attachments = listOf(attachment("image/jpeg")))

            val result = repo.publishThread(submission(contents = listOf(withImage, withImage, withImage)))

            val failure = result.exceptionOrNull() as ComposerError.UploadFailed
            assertEquals(2, failure.postIndex)
            assertEquals(0, failure.attachmentIndex)
            assertTrue(engine.requestHistory.none { it.url.encodedPath.endsWith("applyWrites") })
        }

    @Test
    fun `langs are resolved once and written on every post`() =
        runTest {
            var localeReads = 0
            val bodies = CopyOnWriteArrayList<JsonObject>()
            val (_, repo) =
                newRepo(
                    signedIn = true,
                    localeProvider =
                        object : LocaleProvider {
                            override fun primaryLanguageTag(): String {
                                localeReads++
                                return "es-MX"
                            }
                        },
                ) { request ->
                    val sent = requestJson(request.body.toBodyString())
                    bodies += sent
                    okJson(echoedResults(sent))
                }

            repo.publishThread(submission(langs = null))

            assertEquals(1, localeReads)
            assertEquals(
                List(3) { """["es-MX"]""" },
                bodies.single().writes().map {
                    it
                        .getValue("value")
                        .jsonObject
                        .getValue("langs")
                        .toString()
                },
            )
        }

    @Test
    fun `thread_posts buckets`() {
        val expected = mapOf(1 to "1", 2 to "2-3", 3 to "2-3", 4 to "4-9", 9 to "4-9", 10 to "10+", 25 to "10+")
        expected.forEach { (count, bucket) -> assertEquals(bucket, threadPostsBucket(count), "count $count") }
    }

    @Test
    fun `a thread logs one create_post`() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("uploadBlob")) {
                        okJson(
                            """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                        )
                    } else {
                        okJson(echoedResults(requestJson(request.body.toBodyString())))
                    }
                }
            val withImage = ThreadPostContent(text = "pic", attachments = listOf(attachment("image/jpeg")))
            val plain = ThreadPostContent(text = "plain")

            repo.publishThread(submission(contents = listOf(plain, withImage, plain)))

            assertEquals(
                listOf(CreatePost(hasMedia = true, isReply = false, isQuote = false, hasExternal = false, threadPosts = "2-3")),
                analytics.events,
            )
        }

    @Test
    fun `confirmPublished returns the thread uris when post 1 exists and logs create_post`() =
        runTest {
            val requested = CopyOnWriteArrayList<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    requested += request.url.parameters["rkey"].orEmpty() + "@" + request.url.parameters["collection"].orEmpty()
                    okJson("""{"uri":"at://$testDid/app.bsky.feed.post/x","cid":"bafy","value":{}}""")
                }
            val thread = submission(replyTo = null)

            val result = repo.confirmPublished(thread)

            assertEquals(thread.rkeys.map { AtUri("at://$testDid/app.bsky.feed.post/$it") }, result.getOrThrow())
            assertEquals(listOf("${thread.rkeys[0]}@app.bsky.feed.post"), requested)
            assertEquals(
                listOf(CreatePost(hasMedia = false, isReply = false, isQuote = false, hasExternal = false, threadPosts = "2-3")),
                analytics.events,
            )
        }

    @Test
    fun `confirmPublished returns null on RecordNotFound`() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) {
                    respond(
                        ByteReadChannel("""{"error":"RecordNotFound","message":"Could not locate record"}"""),
                        HttpStatusCode.BadRequest,
                        headersOf("Content-Type", ContentType.Application.Json.toString()),
                    )
                }

            val result = repo.confirmPublished(submission())

            assertTrue(result.isSuccess)
            assertEquals(null, result.getOrNull())
            assertTrue(analytics.events.isEmpty())
        }

    @Test
    fun `confirmPublished fails on a network error`() =
        runTest {
            val (_, repo) = newRepo(signedIn = true) { throw java.io.IOException("offline") }

            val result = repo.confirmPublished(submission())

            assertTrue(result.exceptionOrNull() is ComposerError.Network)
            assertTrue(analytics.events.isEmpty())
        }

    @Test
    fun `no session is Unauthorized and sends nothing`() =
        runTest {
            val (engine, repo) = newRepo(signedIn = false) { error("no network") }

            assertEquals(ComposerError.Unauthorized, repo.publishThread(submission()).exceptionOrNull())
            assertEquals(ComposerError.Unauthorized, repo.confirmPublished(submission()).exceptionOrNull())
            assertEquals(0, engine.requestHistory.size)
        }

    @Test
    fun `a thread submission is validated`() {
        val rkeys = listOf("3lddddddddd2a", "3lddddddddd2b")
        val post = ThreadPostContent(text = "x")

        fun invalid(block: () -> Unit) =
            org.junit.jupiter.api.Assertions
                .assertThrows(IllegalArgumentException::class.java, block)

        invalid { ThreadSubmission(posts = emptyList(), rkeys = emptyList()) }
        invalid { ThreadSubmission(posts = listOf(post, post), rkeys = rkeys.take(1)) }
        invalid { ThreadSubmission(posts = listOf(post, post), rkeys = rkeys.reversed()) }
        invalid { ThreadSubmission(posts = listOf(post, post), rkeys = listOf(rkeys[0], rkeys[0])) }
        val tooMany = PostingRepository.MAX_THREAD_POSTS + 1
        invalid { ThreadSubmission(posts = List(tooMany) { post }, rkeys = List(tooMany) { "3lddddddd%04d".format(it) }) }
        ThreadSubmission(posts = List(PostingRepository.MAX_THREAD_POSTS) { post }, rkeys = List(PostingRepository.MAX_THREAD_POSTS) { "3lddddddd%04d".format(it) })
    }

    // ---------- editPost ----------

    private val editUri = AtUri("at://$testDid/app.bsky.feed.post/edit1")

    /** A stored post record with an embed, a reply ref and a key this client doesn't model. */
    private val storedRecord =
        """{"${'$'}type":"app.bsky.feed.post","text":"helo","createdAt":"2026-12-17T10:00:00.000Z",""" +
            """"langs":["en"],"futureField":{"shape":["not","modeled"]},"topic":"not-the-modeled-shape",""" +
            """"reply":{"root":{"uri":"at://did:plc:x/app.bsky.feed.post/r","cid":"bafyreibd3g457jxlsrr52oimcrehebyxdvgyrstmzlnfmdgfxhtcmfzide"},"parent":{"uri":"at://did:plc:x/app.bsky.feed.post/r","cid":"bafyreibd3g457jxlsrr52oimcrehebyxdvgyrstmzlnfmdgfxhtcmfzide"}},""" +
            """"embed":{"${'$'}type":"app.bsky.embed.external","external":{"uri":"https://example.com","title":"t","description":"d"}}}"""

    @Test
    fun editPost_rewritesOnlyTextFacetsAndLangs_andSwapsOnTheExpectedCid() =
        runTest {
            val putBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("getRecord") ->
                            okJson("""{"uri":"$editUri","cid":"bafold","value":$storedRecord}""")
                        request.url.encodedPath.endsWith("putRecord") -> {
                            putBody.complete(request.body.toBodyString())
                            okJson("""{"uri":"$editUri","cid":"bafnew"}""")
                        }
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.editPost(editUri, expectedCid = "bafold", text = "hello", langs = listOf("es"))

            assertEquals("bafnew", result.getOrThrow().cid)
            val body =
                kotlinx.serialization.json.Json
                    .parseToJsonElement(putBody.await())
                    .jsonObjectOrFail()
            assertEquals("bafold", body.string("swapRecord"))
            assertEquals("edit1", body.string("rkey"))
            val record = body.getValue("record").jsonObjectOrFail()
            assertEquals("hello", record.string("text"))
            assertEquals("""["es"]""", record.getValue("langs").toString())
            // Everything else survives untouched — including the field this client doesn't model.
            assertEquals("not-the-modeled-shape", record.string("topic"))
            assertEquals("""{"shape":["not","modeled"]}""", record.getValue("futureField").toString())
            assertEquals("2026-12-17T10:00:00.000Z", record.string("createdAt"))
            assertTrue(record.containsKey("reply"))
            assertTrue(record.getValue("embed").toString().contains("https://example.com"))
            // No facets extracted, so none are written.
            assertFalse(record.containsKey("facets"))
        }

    @Test
    fun editPost_emptyLangs_removesTheKey() =
        runTest {
            val putBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    when {
                        request.url.encodedPath.endsWith("getRecord") ->
                            okJson("""{"uri":"$editUri","cid":"bafold","value":$storedRecord}""")
                        else -> {
                            putBody.complete(request.body.toBodyString())
                            okJson("""{"uri":"$editUri","cid":"bafnew"}""")
                        }
                    }
                }

            repo.editPost(editUri, expectedCid = "bafold", text = "hello", langs = emptyList()).getOrThrow()

            val record =
                kotlinx.serialization.json.Json
                    .parseToJsonElement(putBody.await())
                    .jsonObjectOrFail()
                    .getValue("record")
                    .jsonObjectOrFail()
            assertFalse(record.containsKey("langs"))
        }

    @Test
    fun editPost_repositoryCopyMovedOn_failsWithPostChanged_withoutWriting() =
        runTest {
            val (engine, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("getRecord")) {
                        okJson("""{"uri":"$editUri","cid":"bafsomeoneelse","value":$storedRecord}""")
                    } else {
                        error("must not write: ${request.url}")
                    }
                }

            val result = repo.editPost(editUri, expectedCid = "bafold", text = "hello", langs = emptyList())

            assertEquals(ComposerError.PostChanged, result.exceptionOrNull())
            assertEquals(1, engine.requestHistory.size)
        }

    @Test
    fun editPost_invalidSwap_mapsToPostChanged() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("getRecord")) {
                        okJson("""{"uri":"$editUri","cid":"bafold","value":$storedRecord}""")
                    } else {
                        respond(
                            ByteReadChannel("""{"error":"InvalidSwap","message":"Record was at bafother"}"""),
                            HttpStatusCode.BadRequest,
                            headersOf("Content-Type", ContentType.Application.Json.toString()),
                        )
                    }
                }

            val result = repo.editPost(editUri, expectedCid = "bafold", text = "hello", langs = emptyList())

            assertEquals(ComposerError.PostChanged, result.exceptionOrNull())
        }

    @Test
    fun editPost_someoneElsesPost_isRefusedWithoutTouchingTheNetwork() =
        runTest {
            val (engine, repo) = newRepo(signedIn = true) { error("network must not be touched") }

            val result =
                repo.editPost(
                    AtUri("at://did:plc:someoneelse/app.bsky.feed.post/x"),
                    expectedCid = "bafold",
                    text = "hello",
                    langs = emptyList(),
                )

            assertEquals(ComposerError.EditNotAllowed(EditBlockReason.NotOwnPost), result.exceptionOrNull())
            assertEquals(0, engine.requestHistory.size)
        }

    private fun kotlinx.serialization.json.JsonElement.jsonObjectOrFail() = this as kotlinx.serialization.json.JsonObject

    private fun kotlinx.serialization.json.JsonObject.string(key: String): String = (getValue(key) as kotlinx.serialization.json.JsonPrimitive).content

    private fun MockRequestHandleScope.okJson(json: String): HttpResponseData =
        respond(
            ByteReadChannel(json),
            HttpStatusCode.OK,
            headersOf("Content-Type", ContentType.Application.Json.toString()),
        )

    @Test
    fun encoder_replacesBytesAndMime_atUploadBlob() =
        runTest {
            // The repository MUST forward the encoder's output bytes
            // and MIME to uploadBlob, not the raw bytes from
            // ImageByteSource. This is what closes the
            // nubecita-uii gap: a 4 MB JPEG from the picker becomes a
            // 700 KB WebP at the wire, under Bluesky's 1 MB cap.
            val rawBytes = byteArrayOf(11, 22, 33, 44, 55, 66, 77, 88) // pretend "raw photo bytes"
            val encodedBytes = byteArrayOf(99, 100, 101) // pretend "compressed WebP bytes"
            val capturedEncoderInputs = mutableListOf<Pair<Int, String>>()
            val rewriteEncoder =
                object : ImageEncoder {
                    override suspend fun encodeForUpload(
                        bytes: ByteArray,
                        sourceMimeType: String,
                        maxBytes: Long,
                    ): EncodedImage {
                        capturedEncoderInputs += bytes.size to sourceMimeType
                        return EncodedImage(bytes = encodedBytes, mimeType = "image/webp")
                    }
                }

            val (engine, repo) =
                newRepo(
                    signedIn = true,
                    encoder = rewriteEncoder,
                    byteSource = canned(rawBytes),
                ) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            okJson("""{"blob":{"ref":{"${'$'}link":"bafkreihdmha2tv6bxh5ofqdcv7ph25baihlvwylzkvw6nxhiq3gb6pvvwu"},"mimeType":"image/webp","size":3,"${'$'}type":"blob"}}""")
                        request.url.encodedPath.endsWith("applyWrites") ->
                            okJson(applyWritesOk)
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "compressed",
                    attachments = listOf(attachment("image/jpeg")),
                    replyTo = null,
                )

            assertTrue(result.isSuccess)
            // Encoder saw the raw byte count + the picker-derived MIME.
            assertEquals(listOf(rawBytes.size to "image/jpeg"), capturedEncoderInputs)
            // uploadBlob received the ENCODED bytes, not the raw ones.
            val uploadRequest = engine.requestHistory.first { it.url.encodedPath.endsWith("uploadBlob") }
            assertEquals(encodedBytes.toList(), uploadRequest.body.toBodyBytes().toList())
            // uploadBlob's Content-Type matches the encoder's output MIME, not the source.
            assertEquals(ContentType.parse("image/webp"), uploadRequest.body.contentType)
        }

    @Test
    fun encoder_isInvokedOncePerAttachment_evenAcrossParallelUploads() =
        runTest {
            val invocations = AtomicInteger(0)
            val countingEncoder =
                object : ImageEncoder {
                    override suspend fun encodeForUpload(
                        bytes: ByteArray,
                        sourceMimeType: String,
                        maxBytes: Long,
                    ): EncodedImage {
                        invocations.incrementAndGet()
                        return EncodedImage(bytes = bytes, mimeType = sourceMimeType)
                    }
                }

            val (_, repo) =
                newRepo(signedIn = true, encoder = countingEncoder) { request ->
                    when {
                        request.url.encodedPath.endsWith("uploadBlob") ->
                            okJson(
                                """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                            )
                        request.url.encodedPath.endsWith("applyWrites") ->
                            okJson(applyWritesOk)
                        else -> error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "four images",
                    attachments =
                        listOf(
                            attachment("image/jpeg"),
                            attachment("image/jpeg"),
                            attachment("image/png"),
                            attachment("image/heic"),
                        ),
                    replyTo = null,
                )

            assertTrue(result.isSuccess)
            assertEquals(4, invocations.get())
        }

    @Test
    fun langs_default_setsProviderLocaleOnRecord() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(
                    signedIn = true,
                    localeProvider = fixedLocaleProvider("ja-JP"),
                ) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            // Caller omits the langs parameter — the repo derives it
            // from the LocaleProvider.
            val result = repo.createPost(text = "hola", attachments = emptyList(), replyTo = null)

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("\"langs\":[\"ja-JP\"]"), "expected langs from provider, got: $body")
        }

    @Test
    fun langs_explicitNonNull_overridesDefault() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(
                    signedIn = true,
                    localeProvider = fixedLocaleProvider("en-US"),
                ) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "konnichiwa",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = listOf("ja-JP"),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("\"langs\":[\"ja-JP\"]"), "explicit caller langs missing: $body")
            assertTrue(!body.contains("en-US"), "provider's default leaked through despite explicit override: $body")
        }

    @Test
    fun langs_invalidTagsDroppedSilently() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "mixed validity",
                    attachments = emptyList(),
                    replyTo = null,
                    // The empty string and the bare "!" don't round-trip
                    // through Locale.forLanguageTag — they should be
                    // dropped, leaving only the two valid tags.
                    langs = listOf("en-US", "", "!", "es-MX"),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("\"langs\":[\"en-US\",\"es-MX\"]"), "expected only valid tags, got: $body")
        }

    @Test
    fun langs_allInvalid_omitsLangsFieldEntirely() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "all invalid",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = listOf("", "!"),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            // After dropping the two invalid tags, the resolved list is
            // empty — the lexicon doesn't accept `langs: []`, so the
            // field MUST be omitted entirely (AtField.Missing) rather
            // than serialized as an empty array.
            assertTrue(!body.contains("\"langs\""), "expected no langs field, got: $body")
        }

    @Test
    fun langs_explicitEmpty_omitsLangsField() =
        runTest {
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(
                    signedIn = true,
                    localeProvider = fixedLocaleProvider("en-US"),
                ) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            // Explicit empty list ≠ null. Caller is saying "I want zero
            // langs on this post" — the repo MUST honor that and not
            // fall back to the device locale.
            val result =
                repo.createPost(
                    text = "no langs please",
                    attachments = emptyList(),
                    replyTo = null,
                    langs = emptyList(),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(!body.contains("\"langs\""), "expected no langs field with explicit empty list, got: $body")
        }

    @Test
    fun langs_replyMode_carriesProviderDefaultAlongsideRefs() =
        runTest {
            val parentRef =
                StrongRef(
                    uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"),
                    cid = Cid("bafyreifg47lkv4zc3jg3aio7uyqbobagdysdowon73ctv5s5eer2rowedi"),
                )
            val capturedBody = CompletableDeferred<String>()
            val (_, repo) =
                newRepo(
                    signedIn = true,
                    localeProvider = fixedLocaleProvider("es-MX"),
                ) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result =
                repo.createPost(
                    text = "reply with langs",
                    attachments = emptyList(),
                    replyTo = ReplyRefs(parent = parentRef, root = parentRef),
                )

            assertTrue(result.isSuccess)
            val body = capturedBody.await()
            assertTrue(body.contains("\"langs\":[\"es-MX\"]"), "langs missing in reply mode: $body")
            assertTrue(body.contains("at://did:plc:alice/app.bsky.feed.post/parent"), "reply ref missing: $body")
        }

    @Test
    fun textOnlyPost_emitsCreatePost_withStructuralBooleansOnly() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            repo.createPost(text = "hello world", attachments = emptyList(), replyTo = null)

            assertEquals(
                listOf(CreatePost(hasMedia = false, isReply = false, isQuote = false, hasExternal = false, threadPosts = "1")),
                analytics.events,
            )
        }

    @Test
    fun replyPost_emitsCreatePost_withIsReplyTrue() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        okJson(applyWritesOk)
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }
            val parentRef =
                ReplyRefs(
                    parent =
                        StrongRef(
                            uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"),
                            cid = Cid("bafyreiel2zgueq63wols56elf75sbr3x642zdhixvhv3orxw2m5vufxdga"),
                        ),
                    root =
                        StrongRef(
                            uri = AtUri("at://did:plc:alice/app.bsky.feed.post/parent"),
                            cid = Cid("bafyreiel2zgueq63wols56elf75sbr3x642zdhixvhv3orxw2m5vufxdga"),
                        ),
                )

            repo.createPost(text = "a reply", attachments = emptyList(), replyTo = parentRef)

            assertEquals(
                listOf(CreatePost(hasMedia = false, isReply = true, isQuote = false, hasExternal = false, threadPosts = "1")),
                analytics.events,
            )
        }

    @Test
    fun externalCardPost_emitsCreatePost_withHasExternalTrue() =
        runTest {
            // A link card and no images → the card lands on the post's embed,
            // so has_external is true. captureExternalRecordBody drives createPost
            // through the shared `analytics` sink.
            captureExternalRecordBody(aLinkPreview(imageUrl = null))

            assertEquals(
                listOf(CreatePost(hasMedia = false, isReply = false, isQuote = false, hasExternal = true, threadPosts = "1")),
                analytics.events,
            )
        }

    @Test
    fun externalPlusImagesPost_emitsCreatePost_withHasExternalFalse() =
        runTest {
            // Images win the media slot and the card is dropped from the embed,
            // so has_external reflects what actually shipped: false (has_media true).
            // This pins the wiring to `preparedExternal != null`, not `external != null`.
            captureExternalRecordBody(
                aLinkPreview(imageUrl = null),
                attachments = listOf(attachment("image/jpeg")),
            )

            assertEquals(
                listOf(CreatePost(hasMedia = true, isReply = false, isQuote = false, hasExternal = false, threadPosts = "1")),
                analytics.events,
            )
        }

    @Test
    fun failedPost_doesNotEmitCreatePost() =
        runTest {
            val (_, repo) =
                newRepo(signedIn = true) { request ->
                    if (request.url.encodedPath.endsWith("applyWrites")) {
                        throw java.io.IOException("simulated socket failure")
                    } else {
                        error("Unexpected request: ${request.url}")
                    }
                }

            val result = repo.createPost(text = "x", attachments = emptyList(), replyTo = null)

            assertTrue(result.isFailure)
            assertTrue(analytics.events.isEmpty(), "create_post must not fire on a failed write")
        }

    private fun attachment(
        mime: String,
        alt: String = "",
    ): ComposerAttachment = ComposerAttachment(uri = mockk(relaxed = true), mimeType = mime, alt = alt)

    /**
     * Runs `createPost` with [attachmentCount] dummy attachments (jpeg, blank
     * alt) and returns the serialized `applyWrites` request body. uploadBlob
     * is stubbed with a canned blob; the embed shape is asserted from the body.
     */
    private suspend fun captureCreatedRecordBody(
        attachmentCount: Int,
        quote: StrongRef? = null,
        dimensionDecoder: ImageDimensionDecoder = fixedDimensions(),
    ): String = captureCreatedRecordBody((0 until attachmentCount).map { attachment("image/jpeg") }, quote, dimensionDecoder)

    private fun aLinkPreview(imageUrl: String?): LinkPreview =
        LinkPreview(
            uri = "https://example.com/article",
            title = "Example title",
            description = "An example page.",
            imageUrl = imageUrl,
        )

    /**
     * Capture the applyWrites body for a post carrying an [external] link card.
     * [thumb] is what the fake [ExternalLinkMetadataRepository.downloadThumb]
     * returns (`null` ⇒ no thumbnail); the `uploadBlob` stub returns a canned blob
     * ref so an uploaded thumb is observable in the body.
     */
    private suspend fun captureExternalRecordBody(
        external: LinkPreview,
        attachments: List<ComposerAttachment> = emptyList(),
        quote: StrongRef? = null,
        thumb: EncodedImage? = null,
    ): String {
        val capturedBody = CompletableDeferred<String>()
        val (_, repo) =
            newRepo(signedIn = true, externalLinkMetadata = fakeExternalLinkMetadata(thumb = thumb)) { request ->
                when {
                    request.url.encodedPath.endsWith("uploadBlob") ->
                        okJson(
                            """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                        )
                    request.url.encodedPath.endsWith("applyWrites") -> {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    }
                    else -> error("Unexpected request: ${request.url}")
                }
            }
        val result =
            repo.createPost(text = "post", attachments = attachments, replyTo = null, quote = quote, external = external)
        assertTrue(result.isSuccess, "createPost failed: ${result.exceptionOrNull()}")
        return capturedBody.await()
    }

    /**
     * Capture the applyWrites body for a post carrying a [video]. Unlike
     * images there is no uploadBlob leg — the blob arrives already transcoded
     * by the video service, so the composer hands over a finished result.
     */
    private suspend fun captureVideoRecordBody(
        video: ComposerVideoEmbed,
        attachments: List<ComposerAttachment> = emptyList(),
        quote: StrongRef? = null,
    ): String {
        val capturedBody = CompletableDeferred<String>()
        val (_, repo) =
            newRepo(signedIn = true) { request ->
                when {
                    request.url.encodedPath.endsWith("uploadBlob") ->
                        okJson(
                            """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                        )
                    request.url.encodedPath.endsWith("applyWrites") -> {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    }
                    else -> error("Unexpected request: ${request.url}")
                }
            }
        val result =
            repo.createPost(
                text = "post",
                attachments = attachments,
                replyTo = null,
                quote = quote,
                video = video,
            )
        assertTrue(result.isSuccess, "createPost failed: ${result.exceptionOrNull()}")
        return capturedBody.await()
    }

    private fun aVideo(
        alt: String = "",
        aspectRatio: io.github.kikin81.atproto.app.bsky.embed.AspectRatio? = null,
    ) = ComposerVideoEmbed(
        blob =
            io.github.kikin81.atproto.runtime.Blob(
                ref =
                    io.github.kikin81.atproto.runtime
                        .CidLink(link = "bafkreibb2l73sdvefo4huucn736bo2hst6pht7kebmj4ubxalf55h7jd3e"),
                mimeType = "video/mp4",
                size = 4_096L,
            ),
        alt = alt,
        aspectRatio = aspectRatio,
    )

    private suspend fun captureCreatedRecordBody(
        attachments: List<ComposerAttachment>,
        quote: StrongRef? = null,
        dimensionDecoder: ImageDimensionDecoder = fixedDimensions(),
    ): String {
        val capturedBody = CompletableDeferred<String>()
        val (_, repo) =
            newRepo(signedIn = true, dimensionDecoder = dimensionDecoder) { request ->
                when {
                    request.url.encodedPath.endsWith("uploadBlob") ->
                        okJson(
                            """{"blob":{"ref":{"${'$'}link":"bafkreifwvj5cfooldvzkfch3mbfpivey7zf3n5yxv6cyezjpqs7paloqwy"},"mimeType":"image/jpeg","size":3,"${'$'}type":"blob"}}""",
                        )
                    request.url.encodedPath.endsWith("applyWrites") -> {
                        capturedBody.complete(request.body.toBodyString().also(::assertRequestShape))
                        okJson(applyWritesOk)
                    }
                    else -> error("Unexpected request: ${request.url}")
                }
            }
        val result = repo.createPost(text = "post", attachments = attachments, replyTo = null, quote = quote)
        assertTrue(result.isSuccess, "createPost failed: ${result.exceptionOrNull()}")
        return capturedBody.await()
    }

    /** Fake [ImageDimensionDecoder] returning fixed dimensions for every input. */
    private fun fixedDimensions(
        width: Int = 1200,
        height: Int = 800,
    ): ImageDimensionDecoder =
        object : ImageDimensionDecoder {
            override fun decode(bytes: ByteArray): ImageDimensions = ImageDimensions(width = width, height = height)
        }

    private fun newRepo(
        signedIn: Boolean,
        encoder: ImageEncoder = passthroughEncoder(),
        byteSource: ImageByteSource = canned(byteArrayOf(1, 2, 3)),
        dimensionDecoder: ImageDimensionDecoder = fixedDimensions(),
        facetExtractor: FacetExtractor = passthroughFacetExtractor(),
        localeProvider: LocaleProvider = fixedLocaleProvider("en-US"),
        externalLinkMetadata: ExternalLinkMetadataRepository = fakeExternalLinkMetadata(),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Pair<MockEngine, DefaultPostingRepository> {
        val engine = MockEngine(handler)
        val xrpcClient =
            XrpcClient(
                baseUrl = "https://test.invalid",
                httpClient = HttpClient(engine),
                authProvider = NoAuth,
            )
        val repo =
            DefaultPostingRepository(
                xrpcClientProvider =
                    object : XrpcClientProvider {
                        override suspend fun authenticated(): XrpcClient = xrpcClient
                    },
                sessionStateProvider =
                    object : SessionStateProvider {
                        override val state: StateFlow<SessionState> =
                            MutableStateFlow(
                                if (signedIn) {
                                    SessionState.SignedIn(handle = "alice.test", did = testDid)
                                } else {
                                    SessionState.SignedOut
                                },
                            )

                        override suspend fun refresh() = Unit
                    },
                byteSource = byteSource,
                encoder = encoder,
                dimensionDecoder = dimensionDecoder,
                facetExtractor = facetExtractor,
                localeProvider = localeProvider,
                externalLinkMetadataRepository = externalLinkMetadata,
                analytics = analytics,
                crashReporter = crashReporter,
                dispatcher = UnconfinedTestDispatcher(),
            )
        return engine to repo
    }

    /**
     * Pinning a fixed locale rather than reading `Locale.getDefault()`
     * keeps these tests stable across machines and CI runners.
     */
    private fun fixedLocaleProvider(tag: String): LocaleProvider =
        object : LocaleProvider {
            override fun primaryLanguageTag(): String = tag
        }

    private fun canned(bytes: ByteArray): ImageByteSource =
        object : ImageByteSource {
            override suspend fun read(uri: Uri): ByteArray = bytes
        }

    /**
     * Pass-through [ImageEncoder]. The Bitmap-backed default impl
     * requires an Android runtime; orchestration tests just assert the
     * wiring (read -> encode -> uploadBlob) and forward whatever bytes
     * the byteSource produced. Compression behavior itself is exercised
     * by the instrumented suite that lands with nubecita-9tw.
     */
    private fun passthroughEncoder(): ImageEncoder =
        object : ImageEncoder {
            override suspend fun encodeForUpload(
                bytes: ByteArray,
                sourceMimeType: String,
                maxBytes: Long,
            ): EncodedImage = EncodedImage(bytes = bytes, mimeType = sourceMimeType)
        }

    /**
     * Fake [ExternalLinkMetadataRepository]. The repository only calls
     * [ExternalLinkMetadataRepository.downloadThumb] (the VM does the fetch), so
     * [fetch] is a stub; [downloadThumb] returns [thumb] (`null` ⇒ no thumbnail).
     */
    private fun fakeExternalLinkMetadata(thumb: EncodedImage? = null): ExternalLinkMetadataRepository =
        object : ExternalLinkMetadataRepository {
            override suspend fun fetch(url: String): LinkPreview? = null

            override suspend fun downloadThumb(imageUrl: String): EncodedImage? = thumb
        }

    /**
     * Pass-through [FacetExtractor]. Repository orchestration tests
     * assert the wiring (extract -> Post.facets) without exercising the
     * regex / handle-resolver pipeline. Facet extraction itself is
     * covered by [DefaultFacetExtractorTest].
     */
    private fun passthroughFacetExtractor(): FacetExtractor =
        object : FacetExtractor {
            override suspend fun extract(text: String) = persistentListOf<Facet>()
        }
}

private fun OutgoingContent.toBodyString(): String =
    when (this) {
        is OutgoingContent.ByteArrayContent -> bytes().decodeToString()
        is io.ktor.http.content.TextContent -> text
        else -> ""
    }

private fun OutgoingContent.toBodyBytes(): ByteArray =
    when (this) {
        is OutgoingContent.ByteArrayContent -> bytes()
        else -> ByteArray(0)
    }
