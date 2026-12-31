package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class OffHingeTest {
    // A 1840px-tall window with a 20px hinge across its middle.
    private fun top(height: Float) = offHingeTop(height = height, hingeTop = 910f, hingeBottom = 930f, windowTop = 0f, windowBottom = 1840f)

    @Test
    fun `a dialog that fits above the hinge is centred in the upper half`() {
        assertEquals(305f, top(300f))
    }

    @Test
    fun `a dialog exactly as tall as the upper half fills it`() {
        assertEquals(0f, top(910f))
    }

    @Test
    fun `a dialog too tall for the upper half goes below the hinge`() {
        val windowTop = 100f
        // 810px above, 910px below.
        val y = offHingeTop(height = 850f, hingeTop = 910f, hingeBottom = 930f, windowTop = windowTop, windowBottom = 1840f)
        assertEquals(960f, y)
    }

    @Test
    fun `a dialog that fits on neither side is left alone`() {
        assertNull(top(1000f))
    }

    @Test
    fun `the popup position centres on its anchor away from tabletop`() {
        val position =
            OffHingePopupPositionProvider(hingeBounds = null).calculatePosition(
                anchorBounds = IntRect(0, 0, 1000, 1840),
                windowSize = IntSize(1000, 1840),
                layoutDirection = LayoutDirection.Ltr,
                popupContentSize = IntSize(600, 300),
            )
        assertEquals(IntOffset(200, 770), position)
    }

    @Test
    fun `the popup position keeps its horizontal centre and moves above the hinge`() {
        val position =
            OffHingePopupPositionProvider(hingeBounds = Rect(0f, 910f, 1000f, 930f)).calculatePosition(
                anchorBounds = IntRect(100, 200, 900, 1600),
                windowSize = IntSize(1000, 1840),
                layoutDirection = LayoutDirection.Ltr,
                popupContentSize = IntSize(600, 300),
            )
        assertEquals(IntOffset(200, 305), position)
    }

    @Test
    fun `a dialog card gets the half above a horizontal hinge`() {
        val insets = insetsOffHinge(hingeBounds = Rect(0f, 910f, 1000f, 930f), windowSize = IntSize(1000, 1840))
        assertEquals(930, insets.getBottom(density))
        assertEquals(0, insets.getTop(density))
    }

    @Test
    fun `a dialog card keeps the whole window without a hinge`() {
        assertEquals(0, insetsOffHinge(hingeBounds = null, windowSize = IntSize(1000, 1840)).getBottom(density))
    }

    @Test
    fun `a hinge outside the window takes nothing from the card`() {
        // Split screen: the window lies wholly above or below the fold.
        assertEquals(0, insetsOffHinge(hingeBounds = Rect(0f, 910f, 1000f, 910f), windowSize = IntSize(1000, 900)).getBottom(density))
        assertEquals(0, insetsOffHinge(hingeBounds = Rect(0f, -10f, 1000f, 0f), windowSize = IntSize(1000, 900)).getBottom(density))
    }

    @Test
    fun `a dialog card gets the half to the right of a vertical hinge`() {
        val insets = insetsOffHinge(hingeBounds = Rect(980f, 0f, 1020f, 1500f), windowSize = IntSize(2000, 1500))
        assertEquals(1020, insets.getLeft(density, LayoutDirection.Ltr))
        assertEquals(0, insets.getRight(density, LayoutDirection.Ltr))
        assertEquals(0, insets.getBottom(density))
    }

    @Test
    fun `a fold without a width splits the window in two halves`() {
        // The hinge of a book-style foldable is a line.
        val insets = insetsOffHinge(hingeBounds = Rect(1000f, 0f, 1000f, 1500f), windowSize = IntSize(2000, 1500))
        assertEquals(1000, insets.getLeft(density, LayoutDirection.Ltr))
    }

    @Test
    fun `a card takes the other side when the hinge leaves its own too small`() {
        // A freeform window that the fold crosses near its edge.
        val right = insetsOffHinge(hingeBounds = Rect(1800f, 0f, 1800f, 1500f), windowSize = IntSize(2000, 1500))
        assertEquals(0, right.getLeft(density, LayoutDirection.Ltr))
        assertEquals(200, right.getRight(density, LayoutDirection.Ltr))
        val top = insetsOffHinge(hingeBounds = Rect(0f, 200f, 1000f, 200f), windowSize = IntSize(1000, 1840))
        assertEquals(200, top.getTop(density))
        assertEquals(0, top.getBottom(density))
    }

    @Test
    fun `the popup position moves to the right of a vertical hinge and keeps its vertical centre`() {
        val position =
            OffHingePopupPositionProvider(hingeBounds = Rect(1000f, 0f, 1000f, 1500f)).calculatePosition(
                anchorBounds = IntRect(0, 0, 2000, 1500),
                windowSize = IntSize(2000, 1500),
                layoutDirection = LayoutDirection.Ltr,
                popupContentSize = IntSize(600, 300),
            )
        assertEquals(IntOffset(1200, 600), position)
    }

    @Test
    fun `a dialog may be as large as the larger side of the hinge`() {
        val book = Rect(900f, 0f, 1000f, 1500f)
        assertEquals(Size(1000f, 1500f), largestSideOfHinge(book, IntSize(2000, 1500)))
        val tabletop = Rect(0f, 1000f, 1500f, 1100f)
        assertEquals(Size(1500f, 1000f), largestSideOfHinge(tabletop, IntSize(1500, 2000)))
    }

    @Test
    fun `a sheet stays on the flat half in tabletop posture unless it needs the keyboard`() {
        val hinge = Rect(0f, 900f, 1000f, 940f)
        val window = IntSize(1000, 1840)
        assertEquals(940, sheetInsetsOffHinge(hinge, window, hasTextField = false).getTop(density))
        assertEquals(0, sheetInsetsOffHinge(hinge, window, hasTextField = false).getBottom(density))
        assertEquals(0, sheetInsetsOffHinge(hinge, window, hasTextField = true).getTop(density))
    }

    @Test
    fun `a sheet takes the right page of a book, with a text field too`() {
        val hinge = Rect(1000f, 0f, 1000f, 1500f)
        val insets = sheetInsetsOffHinge(hinge, IntSize(2000, 1500), hasTextField = true)
        assertEquals(1000, insets.getLeft(density, LayoutDirection.Ltr))
        assertEquals(0, insets.getTop(density))
    }

    @Test
    fun `a sheet ignores a fold that leaves too little below it`() {
        // A freeform window that the fold crosses near its bottom.
        val insets = sheetInsetsOffHinge(Rect(0f, 900f, 1000f, 900f), IntSize(1000, 1000), hasTextField = false)
        assertEquals(0, insets.getTop(density))
    }

    private val density = Density(1f)
}
