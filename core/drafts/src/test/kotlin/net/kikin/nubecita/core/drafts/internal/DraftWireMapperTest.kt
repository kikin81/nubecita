package net.kikin.nubecita.core.drafts.internal

import android.net.Uri
import io.github.kikin81.atproto.app.bsky.draft.Draft
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedCaption
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedExternal
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedGallery
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedGalleryItemsUnion
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedImage
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedLocalRef
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedRecord
import io.github.kikin81.atproto.app.bsky.draft.DraftEmbedVideo
import io.github.kikin81.atproto.app.bsky.draft.DraftPost
import io.github.kikin81.atproto.app.bsky.draft.DraftPostgateEmbeddingRulesUnion
import io.github.kikin81.atproto.app.bsky.draft.DraftThreadgateAllowUnion
import io.github.kikin81.atproto.app.bsky.draft.DraftView
import io.github.kikin81.atproto.app.bsky.feed.PostTopic
import io.github.kikin81.atproto.app.bsky.feed.PostgateDisableRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowerRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateFollowingRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateListRule
import io.github.kikin81.atproto.app.bsky.feed.ThreadgateMentionRule
import io.github.kikin81.atproto.com.atproto.label.SelfLabel
import io.github.kikin81.atproto.com.atproto.label.SelfLabels
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.Datetime
import io.github.kikin81.atproto.runtime.Language
import io.github.kikin81.atproto.runtime.Tid
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.json.JsonObject
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.ReplyAudience
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.fail
import kotlin.time.Instant

internal class DraftWireMapperTest {
    // ---- reading -----------------------------------------------------------

    @Test
    fun `maps a plain one-post draft`() {
        val saved = view(Draft(posts = listOf(DraftPost(text = "hi")), langs = listOf(Language("en")))).read()

        assertNull(saved.blocker)
        assertEquals("d1", saved.id)
        assertEquals(Instant.parse(UPDATED), saved.updatedAt)
        assertEquals("hi", saved.previewText)
        assertEquals(1, saved.postCount)
        val content = saved.content ?: fail("expected openable content")
        assertEquals("hi", content.posts.single().text)
        assertEquals(listOf("en"), content.langs)
        assertEquals(PostAudience.DEFAULT, content.audience)
        assertNull(content.posts.single().quote)
        assertNull(content.posts.single().linkUri)
        assertEquals(0, content.posts.single().origin)
        assertEquals(DraftMedia.None, saved.media)
    }

    @Test
    fun `absent threadgate is everyone, empty is nobody`() {
        val everyone = view(onePost(threadgateAllow = null)).read()
        val nobody = view(onePost(threadgateAllow = emptyList())).read()

        assertEquals(ReplyAudience.Everyone, everyone.content?.audience?.reply)
        assertEquals(ReplyAudience.Nobody, nobody.content?.audience?.reply)
    }

    @Test
    fun `mention follower following rules map to a combination`() {
        val saved =
            view(
                onePost(
                    threadgateAllow = listOf(ThreadgateMentionRule(), ThreadgateFollowerRule(), ThreadgateFollowingRule()),
                ),
            ).read()

        assertEquals(
            ReplyAudience.Combination(followers = true, following = true, mentioned = true),
            saved.content?.audience?.reply,
        )
    }

    @Test
    fun `a disable rule turns quotes off`() {
        val saved = view(onePost(postgate = listOf(PostgateDisableRule()))).read()

        assertEquals(false, saved.content?.audience?.allowQuotes)
    }

    @Test
    fun `quote and link are read`() {
        val saved =
            view(
                Draft(
                    posts =
                        listOf(
                            DraftPost(
                                text = "look",
                                embedRecords = listOf(DraftEmbedRecord(QUOTE)),
                                embedExternals = listOf(DraftEmbedExternal(WireUri(LINK))),
                            ),
                        ),
                ),
            ).read()

        assertEquals(
            QUOTE,
            saved.content
                ?.posts
                ?.single()
                ?.quote,
        )
        assertEquals(
            LINK,
            saved.content
                ?.posts
                ?.single()
                ?.linkUri,
        )
        assertTrue(saved.hasQuote)
        assertEquals(LINK, saved.linkUri)
    }

