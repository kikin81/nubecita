package net.kikin.nubecita.designsystem.adaptive

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

/**
 * [keepScrollAnchorOnResize] against a real `LazyColumn` whose host is resized
 * the way a rotation, a fold or a desktop window resize resizes a screen
 * (nubecita-3aa1.6). Each test does a round trip and asserts the topmost row,
 * which is what a reader sees.
 *
 * `ForcedSize` measures its content with fixed constraints, so the full-size
 * `Box` under it is what lets the inner list box really take the size under
 * test.
 */
class KeepScrollAnchorOnResizeTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * The thread pane: rows whose height follows the width (a post with an
     * image). The reader is three quarters into row 1; at half the width the
     * row is half as tall and the old pixel offset runs past it. Without the
     * modifier the list slides to row 2 and stays there after widening again.
     */
    @Test
    fun rowsThatShrinkWithTheWidth_keepTheTopmostRowAcrossANarrowRoundTrip() {
        val state = LazyListState()
        var width by mutableStateOf(300.dp)
        composeTestRule.setContent {
            Harness(state = state, width = width, height = 400.dp) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f))
            }
        }
        val rowPx =
            composeTestRule.runOnIdle {
                state.layoutInfo.visibleItemsInfo
                    .first()
                    .size
            }
        composeTestRule.runOnIdle { state.requestScrollToItem(1, rowPx * 3 / 4) }
        composeTestRule.waitForIdle()
        assertEquals("starting row", 1, composeTestRule.runOnIdle { state.firstVisibleItemIndex })

        composeTestRule.runOnIdle { width = 150.dp }
        composeTestRule.waitForIdle()
        val narrow = composeTestRule.runOnIdle { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
        assertEquals("topmost row at half the width ($narrow)", 1, narrow.first)

        composeTestRule.runOnIdle { width = 300.dp }
        composeTestRule.waitForIdle()
        val wide = composeTestRule.runOnIdle { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
        assertEquals("topmost row after widening again ($wide)", 1, wide.first)
        assertEquals("offset into it after widening again", (rowPx * 3 / 4).toDouble(), wide.second.toDouble(), 2.0)
    }

    /**
     * Notifications at the end of a short list: rotating to a taller window
     * makes the list start on an earlier row (it cannot show blank space under
     * its last row). Without the modifier, rotating back keeps the earlier row,
     * so the reader is no longer at the end.
     */
    @Test
    fun listAtItsEnd_isAtItsEndAgainAfterATallerRoundTrip() {
        val state = LazyListState()
        var height by mutableStateOf(300.dp)
        composeTestRule.setContent {
            Harness(state = state, width = 300.dp, height = height) {
                Box(Modifier.fillMaxWidth().height(100.dp))
            }
        }
        composeTestRule.runOnIdle { state.requestScrollToItem(ROWS - 1) }
        composeTestRule.waitForIdle()
        val atEnd = composeTestRule.runOnIdle { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
        assertFalse("the list is at its end", composeTestRule.runOnIdle { state.canScrollForward })

        composeTestRule.runOnIdle { height = 500.dp }
        composeTestRule.waitForIdle()
        assertFalse("still at its end when taller", composeTestRule.runOnIdle { state.canScrollForward })

        composeTestRule.runOnIdle { height = 300.dp }
        composeTestRule.waitForIdle()
        val back = composeTestRule.runOnIdle { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
        assertEquals("topmost row after the round trip", atEnd, back)
        assertFalse("at its end again", composeTestRule.runOnIdle { state.canScrollForward })
    }

    @Composable
    private fun Harness(
        state: LazyListState,
        width: Dp,
        height: Dp,
        row: @Composable () -> Unit,
    ) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(600.dp, 800.dp))) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                Box(Modifier.size(width, height)) {
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize().keepScrollAnchorOnResize(state)) {
                        items(ROWS) { row() }
                    }
                }
            }
        }
    }

    private companion object {
        const val ROWS = 10
    }
}
