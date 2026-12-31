package net.kikin.nubecita.shell

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MainSceneStrategyTest {
    @Test
    fun `calculateListDetailDirective in standard compact renders single pane`() {
        val compactAdaptiveInfo =
            WindowAdaptiveInfo(
                windowSizeClass = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(widthDp = 400f, heightDp = 800f),
                windowPosture = Posture(),
            )
        val directive = calculateListDetailDirective(compactAdaptiveInfo)
        assertEquals(1, directive.maxHorizontalPartitions)
    }

    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Test
    fun `calculateListDetailDirective in standard medium renders two panes with 412dp list pane`() {
        val mediumAdaptiveInfo =
            WindowAdaptiveInfo(
                windowSizeClass = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(widthDp = 640f, heightDp = 800f),
                windowPosture = Posture(),
            )
        val directive = calculateListDetailDirective(mediumAdaptiveInfo)
        assertEquals(2, directive.maxHorizontalPartitions)
        assertEquals(412.dp, directive.defaultPanePreferredWidth)
        assertEquals(false, directive.shouldAutoFocusCurrentDestination)
        val base = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(mediumAdaptiveInfo)
        assertEquals(base.horizontalPartitionSpacerSize, directive.horizontalPartitionSpacerSize)
        assertEquals(base.maxVerticalPartitions, directive.maxVerticalPartitions)
        assertEquals(base.verticalPartitionSpacerSize, directive.verticalPartitionSpacerSize)
        assertEquals(base.defaultPanePreferredHeight, directive.defaultPanePreferredHeight)
        assertEquals(base.excludedBounds, directive.excludedBounds)
    }

    @Test
    fun `calculateListDetailDirective in standard expanded renders two panes with 440dp list pane`() {
        val expandedAdaptiveInfo =
            WindowAdaptiveInfo(
                windowSizeClass = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(widthDp = 1024f, heightDp = 768f),
                windowPosture = Posture(),
            )
        val directive = calculateListDetailDirective(expandedAdaptiveInfo)
        assertEquals(2, directive.maxHorizontalPartitions)
        assertEquals(440.dp, directive.defaultPanePreferredWidth)
    }

    @Test
    fun `pane expansion at medium width offers only the even split`() {
        val expansion = calculateListDetailPaneExpansion(640.dp)

        assertEquals(listOf(PaneExpansionAnchor.Proportion(0.5f)), expansion.anchors)
        assertEquals(0, expansion.initialAnchoredIndex)
    }

    @Test
    fun `pane expansion on an unfolded foldable starts even between minimum widths`() {
        val expansion = calculateListDetailPaneExpansion(852.dp)

        assertEquals(
            listOf(
                PaneExpansionAnchor.Offset.fromStart(360.dp),
                PaneExpansionAnchor.Proportion(0.5f),
                PaneExpansionAnchor.Offset.fromEnd(360.dp),
            ),
            expansion.anchors,
        )
        assertEquals(PaneExpansionAnchor.Proportion(0.5f), expansion.anchors[expansion.initialAnchoredIndex])
    }

    @Test
    fun `pane expansion on a large tablet keeps the 440dp list as the start`() {
        val expansion = calculateListDetailPaneExpansion(1280.dp)

        assertEquals(PaneExpansionAnchor.Offset.fromStart(440.dp), expansion.anchors[expansion.initialAnchoredIndex])
        assertEquals(4, expansion.anchors.size)
    }

    @Test
    fun `pane expansion switches from foldable to large-tablet anchors at 1200dp`() {
        assertEquals(3, calculateListDetailPaneExpansion(1199.dp).anchors.size)
        assertEquals(4, calculateListDetailPaneExpansion(1200.dp).anchors.size)
    }

    @Test
    fun `pane expansion keeps the unfolded anchors while folded`() {
        // The expansion state resets a position that is not among the current anchors,
        // so a fold (compact) must keep every anchor the unfolded foldable offers.
        val folded = calculateListDetailPaneExpansion(411.dp)
        assertTrue(folded.anchors.containsAll(calculateListDetailPaneExpansion(852.dp).anchors))
        assertEquals(PaneExpansionAnchor.Proportion(0.5f), folded.anchors[folded.initialAnchoredIndex])
    }

    @Test
    fun `pane expansion keeps the large-window anchors below 600dp`() {
        // A desktop window resized from 1380dp to 560dp and back must come back to the
        // 440dp list, not to the starting anchor of a narrower band (nubecita-3aa1.7).
        val compact = calculateListDetailPaneExpansion(560.dp)
        val large = calculateListDetailPaneExpansion(1380.dp)
        assertTrue(compact.anchors.containsAll(large.anchors))
        assertTrue(compact.anchors.contains(large.anchors[large.initialAnchoredIndex]))
    }

    @Test
    fun `a jump from 1380dp to 700dp moves the divider onto the even split once the state swaps the anchor`() {
        val large = calculateListDetailPaneExpansion(1380.dp)
        val medium = calculateListDetailPaneExpansion(700.dp)
        val list440 = large.anchors[large.initialAnchoredIndex]
        val even = PaneExpansionAnchor.Proportion(0.5f)
        // The 440dp anchor is not offered at 700dp: wait for the state's swap, then move.
        assertNull(anchorToSettleOn(list440, list440, medium.anchors))
        assertEquals(even, anchorToSettleOn(list440, even, medium.anchors))
        // The same for a jump to 1000dp, which offers no 440dp anchor either.
        assertEquals(even, anchorToSettleOn(list440, even, calculateListDetailPaneExpansion(1000.dp).anchors))
    }

    @Test
    fun `a band change that keeps the anchor leaves the divider to the state`() {
        val even = PaneExpansionAnchor.Proportion(0.5f)
        // A position dragged at 1380dp, then a trip below 600dp and back.
        assertNull(anchorToSettleOn(even, even, calculateListDetailPaneExpansion(560.dp).anchors))
        assertNull(anchorToSettleOn(even, even, calculateListDetailPaneExpansion(1380.dp).anchors))
        assertNull(anchorToSettleOn(null, null, calculateListDetailPaneExpansion(1380.dp).anchors))
    }

    @Test
    fun `panes split at the fold of a device held like a book`() {
        assertTrue(panesSplitAtHinge(posture(foldAt = 512f), windowWidth = 1024.dp, density = Density(1f)))
        // 704dp, the narrowest unfolded foldable seen (nubecita-2awr).
        assertTrue(panesSplitAtHinge(posture(foldAt = 352f), windowWidth = 704.dp, density = Density(1f)))
    }

    @Test
    fun `a flat or tabletop device keeps the user's divider`() {
        assertFalse(panesSplitAtHinge(Posture(), windowWidth = 1024.dp, density = Density(1f)))
        assertFalse(panesSplitAtHinge(posture(foldAt = 512f, isSeparating = false), windowWidth = 1024.dp, density = Density(1f)))
    }

    @Test
    fun `a fold near the edge of a window does not squeeze a pane`() {
        assertFalse(panesSplitAtHinge(posture(foldAt = 120f), windowWidth = 900.dp, density = Density(1f)))
        assertFalse(panesSplitAtHinge(posture(foldAt = 800f), windowWidth = 900.dp, density = Density(1f)))
        // Split screen in book posture: the fold is the window's own edge.
        assertFalse(panesSplitAtHinge(posture(foldAt = 512f), windowWidth = 512.dp, density = Density(1f)))
    }

    private fun posture(
        foldAt: Float,
        isSeparating: Boolean = true,
    ) = Posture(
        hingeList =
            listOf(
                HingeInfo(
                    bounds = Rect(foldAt, 0f, foldAt, 768f),
                    isFlat = false,
                    isVertical = true,
                    isSeparating = isSeparating,
                    isOccluding = false,
                ),
            ),
    )
}