    @Test
    fun `a three-post draft reads as three posts with origins 0,1,2`() {
        val saved =
            view(
                Draft(
                    langs = listOf(Language("en")),
                    posts = listOf(DraftPost(text = "one"), DraftPost(text = "two"), DraftPost(text = "three")),
                ),
            ).read()

        assertNull(saved.blocker)
        assertEquals(3, saved.postCount)
        assertEquals("one", saved.previewText)
        val content = saved.content ?: fail("expected openable content")
        assertEquals(listOf("one", "two", "three"), content.posts.map { it.text })
        assertEquals(listOf(0, 1, 2), content.posts.map { it.origin })
        assertEquals(listOf("en"), content.langs)
    }

    @Test
    fun `26 posts is TooManyPosts, 25 opens`() {
        fun draftOf(count: Int) = view(Draft(posts = List(count) { DraftPost(text = "p$it") })).read()

        val tooMany = draftOf(26)
        val atLimit = draftOf(25)

        assertEquals(DraftBlocker.TooManyPosts, tooMany.blocker)
        assertEquals(26, tooMany.postCount)
        assertNull(tooMany.content)
        assertEquals("p0", tooMany.previewText)
        assertNull(atLimit.blocker)
        assertEquals(25, atLimit.content?.posts?.size)
    }

    @Test
    fun `a content warning on the third post blocks the draft`() {
        val saved =
            view(
                Draft(
                    posts =
                        listOf(
                            DraftPost(text = "one"),
                            DraftPost(text = "two"),
                            DraftPost(text = "three", labels = SelfLabels(listOf(SelfLabel("porn")))),
                        ),
                ),
            ).read()

        assertEquals(DraftBlocker.ContentWarning, saved.blocker)
        assertEquals(3, saved.postCount)
        assertNull(saved.content)
    }

    @Test
    fun `an unreadable shape on a later post blocks the draft`() {
        val twoQuotes = listOf(DraftEmbedRecord(QUOTE), DraftEmbedRecord(QUOTE))
        val saved =
            view(Draft(posts = listOf(DraftPost(text = "one"), DraftPost(text = "two", embedRecords = twoQuotes)))).read()

        assertEquals(DraftBlocker.Unreadable, saved.blocker)
        assertNull(saved.content)
    }

    @Test
    fun `media counts are summed across posts`() {
        val here = mockk<Uri>()
        val saved =
            view(
                Draft(
                    deviceId = OURS,
                    posts =
                        listOf(
                            DraftPost(text = "one", embedImages = listOf(image("a.jpg"), image("b.jpg"))),
                            DraftPost(text = "two"),
                            DraftPost(text = "three", embedImages = listOf(image("c.jpg"), image("gone.jpg"))),
                        ),
                ),
            ).read { name -> here.takeIf { name != "gone.jpg" } }

        assertEquals(DraftMedia.OnThisDevice(imageCount = 3, missingCount = 1), saved.media)
        assertEquals(listOf(2, 0, 1), saved.content?.posts?.map { it.attachments.size })
    }

    @Test
    fun `another device's media on any post locks the draft`() {
        val saved =
            view(
                Draft(
                    deviceId = "dev-other",
                    deviceName = "Google Pixel 8",
                    posts =
                        listOf(
                            DraftPost(text = "one"),
                            DraftPost(text = "two", embedImages = listOf(image("a.jpg"))),
                            DraftPost(text = "three", embedVideos = listOf(DraftEmbedVideo(localRef = DraftEmbedLocalRef("v.mp4")))),
                        ),
                ),
            ).read { fail("another device's reference must not be resolved: $it") }

        assertEquals(DraftMedia.OnOtherDevice(imageCount = 1, videoCount = 1, deviceName = "Google Pixel 8"), saved.media)
        assertEquals(listOf(0, 0, 0), saved.content?.posts?.map { it.attachments.size })
    }

    @Test
    fun `self labels block opening`() {
        val saved =
            view(Draft(posts = listOf(DraftPost(text = "nsfw", labels = SelfLabels(listOf(SelfLabel("porn"))))))).read()

        assertEquals(DraftBlocker.ContentWarning, saved.blocker)
        assertNull(saved.content)
        assertEquals("nsfw", saved.previewText)
    }

