package net.kikin.nubecita.shell

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Regression test for nubecita-3aa1.7: a desktop window restored from 1380dp to
 * 700dp kept the 440dp list and left a detail pane about 180dp wide.
 *
 * At 700dp the divider's only anchor is the even split. The expansion state swaps
 * its 440dp anchor for that one only after the scaffold has measured at the new
 * width, and does not move the divider, so the panes must be checked after the
 * width change, in a real scaffold driven by [rememberListDetailPaneExpansionState].
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RunWith(AndroidJUnit4::class)
class ListDetailPaneExpansionTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun directJumpIntoMediumWidth_endsOnTheEvenSplit() {
        var width by mutableStateOf(1380.dp)
        composeTestRule.setContent {
            Box(Modifier.requiredWidth(width).fillMaxHeight()) {
                val state = rememberListDetailPaneExpansionState(width)
                ListDetailPaneScaffold(
                    directive = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2),
                    value =
                        ThreePaneScaffoldValue(
                            primary = PaneAdaptedValue.Expanded,
                            secondary = PaneAdaptedValue.Expanded,
                            tertiary = PaneAdaptedValue.Hidden,
                        ),
                    listPane = { AnimatedPane { Box(Modifier.fillMaxSize().testTag(LIST)) } },
                    detailPane = { AnimatedPane { Box(Modifier.fillMaxSize().testTag(DETAIL)) } },
                    paneExpansionState = state,
                    paneExpansionDragHandle = { expansionState ->
                        val interactionSource = remember { MutableInteractionSource() }
                        VerticalDragHandle(
                            modifier =
                                Modifier.paneExpansionDraggable(
                                    state = expansionState,
                                    minTouchTargetSize = 48.dp,
                                    interactionSource = interactionSource,
                                ),
                            interactionSource = interactionSource,
                        )
                    },
                )
            }
        }
        composeTestRule.waitForIdle()
        // The 440dp list the large window starts on.
        assertEquals(440f, widthDp(LIST), 2f)

        width = 700.dp
        composeTestRule.waitForIdle()

        val list = widthDp(LIST)
        val detail = widthDp(DETAIL)
        assertTrue("list $list dp, detail $detail dp: not an even split", abs(list - detail) < 2f)
    }

    private fun widthDp(tag: String): Float {
        val node = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.size.width / node.layoutInfo.density.density
    }
}

private const val LIST = "list"
private const val DETAIL = "detail"
