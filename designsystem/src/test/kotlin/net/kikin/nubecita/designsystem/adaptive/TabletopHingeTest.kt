package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TabletopHingeTest {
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
        val insets = insetsOffHinge(hingeBounds = Rect(0f, 910f, 1000f, 930f), windowHeight = 1840)
        assertEquals(930, insets.getBottom(density))
        assertEquals(0, insets.getTop(density))
    }

    @Test
    fun `a dialog card keeps the whole window without a hinge`() {
        assertEquals(0, insetsOffHinge(hingeBounds = null, windowHeight = 1840).getBottom(density))
    }

    @Test
    fun `a hinge outside the window takes nothing from the card`() {
        // Split screen: the window lies wholly above or below the fold.
        assertEquals(0, insetsOffHinge(hingeBounds = Rect(0f, 910f, 1000f, 910f), windowHeight = 900).getBottom(density))
        assertEquals(0, insetsOffHinge(hingeBounds = Rect(0f, -10f, 1000f, 0f), windowHeight = 900).getBottom(density))
    }

    private val density = Density(1f)
}