    @Test
    fun `a list reply rule blocks opening`() {
        val saved =
            view(onePost(threadgateAllow = listOf(ThreadgateListRule(AtUri("at://did:plc:a/app.bsky.graph.list/l1"))))).read()

        assertEquals(DraftBlocker.ListReplyRule, saved.blocker)
        assertNull(saved.content)
    }

    @Test
    fun `unknown union members are unreadable`() {
        val unknownGate =
            view(onePost(threadgateAllow = listOf(DraftThreadgateAllowUnion.Unknown("x#y", JsonObject(emptyMap()))))).read()
        val unknownPostgate =
            view(onePost(postgate = listOf(DraftPostgateEmbeddingRulesUnion.Unknown("x#y", JsonObject(emptyMap()))))).read()
        val unknownGalleryItem =
            view(
                Draft(
                    deviceId = OURS,
                    posts =
                        listOf(
                            DraftPost(
                                text = "g",
                                embedGallery =
                                    DraftEmbedGallery(
                                        listOf(DraftEmbedGalleryItemsUnion.Unknown("x#y", JsonObject(emptyMap()))),
                                    ),
                            ),
                        ),
                ),
            ).read()

        assertEquals(DraftBlocker.Unreadable, unknownGate.blocker)
        assertEquals(DraftBlocker.Unreadable, unknownPostgate.blocker)
        assertEquals(DraftBlocker.Unreadable, unknownGalleryItem.blocker)
    }

    @Test
    fun `no posts is unreadable`() {
        val saved = view(Draft(posts = emptyList())).read()

        assertEquals(DraftBlocker.Unreadable, saved.blocker)
        assertEquals("", saved.previewText)
        assertEquals(0, saved.postCount)
    }

    @Test
    fun `two quotes or two links are unreadable`() {
        val twoQuotes =
            view(Draft(posts = listOf(DraftPost(text = "q", embedRecords = listOf(DraftEmbedRecord(QUOTE), DraftEmbedRecord(QUOTE)))))).read()
        val twoLinks =
            view(
                Draft(
                    posts =
                        listOf(
                            DraftPost(
                                text = "l",
                                embedExternals = listOf(DraftEmbedExternal(WireUri(LINK)), DraftEmbedExternal(WireUri(LINK))),
                            ),
                        ),
                ),
            ).read()

        assertEquals(DraftBlocker.Unreadable, twoQuotes.blocker)
        assertEquals(DraftBlocker.Unreadable, twoLinks.blocker)
    }

    @Test
    fun `our images that resolve are attachments`() {
        val here = mockk<Uri>()
        val saved =
            view(
                Draft(
                    deviceId = OURS,
                    posts = listOf(DraftPost(text = "pics", embedImages = listOf(image("a.jpg", alt = "first"), image("b.png")))),
                ),
            ).read { name -> here.takeIf { name == "a.jpg" } }

        assertEquals(
            listOf(ComposerAttachment(uri = here, mimeType = "image/jpeg", alt = "first")),
            saved.content
                ?.posts
                ?.single()
                ?.attachments,
        )
        assertEquals(DraftMedia.OnThisDevice(imageCount = 1, missingCount = 1), saved.media)
    }

    @Test
    fun `a gallery is read like images`() {
        val uris = (1..6).associate { "g$it.webp" to mockk<Uri>() }
        val saved =
            view(
                Draft(
                    deviceId = OURS,
                    posts = listOf(DraftPost(text = "many", embedGallery = DraftEmbedGallery(uris.keys.map { image(it) }))),
                ),
            ).read { uris[it] }

        assertEquals(DraftMedia.OnThisDevice(imageCount = 6, missingCount = 0), saved.media)
        assertEquals(
            uris.values.toList(),
            saved.content
                ?.posts
                ?.single()
                ?.attachments
                ?.map { it.uri },
        )
        assertEquals(
            setOf("image/webp"),
            saved.content
                ?.posts
                ?.single()
                ?.attachments
                ?.map { it.mimeType }
                ?.toSet(),
        )
    }

