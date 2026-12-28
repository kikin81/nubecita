package net.kikin.nubecita.feature.mediaviewer.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import net.kikin.nubecita.data.models.ImageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The strip after a move has to look like one that was opened on that photo. */
@RunWith(AndroidJUnit4::class)
class PhotoStripFollowingTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var scope: CoroutineScope
    private lateinit var pagerState: PagerState
    private var opened by mutableIntStateOf(0)

    @Test
    fun turningThePage_onePhotoAtATime_keepsTheOpenOneInItsPlace() = turnsThrough(photoCount = 4, pages = listOf(1, 2, 3, 2, 1, 0))

    @Test
    fun turningThePage_withThreePhotos() = turnsThrough(photoCount = 3, pages = listOf(1, 2, 1, 0))

    @Test
    fun turningThePage_withManyPhotos() = turnsThrough(photoCount = 10, pages = listOf(1, 2, 3, 8, 9, 8, 0))

    @Test
    fun draggingTheStrip_opensThePhotoItStopsAt() {
        show(photoCount = 4)
        var last = 0
        // The strip chooses the photo to stop at by itself; what is open has to be that one.
        listOf(-60, -80, -100, -180, 60, 100, 80, 180, -140, -40, 140).forEach { distance ->
            dragStrip(by = distance.dp)
            val open = pagerState.currentPage
            assertTrue("dragging by $distance from $last went to $open", if (distance < 0) open >= last else open <= last)
            assertIsLaidOutFor(open, photoCount = 4)
            last = open
        }
    }

    private fun turnsThrough(
        photoCount: Int,
        pages: List<Int>,
    ) {
        show(photoCount)
        pages.forEach { page ->
            composeTestRule.runOnIdle { scope.launch { pagerState.animateScrollToPage(page) } }
            composeTestRule.waitForIdle()
            assertIsLaidOutFor(page, photoCount)
        }
    }

    private fun assertIsLaidOutFor(
        page: Int,
        photoCount: Int,
    ) {
        composeTestRule.waitForIdle()
        val moved = left(page)
        composeTestRule.runOnIdle { opened = page }
        composeTestRule.waitForIdle()
        assertEquals("left edge of photo $page of $photoCount", left("fresh", page).value, moved.value, 1f)
    }

    private fun left(page: Int): Dp = left("moved", page)

    private fun left(
        strip: String,
        page: Int,
    ): Dp = composeTestRule.onNodeWithContentDescription("$strip $page").getUnclippedBoundsInRoot().left

    /** Slowly, so that letting go doesn't throw it on to the next. */
    private fun dragStrip(by: Dp) {
        composeTestRule.onNodeWithTag(MOVED_STRIP).performTouchInput {
            down(center)
            // The first bit is only noticed as a drag.
            val slop = viewConfiguration.touchSlop * if (by > 0.dp) 1 else -1
            moveBy(Offset(slop, 0f))
            repeat(20) {
                advanceEventTime(30)
                moveBy(Offset(by.toPx() / 20, 0f))
            }
            repeat(5) {
                advanceEventTime(100)
                move()
            }
            up()
        }
        composeTestRule.waitForIdle()
    }

    private fun show(photoCount: Int) {
        composeTestRule.setContent {
            scope = rememberCoroutineScope()
            pagerState = rememberPagerState { photoCount }
            Column {
                HorizontalPager(pagerState, Modifier.fillMaxWidth().height(100.dp)) { Box(Modifier) }
                PhotoStrip(photos("moved", photoCount), pagerState, Modifier.testTag(MOVED_STRIP))
                key(opened) {
                    PhotoStrip(
                        photos("fresh", photoCount),
                        rememberPagerState(initialPage = opened) { photoCount },
                    )
                }
            }
        }
    }

    private fun photos(
        name: String,
        count: Int,
    ) = List(count) { ImageUi(fullsizeUrl = "", thumbUrl = "", altText = "$name $it", aspectRatio = 1f) }.toImmutableList()

    private companion object {
        const val MOVED_STRIP = "moved_strip"
    }
}
