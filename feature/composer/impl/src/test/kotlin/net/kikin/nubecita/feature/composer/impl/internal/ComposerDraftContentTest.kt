package net.kikin.nubecita.feature.composer.impl.internal

import android.net.Uri
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.LinkPreview
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.ReplyAudience
import net.kikin.nubecita.data.models.KlipyMediaType
import net.kikin.nubecita.data.models.KlipyMediaUi
import net.kikin.nubecita.data.models.toExternalEmbedUri
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideo
import net.kikin.nubecita.feature.composer.impl.state.ExternalLinkStatus
import net.kikin.nubecita.feature.composer.impl.state.QuoteLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.QuotePostUi
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class ComposerDraftContentTest {
    @Test
    fun `text languages and audience are copied`() {
        val audience = PostAudience(reply = ReplyAudience.Nobody, allowQuotes = false)
        val content =
            ComposerState(selectedLangs = persistentListOf("en", "es"), audience = audience).toDraftContent("hello")

        assertEquals("hello", content.posts.single().text)
        assertEquals(0, content.posts.single().origin)
        assertEquals(listOf("en", "es"), content.langs)
        assertEquals(audience, content.audience)
        assertNull(content.posts.single().quote)
        assertNull(content.posts.single().linkUri)
    }

    @Test
    fun `a loaded quote contributes its ref`() {
        val state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", quotePostUri = QUOTE.uri.raw, quotePostLoad = QuoteLoadStatus.Loaded(quotePost(QUOTE)))))

        assertEquals(
            QUOTE,
            state
                .toDraftContent("q")
                .posts
                .single()
                .quote,
        )
    }

    @Test
    fun `a quote still loading is left out of a new draft`() {
        val state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", quotePostUri = QUOTE.uri.raw, quotePostLoad = QuoteLoadStatus.Loading)))

        assertNull(
            state
                .toDraftContent("q")
                .posts
                .single()
                .quote,
        )
    }

    @Test
    fun `a restored quote still loading keeps the draft's ref`() {
        val state =
            ComposerState(
                posts =
                    persistentListOf(
                        ComposerPostState(
                            id = "p1",
                            quotePostUri = QUOTE.uri.raw,
                            quotePostLoad = QuoteLoadStatus.Loading,
                        ),
                    ),
                loadedDraft = draft(quote = QUOTE),
            )

        assertEquals(
            QUOTE,
            state
                .toDraftContent("t")
                .posts
                .single()
                .quote,
        )
    }

    @Test
    fun `a restored quote the user removed is not kept`() {
        val state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", quotePostUri = null, quotePostLoad = null)), loadedDraft = draft(quote = QUOTE))

        assertNull(
            state
                .toDraftContent("t")
                .posts
                .single()
                .quote,
        )
    }

    @Test
    fun `link precedence is gif, restored link, loaded card, loading card`() {
        val preview = LinkPreview(uri = "https://card.example/canonical", title = "T", description = "", imageUrl = null)

        assertEquals(
            GIF.toExternalEmbedUri(),
            ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", pickedGif = GIF, restoredLink = RestoredLink("https://saved.example", isGif = false))))
                .toDraftContent("")
                .posts
                .single()
                .linkUri,
        )
        assertEquals(
            "https://saved.example",
            ComposerState(
                posts =
                    persistentListOf(
                        ComposerPostState(
                            id = "p1",
                            restoredLink = RestoredLink("https://saved.example", isGif = false),
                            externalLink = ExternalLinkStatus.Loaded(preview),
                        ),
                    ),
            ).toDraftContent("").posts.single().linkUri,
        )
        assertEquals(
            preview.uri,
            ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", externalLink = ExternalLinkStatus.Loaded(preview))))
                .toDraftContent("")
                .posts
                .single()
                .linkUri,
        )
        assertEquals(
            "https://loading.example",
            ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", externalLink = ExternalLinkStatus.Loading("https://loading.example"))))
                .toDraftContent("")
                .posts
                .single()
                .linkUri,
        )
        assertNull(
            ComposerState()
                .toDraftContent("")
                .posts
                .single()
                .linkUri,
        )
    }

    @Test
    fun `attachments are copied in order`() {
        val first = ComposerAttachment(uri = mockk<Uri>(), mimeType = "image/jpeg", alt = "one")
        val second = ComposerAttachment(uri = mockk<Uri>(), mimeType = "image/png")

        assertEquals(
            listOf(first, second),
            ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", attachments = persistentListOf(first, second))))
                .toDraftContent("")
                .posts
                .single()
                .attachments,
        )
    }

    @Test
    fun `a freshly loaded draft is unchanged`() {
        val loaded = draft(text = "saved", langs = listOf("en"), quote = QUOTE, linkUri = "https://saved.example")
        val state = stateFor(loaded)

        assertTrue(state.isUnchangedDraft("saved"))
    }

    @Test
    fun `any edit makes it changed`() {
        val loaded = draft(text = "saved", langs = listOf("en"), quote = QUOTE, linkUri = "https://saved.example")
        val state = stateFor(loaded)

        assertFalse(state.isUnchangedDraft("saved!"))
        assertFalse(state.copy(selectedLangs = persistentListOf("es")).isUnchangedDraft("saved"))
        assertFalse(state.copy(audience = PostAudience(ReplyAudience.Nobody, allowQuotes = true)).isUnchangedDraft("saved"))
        assertFalse(state.withActivePost { copy(quotePostUri = null, quotePostLoad = null) }.isUnchangedDraft("saved"))
        assertFalse(state.withActivePost { copy(restoredLink = null) }.isUnchangedDraft("saved"))
        assertFalse(
            state
                .withActivePost { copy(attachments = persistentListOf(ComposerAttachment(uri = mockk<Uri>(), mimeType = "image/jpeg"))) }
                .isUnchangedDraft("saved"),
        )
    }

    @Test
    fun `a newly attached video makes it changed`() {
        // A draft can't hold a video, so the content compares equal; closing
        // must still ask, or the upload is thrown away without a word.
        val loaded = draft(text = "saved")
        val state = stateFor(loaded).withActivePost { copy(video = ComposerVideo(uri = mockk<Uri>())) }

        assertFalse(state.isUnchangedDraft("saved"))
    }

    @Test
    fun `a composer that did not come from a draft is never unchanged`() {
        assertFalse(ComposerState().isUnchangedDraft(""))
        assertFalse(ComposerState().isUnchangedDraft("text"))
    }

    private fun stateFor(loaded: DraftContent) =
        ComposerState(
            posts =
                persistentListOf(
                    ComposerPostState(
                        id = "p1",
                        quotePostUri =
                            loaded.posts
                                .single()
                                .quote
                                ?.uri
                                ?.raw,
                        quotePostLoad =
                            loaded.posts
                                .single()
                                .quote
                                ?.let { QuoteLoadStatus.Loading },
                        restoredLink =
                            loaded.posts
                                .single()
                                .linkUri
                                ?.let { RestoredLink(it, isGif = false) },
                        attachments = loaded.posts.single().attachments,
                    ),
                ),
            selectedLangs = loaded.langs,
            audience = loaded.audience,
            loadedDraft = loaded,
        )

    private fun ComposerState.withActivePost(transform: ComposerPostState.() -> ComposerPostState) = copy(posts = persistentListOf(activePost.transform()))

    private fun draft(
        text: String = "t",
        langs: List<String>? = null,
        quote: StrongRef? = null,
        linkUri: String? = null,
    ) = DraftContent(
        posts = persistentListOf(DraftPostContent(text = text, quote = quote, linkUri = linkUri, origin = 0)),
        langs = langs?.toImmutableList(),
        audience = PostAudience.DEFAULT,
    )

    private fun quotePost(ref: StrongRef) = QuotePostUi(ref = ref, authorHandle = "alice.test", authorDisplayName = "Alice", text = "quoted")

    private companion object {
        val QUOTE = StrongRef(cid = Cid("bafyquote"), uri = AtUri("at://did:plc:alice/app.bsky.feed.post/q1"))
        val GIF =
            KlipyMediaUi(
                slug = "wave",
                title = "Wave",
                blurPreview = null,
                type = KlipyMediaType.GIF,
                previewUrl = "https://static.klipy.com/wave-preview.gif",
                previewWidth = 200,
                previewHeight = 150,
                embedUrl = "https://static.klipy.com/wave.gif",
                embedWidth = 400,
                embedHeight = 300,
                mp4Url = null,
                webpUrl = null,
            )
    }
}
