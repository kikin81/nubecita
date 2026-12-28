package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FloatingPhotoTest {
    @Test
    fun `the controls are on the photo, not on the empty panel around it`() {
        assertEquals(IntRect(50, 0, 950, 600), controls(aspectRatio = 1.5f))
        assertEquals(IntRect(0, 175, 1000, 425), controls(aspectRatio = 4f))
    }

    @Test
    fun `a narrow photo still leaves room for the controls`() {
        assertEquals(IntRect(320, 0, 680, 600), controls(aspectRatio = 0.5f))
    }

    @Test
    fun `the controls never leave a panel narrower than they like`() {
        assertEquals(IntRect(0, 0, 300, 600), controls(aspectRatio = 0.4f, panel = IntSize(300, 600)))
    }

    @Test
    fun `an unknown or broken shape takes the whole panel`() {
        listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach {
            assertEquals(IntRect(0, 0, 1000, 600), controls(aspectRatio = it))
        }
    }

    @Test
    fun `a zoomed photo has the controls on the part that shows`() {
        assertEquals(IntRect(100, 0, 900, 600), controls(aspectRatio = 0.7f, zoomedPhoto = Rect(100f, -200f, 900f, 940f)))
        assertEquals(IntRect(0, 0, 1000, 600), controls(aspectRatio = 1.5f, zoomedPhoto = Rect(-500f, -300f, 1600f, 1100f)))
    }

    @Test
    fun `a narrow zoomed photo at the side keeps the controls in the panel`() {
        assertEquals(IntRect(640, 0, 1000, 600), controls(aspectRatio = 0.3f, zoomedPhoto = Rect(800f, -100f, 1040f, 700f)))
    }

    @Test
    fun `the controls glide from one photo to the next as the page turns`() {
        val ratios = listOf(1.5f, 0.75f)

        fun at(position: Float) = chromeBounds(position, ratios::getOrNull, PANEL, minWidth = 360)

        assertEquals(IntRect(50, 0, 950, 600), at(0f))
        assertEquals(IntRect(163, 0, 838, 600), at(0.5f))
        assertEquals(IntRect(275, 0, 725, 600), at(1f))
    }

    @Test
    fun `a tap beside the photo turns to the neighbour on that side`() {
        assertEquals(0, tapPage(x = 40f))
        assertEquals(2, tapPage(x = 960f))
    }

    @Test
    fun `a tap on the photo is not for a neighbour`() {
        assertNull(tapPage(x = 60f))
        assertNull(tapPage(x = 500f))
        assertNull(tapPage(x = 940f))
    }

    @Test
    fun `a tap beside the first or last photo turns nothing where there is no neighbour`() {
        assertNull(tapPage(x = 40f, currentPage = 0))
        assertNull(tapPage(x = 960f, currentPage = 2))
    }

    @Test
    fun `right to left, the next photo is on the left`() {
        assertEquals(2, tapPage(x = 40f, isRtl = true))
        assertEquals(0, tapPage(x = 960f, isRtl = true))
    }

    @Test
    fun `the neighbours are gone by the time the page turns and back when it has`() {
        assertEquals(1f, neighbourAlpha(pageOffset = 0f))
        assertEquals(0.5f, neighbourAlpha(pageOffset = 0.25f))
        assertEquals(0f, neighbourAlpha(pageOffset = 0.5f))
        assertEquals(0f, neighbourAlpha(pageOffset = -0.5f))
    }

    @Test
    fun `a zoomed photo has no neighbours beside it`() {
        assertFalse(FloatingPhotoState().apply { isAtMinZoom = false }.showsNeighbours)
    }

    @Test
    fun `the comments take the place of the neighbours`() {
        assertTrue(FloatingPhotoState().showsNeighbours)
        assertFalse(FloatingPhotoState().apply { isCommentsOpen = true }.showsNeighbours)
    }

    private fun controls(
        aspectRatio: Float?,
        panel: IntSize = PANEL,
        zoomedPhoto: Rect? = null,
    ) = chromeBounds(zoomedPhoto, aspectRatio, panel, minWidth = 360)

    /** The photo is 900 wide in a panel of 1000: 50 are free on either side. */
    private fun tapPage(
        x: Float,
        currentPage: Int = 1,
        isRtl: Boolean = false,
    ) = neighbourPageAt(tapX = x, aspectRatio = 1.5f, panel = PANEL, currentPage = currentPage, pageCount = 3, isRtl = isRtl)

    private companion object {
        val PANEL = IntSize(1000, 600)
    }
}
