package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.jupiter.api.Assertions.assertEquals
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

    private fun controls(
        aspectRatio: Float?,
        panel: IntSize = PANEL,
        zoomedPhoto: Rect? = null,
    ) = chromeBounds(zoomedPhoto, aspectRatio, panel, minWidth = 360)

    private companion object {
        val PANEL = IntSize(1000, 600)
    }
}
