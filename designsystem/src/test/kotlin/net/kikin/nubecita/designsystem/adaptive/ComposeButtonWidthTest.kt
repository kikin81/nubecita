package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Compose button's extended / icon-only choice for the Home feed and the
 * You tab. The first two cases pin today's layouts; the rest are the narrow
 * panes of nubecita-3aa1.7.
 */
internal class ComposeButtonWidthTest {
    @Test
    fun `a phone is icon-only at every phone width`() {
        listOf(320.dp, 360.dp, 412.dp, 450.dp, 599.dp).forEach { pane ->
            assertFalse(showsExtendedComposeButton(windowIsAtLeastMedium = false, paneWidth = pane), "$pane")
        }
    }

    @Test
    fun `a tablet list pane keeps the labelled button`() {
        listOf(360.dp, 412.dp, 440.dp, 1200.dp).forEach { pane ->
            assertTrue(showsExtendedComposeButton(windowIsAtLeastMedium = true, paneWidth = pane), "$pane")
        }
    }

    @Test
    fun `a narrow pane of a wide window is icon-only`() {
        // A 600–860dp window splits into two panes beside an 80dp rail: 250–390dp each.
        listOf(250.dp, 260.dp, 290.dp, 310.dp, 359.dp).forEach { pane ->
            assertFalse(showsExtendedComposeButton(windowIsAtLeastMedium = true, paneWidth = pane), "$pane")
        }
    }

    @Test
    fun `an unmeasured pane keeps the window's answer`() {
        assertTrue(showsExtendedComposeButton(windowIsAtLeastMedium = true, paneWidth = Dp.Unspecified))
        assertFalse(showsExtendedComposeButton(windowIsAtLeastMedium = false, paneWidth = Dp.Unspecified))
    }
}
