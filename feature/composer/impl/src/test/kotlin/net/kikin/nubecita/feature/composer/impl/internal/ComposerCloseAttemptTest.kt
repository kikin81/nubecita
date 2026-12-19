package net.kikin.nubecita.feature.composer.impl.internal

import android.net.Uri
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.feature.composer.impl.state.ComposerPostState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import net.kikin.nubecita.feature.composer.impl.state.ComposerVideo
import net.kikin.nubecita.feature.composer.impl.state.RestoredLink
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Truth-table coverage for [composerCloseAttempt]. The gate's three
 * branches translate directly into bd `nubecita-wtq.8`'s acceptance:
 *
 * - "back-press ignored entirely while Submitting" → [ComposerCloseAction.Swallow]
 * - "confirmation appears for non-empty draft"     → [ComposerCloseAction.ShowDiscardDialog]
 * - "Empty draft back-press skips the confirmation" → [ComposerCloseAction.NavigateBack]
 *
 * The submitting branch is asserted at both `hasContent = true` and
 * `hasContent = false` because the precedence ordering matters: the
 * spec requires submit to win even with unsent text in the field.
 */
internal class ComposerCloseAttemptTest {
    @Test
    fun `busy + hasContent — Swallow (busy precedence wins over content)`() {
        assertEquals(
            ComposerCloseAction.Swallow,
            composerCloseAttempt(hasContent = true, isBusy = true, isUnchangedDraft = false),
        )
    }

    @Test
    fun `busy + empty — Swallow`() {
        assertEquals(
            ComposerCloseAction.Swallow,
            composerCloseAttempt(hasContent = false, isBusy = true, isUnchangedDraft = false),
        )
    }

    @Test
    fun `busy + unchanged draft — Swallow (busy wins over everything)`() {
        assertEquals(
            ComposerCloseAction.Swallow,
            composerCloseAttempt(hasContent = true, isBusy = true, isUnchangedDraft = true),
        )
    }

    @Test
    fun `not busy + hasContent — ShowDiscardDialog`() {
        assertEquals(
            ComposerCloseAction.ShowDiscardDialog,
            composerCloseAttempt(hasContent = true, isBusy = false, isUnchangedDraft = false),
        )
    }

    @Test
    fun `not busy + unchanged draft — NavigateBack (nothing would be lost)`() {
        assertEquals(
            ComposerCloseAction.NavigateBack,
            composerCloseAttempt(hasContent = true, isBusy = false, isUnchangedDraft = true),
        )
    }

    @Test
    fun `not busy + empty — NavigateBack (no confirmation needed)`() {
        assertEquals(
            ComposerCloseAction.NavigateBack,
            composerCloseAttempt(hasContent = false, isBusy = false, isUnchangedDraft = false),
        )
    }

    @Test
    fun `content is text, images, a gif or a video`() {
        assertEquals(false, ComposerState().hasContentToLose { "  " })
        assertEquals(true, ComposerState().hasContentToLose { "hi" })
        assertEquals(true, ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", attachments = persistentListOf(ComposerAttachment(uri = mockk<Uri>(), mimeType = "image/jpeg"))))).hasContentToLose { "" })
        assertEquals(true, ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", video = ComposerVideo(uri = mockk<Uri>())))).hasContentToLose { "" })
    }

    @Test
    fun `a gif that came with a draft is content`() {
        val state = ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", restoredLink = RestoredLink("https://static.klipy.com/wave.gif", isGif = true))))

        assertEquals(true, state.hasContentToLose { "" })
    }

    @Test
    fun `a quote or a link on its own is not content`() {
        // Unchanged rule: a composer holding only a quote or a link card closes without asking.
        assertEquals(false, ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", quotePostUri = "at://did:plc:a/app.bsky.feed.post/q"))).hasContentToLose { "" })
        assertEquals(false, ComposerState(posts = persistentListOf(ComposerPostState(id = "p1", restoredLink = RestoredLink("https://example.com", isGif = false)))).hasContentToLose { "" })
    }
}
