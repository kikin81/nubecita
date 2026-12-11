package net.kikin.nubecita.feature.feed.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Which page changes count as the reader choosing a feed (nubecita-sssr).
 *
 * A pager measured at zero size and then at its real size again comes back
 * on its last page, without a scroll: the feed host is measured that way for
 * a frame or two when the activity is reopened in a live process. That move
 * is not a choice and must not reach the selection; a swipe is and must.
 */
class FeedPagerSelectionSyncInstrumentationTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val feeds: ImmutableList<PinnedFeedUi> =
        persistentListOf(feed("following", FeedKind.Following), feed("discover", FeedKind.Generator))

    @Test
    fun aPagerThatLosesItsSizeForAFrame_selectsNothingAndStaysOnTheSelectedFeed() {
        val selections = mutableListOf<String>()
        var collapsed by mutableStateOf(false)
        lateinit var pagerState: PagerState
        composeTestRule.setContent {
            pagerState = rememberPagerState(pageCount = { feeds.size })
            Box(modifier = if (collapsed) Modifier.size(0.dp) else Modifier.fillMaxSize()) {
                FeedPager(pagerState, selectedFeedUri = "following", onSelectFeed = { selections += it })
            }
        }
        composeTestRule.waitForIdle()

        collapsed = true
        composeTestRule.waitForIdle()
        collapsed = false
        composeTestRule.waitForIdle()

        assertEquals(emptyList<String>(), selections)
        assertEquals(0, pagerState.currentPage)
        assertEquals(0, pagerState.settledPage)
    }

    @Test
    fun aSwipeToTheNextFeed_selectsIt() {
        val selections = mutableListOf<String>()
        var selected by mutableStateOf("following")
        lateinit var pagerState: PagerState
        composeTestRule.setContent {
            pagerState = rememberPagerState(pageCount = { feeds.size })
            FeedPager(
                pagerState,
                selectedFeedUri = selected,
                onSelectFeed = {
                    selections += it
                    selected = it
                },
            )
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(PAGER).performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        assertEquals(listOf("discover"), selections)
        assertEquals(1, pagerState.settledPage)
    }

    @Test
    fun aSelectionMadeElsewhere_movesThePagerWithoutSelectingAgain() {
        val selections = mutableListOf<String>()
        var selected by mutableStateOf("following")
        lateinit var pagerState: PagerState
        composeTestRule.setContent {
            pagerState = rememberPagerState(pageCount = { feeds.size })
            FeedPager(pagerState, selectedFeedUri = selected, onSelectFeed = { selections += it })
        }
        composeTestRule.waitForIdle()

        selected = "discover"
        composeTestRule.waitForIdle()

        assertEquals(emptyList<String>(), selections)
        assertEquals(1, pagerState.settledPage)
    }

    @Composable
    private fun FeedPager(
        pagerState: PagerState,
        selectedFeedUri: String,
        onSelectFeed: (String) -> Unit,
    ) {
        FeedPagerSelectionSync(
            pagerState = pagerState,
            feeds = feeds,
            selectedFeedUri = selectedFeedUri,
            onSelectFeed = onSelectFeed,
        )
        HorizontalPager(
            state = pagerState,
            key = { page -> feeds[page].uri },
            modifier = Modifier.fillMaxSize().testTag(PAGER),
        ) { page ->
            Text(feeds[page].displayName, modifier = Modifier.fillMaxSize())
        }
    }

    private fun feed(
        uri: String,
        kind: FeedKind,
    ) = PinnedFeedUi(id = uri, uri = uri, kind = kind, displayName = uri, avatarUrl = null)

    private companion object {
        const val PAGER = "pager"
    }
}
