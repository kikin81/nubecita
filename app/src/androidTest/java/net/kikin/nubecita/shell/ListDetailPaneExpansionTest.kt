package net.kikin.nubecita.shell

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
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

    /**
     * Book posture (nubecita-96l4.2.2): the panes meet at the fold, which is not the middle
     * of the scaffold because the navigation rail takes a side of the window. Flattening the
     * device brings the user's own divider position back.
     */
    @Test
    fun bookPosture_splitsAtTheFold_andGivesTheDividerBack() {
        var isBook by mutableStateOf(false)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val fold = with(density) { FOLD.roundToPx().toFloat() }
            Box(Modifier.requiredWidth(1000.dp).wrapContentWidth(Alignment.Start, unbounded = true).fillMaxHeight()) {
                val state = rememberListDetailPaneExpansionState(1000.dp, splitsAtHinge = isBook)
                LaunchedEffect(Unit) { state.animateTo(PaneExpansionAnchor.Offset.fromStart(360.dp)) }
                Box(Modifier.requiredWidth(1000.dp).fillMaxHeight().onPlaced { left = it.positionInWindow().x }) {
                    ListDetailPaneScaffold(
                        directive =
                            PaneScaffoldDirective.Default.copy(
                                maxHorizontalPartitions = 2,
                                excludedBounds = if (isBook) listOf(Rect(left + fold, 0f, left + fold, 4000f)) else emptyList(),
                            ),
                        value =
                            ThreePaneScaffoldValue(
                                primary = PaneAdaptedValue.Expanded,
                                secondary = PaneAdaptedValue.Expanded,
                                tertiary = PaneAdaptedValue.Hidden,
                            ),
                        listPane = { AnimatedPane { Box(Modifier.fillMaxSize().testTag(LIST)) } },
                        detailPane = { AnimatedPane { Box(Modifier.fillMaxSize().testTag(DETAIL)) } },
                        paneExpansionState = state,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertEquals(360f, widthDp(LIST), 14f)

        isBook = true
        composeTestRule.waitForIdle()
        assertEquals("the list ends at the fold", FOLD.value, widthDp(LIST), 1f)

        isBook = false
        composeTestRule.waitForIdle()
        assertEquals("the divider is back where it was", 360f, widthDp(LIST), 14f)
    }

    private var left by mutableFloatStateOf(0f)

    private fun widthDp(tag: String): Float {
        val node = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode()
        return node.size.width / node.layoutInfo.density.density
    }
}

private const val LIST = "list"
private const val DETAIL = "detail"
private val FOLD = 420.dp
