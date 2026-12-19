package net.kikin.nubecita.feature.composer.impl.internal

import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.savedDraftFixture
import net.kikin.nubecita.feature.composer.impl.internal.DraftRowLabel.Kind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class DraftRowLabelsTest {
    @Test
    fun `a text-only draft has no labels`() {
        assertEquals(emptyList<DraftRowLabel>(), savedDraftFixture().rowLabels())
    }

    @Test
    fun `images on this device show how many are here`() {
        val draft = savedDraftFixture(media = DraftMedia.OnThisDevice(imageCount = 3, missingCount = 1))

        assertEquals(listOf(DraftRowLabel(Kind.Images, count = 3)), draft.rowLabels())
    }

    @Test
    fun `images that are all missing add no label`() {
        val draft = savedDraftFixture(media = DraftMedia.OnThisDevice(imageCount = 0, missingCount = 2))

        assertEquals(emptyList<DraftRowLabel>(), draft.rowLabels())
    }

    @Test
    fun `images on another device name the device`() {
        val named = savedDraftFixture(media = DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 0, deviceName = "Google Pixel 8"))
        val unnamed = savedDraftFixture(media = DraftMedia.OnOtherDevice(imageCount = 1, videoCount = 0, deviceName = null))

        assertEquals(listOf(DraftRowLabel(Kind.ImagesElsewhere, count = 2, device = "Google Pixel 8")), named.rowLabels())
        assertEquals(listOf(DraftRowLabel(Kind.ImagesElsewhere, count = 1, device = null)), unnamed.rowLabels())
    }

    @Test
    fun `a video on another device is labelled as a video`() {
        val draft = savedDraftFixture(media = DraftMedia.OnOtherDevice(imageCount = 0, videoCount = 1, deviceName = "Google Pixel 8"))

        assertEquals(listOf(DraftRowLabel(Kind.VideoElsewhere, device = "Google Pixel 8")), draft.rowLabels())
    }

    @Test
    fun `a quote and a link are both listed, media first`() {
        val draft =
            savedDraftFixture(
                hasQuote = true,
                linkUri = "https://example.com/article",
                media = DraftMedia.OnThisDevice(imageCount = 1, missingCount = 0),
            )

        assertEquals(
            listOf(DraftRowLabel(Kind.Images, count = 1), DraftRowLabel(Kind.Quote), DraftRowLabel(Kind.Link)),
            draft.rowLabels(),
        )
    }

    @Test
    fun `a gif link is labelled as a gif`() {
        val draft = savedDraftFixture(linkUri = "https://static.klipy.com/ii/abc/wave.gif?ww=400&hh=300")

        assertEquals(listOf(DraftRowLabel(Kind.Gif)), draft.rowLabels())
    }

    @Test
    fun `a thread draft row shows its post count`() {
        val draft = savedDraftFixture(postCount = 3, hasQuote = true, media = DraftMedia.OnThisDevice(imageCount = 2, missingCount = 0))

        // Informational: the count leads, then what the thread carries.
        assertEquals(
            listOf(DraftRowLabel(Kind.PostCount, count = 3), DraftRowLabel(Kind.Images, count = 2), DraftRowLabel(Kind.Quote)),
            draft.rowLabels(),
        )
        assertEquals(emptyList<DraftRowLabel>(), savedDraftFixture(postCount = 1).rowLabels())
    }

    @Test
    fun `a draft of more than 25 posts shows only why it can't be opened`() {
        val draft = savedDraftFixture(blocker = DraftBlocker.TooManyPosts, postCount = 26, hasQuote = true)

        assertEquals(listOf(DraftRowLabel(Kind.TooManyPosts, count = 26)), draft.rowLabels())
    }

    @Test
    fun `other blocked drafts show only why`() {
        assertEquals(listOf(DraftRowLabel(Kind.ContentWarning)), savedDraftFixture(blocker = DraftBlocker.ContentWarning).rowLabels())
        assertEquals(listOf(DraftRowLabel(Kind.ListReplyRule)), savedDraftFixture(blocker = DraftBlocker.ListReplyRule).rowLabels())
        assertEquals(listOf(DraftRowLabel(Kind.Unreadable)), savedDraftFixture(blocker = DraftBlocker.Unreadable).rowLabels())
    }
}