    @Test
    fun `heic and avif names map to their types`() {
        val uri = mockk<Uri>()
        val saved =
            view(
                Draft(
                    deviceId = OURS,
                    posts = listOf(DraftPost(text = "pics", embedImages = listOf(image("a.heic"), image("b.heif"), image("c.avif"), image("d.bmp")))),
                ),
            ).read { uri }

        assertEquals(
            listOf("image/heic", "image/heif", "image/avif"),
            saved.content
                ?.posts
                ?.single()
                ?.attachments
                ?.map { it.mimeType },
        )
        assertEquals(DraftMedia.OnThisDevice(imageCount = 3, missingCount = 1), saved.media)
    }

    @Test
    fun `media with another device id is not resolved`() {
        val saved =
            view(
                Draft(
                    deviceId = "dev-other",
                    deviceName = "Google Pixel 8",
                    posts =
                        listOf(
                            DraftPost(
                                text = "trip",
                                embedImages = listOf(image("a.jpg"), image("b.jpg")),
                                embedVideos = listOf(DraftEmbedVideo(localRef = DraftEmbedLocalRef("v.mp4"))),
                            ),
                        ),
                ),
            ).read { fail("another device's reference must not be resolved: $it") }

        assertNull(saved.blocker)
        assertEquals(DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 1, deviceName = "Google Pixel 8"), saved.media)
        assertEquals(
            emptyList<ComposerAttachment>(),
            saved.content
                ?.posts
                ?.single()
                ?.attachments,
        )
    }

    @Test
    fun `media with no device id counts as another device`() {
        val saved =
            view(Draft(deviceId = null, posts = listOf(DraftPost(text = "x", embedImages = listOf(image("a.jpg")))))).read {
                fail("must not resolve")
            }

        assertEquals(DraftMedia.OnOtherDevice(imageCount = 1, videoCount = 0, deviceName = null), saved.media)
    }

    @Test
    fun `another device id without media is none`() {
        val saved = view(Draft(deviceId = "dev-other", posts = listOf(DraftPost(text = "plain")))).read()

        assertEquals(DraftMedia.None, saved.media)
        assertFalse(saved.hasQuote)
    }

    @Test
    fun `an unparseable timestamp is unreadable, not a crash`() {
        val saved =
            DraftView(
                createdAt = Datetime(UPDATED),
                draft = Draft(posts = listOf(DraftPost(text = "t"))),
                id = Tid("d1"),
                updatedAt = Datetime("not-a-date"),
            ).read()

        assertEquals(DraftBlocker.Unreadable, saved.blocker)
        assertEquals("d1", saved.id)
    }

    // ---- writing -----------------------------------------------------------

    @Test
    fun `create stamps our device`() {
        val wire = content(text = "new").write(base = null)

        assertEquals(OURS, wire.deviceId)
        assertEquals(DEVICE.name, wire.deviceName)
        assertEquals(listOf("new"), wire.posts.map { it.text })
    }

    @Test
    fun `everyone omits the threadgate, nobody sends an empty list`() {
        val everyone = content(audience = PostAudience.DEFAULT).write(base = null)
        val nobody = content(audience = PostAudience(ReplyAudience.Nobody, allowQuotes = true)).write(base = null)
        val some =
            content(
                audience = PostAudience(ReplyAudience.Combination(followers = false, following = true, mentioned = true), allowQuotes = true),
            ).write(base = null)

        assertNull(everyone.threadgateAllow)
        assertEquals(emptyList<DraftThreadgateAllowUnion>(), nobody.threadgateAllow)
        // The rule types are plain classes with no equals, so compare by type.
        assertEquals(setOf(ThreadgateFollowingRule::class, ThreadgateMentionRule::class), some.threadgateAllow?.map { it::class }?.toSet())
    }

    @Test
    fun `quotes off sends a disable rule, quotes on omits the postgate`() {
        val off = content(audience = PostAudience(ReplyAudience.Everyone, allowQuotes = false)).write(base = null)
        val on = content(audience = PostAudience.DEFAULT).write(base = null)

        assertEquals(listOf(PostgateDisableRule::class), off.postgateEmbeddingRules?.map { it::class })
        assertNull(on.postgateEmbeddingRules)
    }

    @Test
    fun `one to four refs go in embedImages`() {
        val refs = (1..4).map { image("i$it.jpg") }
        val post = content().write(base = null, imageRefs = refs).posts.single()

        assertEquals(refs, post.embedImages)
        assertNull(post.embedGallery)
    }

    @Test
    fun `five to ten refs go in embedGallery`() {
        val refs = (1..5).map { image("i$it.jpg") }
        val post = content().write(base = null, imageRefs = refs).posts.single()

        assertEquals(refs, post.embedGallery?.items)
        assertNull(post.embedImages)
    }

    @Test
    fun `fields we do not own survive an update`() {
        val base = otherDeviceDraft()

        val wire = content(text = "edited").write(base = base, dropOtherDeviceMedia = false)
        val post = wire.posts.single()
        val basePost = base.posts.single()

        assertEquals("edited", post.text)
        assertEquals(basePost.embedVideos, post.embedVideos)
        assertEquals(basePost.embedImages, post.embedImages)
        assertEquals(basePost.embedGallery, post.embedGallery)
        assertEquals("dev-other", wire.deviceId)
        assertEquals("Google Pixel 8", wire.deviceName)
    }

    @Test
    fun `dropping other-device media clears it`() {
        val wire = content(text = "edited").write(base = otherDeviceDraft(), dropOtherDeviceMedia = true)
        val post = wire.posts.single()

        assertNull(post.embedVideos)
        assertNull(post.embedImages)
        assertNull(post.embedGallery)
        assertEquals("dev-other", wire.deviceId)
    }

    @Test
    fun `our refs replace our old refs and stamp our device`() {
        val base =
            Draft(
                deviceId = OURS,
                deviceName = "Old name",
                posts = listOf(DraftPost(text = "t", embedImages = listOf(image("old1.jpg"), image("old2.jpg")))),
            )

        val wire = content().write(base = base, imageRefs = listOf(image("new.jpg")))

        assertEquals(listOf(image("new.jpg")), wire.posts.single().embedImages)
        assertEquals(OURS, wire.deviceId)
        assertEquals(DEVICE.name, wire.deviceName)
    }

    @Test
    fun `adding our images to a draft from another device with no media makes it ours`() {
        val base = Draft(deviceId = "dev-other", deviceName = "Google Pixel 8", posts = listOf(DraftPost(text = "t")))

        val wire = content().write(base = base, imageRefs = listOf(image("new.jpg")))

        assertEquals(OURS, wire.deviceId)
        assertEquals(DEVICE.name, wire.deviceName)
    }

    @Test
    fun `text langs audience quote link are replaced`() {
        val base =
            Draft(
                langs = listOf(Language("es")),
                threadgateAllow = emptyList(),
                postgateEmbeddingRules = listOf(PostgateDisableRule()),
                posts =
                    listOf(
                        DraftPost(
                            text = "old",
                            embedRecords = listOf(DraftEmbedRecord(QUOTE)),
                            embedExternals = listOf(DraftEmbedExternal(WireUri("https://old.example"))),
                        ),
                    ),
            )
        val newQuote = StrongRef(cid = Cid("bafynew"), uri = AtUri("at://did:plc:b/app.bsky.feed.post/q2"))

        val wire =
            content(
                text = "new",
                langs = listOf("en", "pt"),
                audience = PostAudience.DEFAULT,
                quote = newQuote,
                linkUri = LINK,
            ).write(base = base)
        val post = wire.posts.single()

        assertEquals("new", post.text)
        assertEquals(listOf(Language("en"), Language("pt")), wire.langs)
        assertNull(wire.threadgateAllow)
        assertNull(wire.postgateEmbeddingRules)
        assertEquals(listOf(DraftEmbedRecord(newQuote)), post.embedRecords)
        assertEquals(listOf(DraftEmbedExternal(WireUri(LINK))), post.embedExternals)
    }

    @Test
    fun `a removed quote and link are cleared`() {
        val base =
            Draft(
                posts =
                    listOf(
                        DraftPost(
                            text = "old",
                            embedRecords = listOf(DraftEmbedRecord(QUOTE)),
                            embedExternals = listOf(DraftEmbedExternal(WireUri(LINK))),
                        ),
                    ),
            )

        val post = content(quote = null, linkUri = null).write(base = base).posts.single()

        assertNull(post.embedRecords)
        assertNull(post.embedExternals)
    }

    @Test
    fun `no languages chosen omits langs`() {
        assertNull(content(langs = null).write(base = Draft(langs = listOf(Language("es")), posts = listOf(DraftPost(text = "t")))).langs)
    }

    @Test
    fun `posts are written from the base post at their origin`() {
        val base =
            Draft(
                deviceId = "dev-other",
                deviceName = "Google Pixel 8",
                posts =
                    listOf(
                        DraftPost(text = "zero"),
                        DraftPost(text = "one", topic = PostTopic("kotlin"), embedVideos = listOf(DraftEmbedVideo(localRef = DraftEmbedLocalRef("v.mp4")))),
                    ),
            )
        val reordered =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "one, moved", origin = 1), DraftPostContent(text = "zero, moved", origin = 0)),
                langs = null,
                audience = PostAudience.DEFAULT,
            )

        val wire = reordered.write(base = base, refsPerPost = listOf(emptyList(), emptyList()))

        assertEquals(listOf("one, moved", "zero, moved"), wire.posts.map { it.text })
        assertEquals(PostTopic("kotlin"), wire.posts[0].topic)
        assertEquals(base.posts[1].embedVideos, wire.posts[0].embedVideos)
        assertNull(wire.posts[1].topic)
        assertNull(wire.posts[1].embedVideos)
    }

    @Test
    fun `a new post starts from an empty base`() {
        val base = Draft(posts = listOf(DraftPost(text = "zero", topic = PostTopic("kotlin"))))
        val grown =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "zero", origin = 0), DraftPostContent(text = "added", origin = null)),
                langs = null,
                audience = PostAudience.DEFAULT,
            )

        val wire = grown.write(base = base, refsPerPost = listOf(emptyList(), emptyList()))

        assertEquals(PostTopic("kotlin"), wire.posts[0].topic)
        assertEquals(DraftPost(text = "added"), wire.posts[1])
    }

    @Test
    fun `a second post claiming the same origin starts empty`() {
        val base =
            Draft(
                deviceId = "dev-other",
                deviceName = "Google Pixel 8",
                posts = listOf(DraftPost(text = "zero", topic = PostTopic("kotlin"), embedVideos = listOf(DraftEmbedVideo(localRef = DraftEmbedLocalRef("v.mp4"))))),
            )
        val twice =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "first", origin = 0), DraftPostContent(text = "second", origin = 0)),
                langs = null,
                audience = PostAudience.DEFAULT,
            )

        val wire = twice.write(base = base, refsPerPost = listOf(emptyList(), emptyList()))

        assertEquals(PostTopic("kotlin"), wire.posts[0].topic)
        assertEquals(base.posts[0].embedVideos, wire.posts[0].embedVideos)
        assertEquals(DraftPost(text = "second"), wire.posts[1])
    }

    @Test
    fun `a base post nobody points at is dropped`() {
        val base = Draft(posts = listOf(DraftPost(text = "zero"), DraftPost(text = "one", topic = PostTopic("gone")), DraftPost(text = "two")))
        val shrunk =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "zero", origin = 0), DraftPostContent(text = "two", origin = 2)),
                langs = null,
                audience = PostAudience.DEFAULT,
            )

        val wire = shrunk.write(base = base, refsPerPost = listOf(emptyList(), emptyList()))

        assertEquals(listOf("zero", "two"), wire.posts.map { it.text })
        assertTrue(wire.posts.none { it.topic == PostTopic("gone") })
    }

    @Test
    fun `empty middle post round-trips at its own origin`() {
        val base = Draft(posts = listOf(DraftPost(text = "a"), DraftPost(text = ""), DraftPost(text = "c")))
        val opened = view(base).read().content ?: fail("expected openable content")

        val wire = opened.write(base = base, refsPerPost = listOf(emptyList(), emptyList(), emptyList()))

        assertEquals(listOf(0, 1, 2), opened.posts.map { it.origin })
        assertEquals(listOf("a", "", "c"), wire.posts.map { it.text })
    }

    @Test
    fun `langs and gates are written once on the draft`() {
        val thread =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "a"), DraftPostContent(text = "b"), DraftPostContent(text = "c")),
                langs = persistentListOf("en", "pt"),
                audience = PostAudience(ReplyAudience.Nobody, allowQuotes = false),
            )

        val wire = thread.write(base = null, refsPerPost = listOf(emptyList(), emptyList(), emptyList()))

        assertEquals(3, wire.posts.size)
        assertEquals(listOf(Language("en"), Language("pt")), wire.langs)
        assertEquals(emptyList<DraftThreadgateAllowUnion>(), wire.threadgateAllow)
        assertEquals(listOf(PostgateDisableRule::class), wire.postgateEmbeddingRules?.map { it::class })
    }

    @Test
    fun `each post gets its own image refs`() {
        val thread =
            DraftContent(
                posts = persistentListOf(DraftPostContent(text = "a"), DraftPostContent(text = "b")),
                langs = null,
                audience = PostAudience.DEFAULT,
            )
        val first = listOf(image("1.jpg"))
        val second = (1..5).map { image("s$it.jpg") }

        val wire = thread.write(base = null, refsPerPost = listOf(first, second))

        assertEquals(first, wire.posts[0].embedImages)
        assertEquals(second, wire.posts[1].embedGallery?.items)
        assertEquals(OURS, wire.deviceId)
    }

    // ---- helpers -----------------------------------------------------------

    private fun DraftView.read(resolve: (String) -> Uri? = { null }) = toSavedDraft(ourDeviceId = OURS, resolveImage = resolve)

    private fun DraftContent.write(
        base: Draft?,
        imageRefs: List<DraftEmbedImage> = emptyList(),
        refsPerPost: List<List<DraftEmbedImage>> = listOf(imageRefs),
        dropOtherDeviceMedia: Boolean = false,
    ) = toWireDraft(base = base, device = DEVICE, imageRefs = refsPerPost, dropOtherDeviceMedia = dropOtherDeviceMedia)

    private fun view(draft: Draft) = DraftView(createdAt = Datetime(UPDATED), draft = draft, id = Tid("d1"), updatedAt = Datetime(UPDATED))

    private fun onePost(
        threadgateAllow: List<DraftThreadgateAllowUnion>? = null,
        postgate: List<DraftPostgateEmbeddingRulesUnion>? = null,
    ) = Draft(posts = listOf(DraftPost(text = "t")), threadgateAllow = threadgateAllow, postgateEmbeddingRules = postgate)

    private fun image(
        name: String,
        alt: String? = null,
    ) = DraftEmbedImage(alt = alt, localRef = DraftEmbedLocalRef(name))

    private fun otherDeviceDraft() =
        Draft(
            deviceId = "dev-other",
            deviceName = "Google Pixel 8",
            posts =
                listOf(
                    DraftPost(
                        text = "t",
                        embedImages = listOf(image("x.jpg")),
                        embedVideos =
                            listOf(
                                DraftEmbedVideo(
                                    alt = "clip",
                                    captions = listOf(DraftEmbedCaption(content = "WEBVTT", lang = Language("en"))),
                                    localRef = DraftEmbedLocalRef("v.mp4"),
                                ),
                            ),
                    ),
                ),
        )

    private fun content(
        text: String = "t",
        langs: List<String>? = null,
        audience: PostAudience = PostAudience.DEFAULT,
        quote: StrongRef? = null,
        linkUri: String? = null,
    ) = DraftContent(
        posts = persistentListOf(DraftPostContent(text = text, quote = quote, linkUri = linkUri, origin = 0)),
        langs = langs?.toImmutableList(),
        audience = audience,
    )

    private companion object {
        const val OURS = "dev-ours"
        const val UPDATED = "2026-11-29T12:00:00Z"
        const val LINK = "https://example.com/article"
        val DEVICE = DeviceIdentity(id = OURS, name = "Google Pixel 9 Pro Fold")
        val QUOTE = StrongRef(cid = Cid("bafyquote"), uri = AtUri("at://did:plc:a/app.bsky.feed.post/q1"))
    }
}

private typealias WireUri = io.github.kikin81.atproto.runtime.Uri
