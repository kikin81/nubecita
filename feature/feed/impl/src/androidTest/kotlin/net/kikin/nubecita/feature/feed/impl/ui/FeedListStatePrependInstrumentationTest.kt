package net.kikin.nubecita.feature.feed.impl.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * What a page loaded above the reader makes the feed's list compose.
 *
 * Every row composed reads its item, and Paging takes the last one read for the
 * reader's place. A list that composes the whole inserted page therefore gets
 * its next reload placed around the top of the feed instead of around the
 * reader, and jumps to other posts (nubecita-u39v).
 */
class FeedListStatePrependInstrumentationTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun rowsInsertedAboveTheReader_areNotAllComposed() {
        var rows by mutableStateOf((PAGE until PAGE * 3).toList())
        val composed = mutableSetOf<Int>()
        lateinit var state: FeedListState
        composeTestRule.setContent {
            state = rememberFeedListState()
            LazyColumn(state = state.lazyListState) {
                items(rows, key = { it }) { row ->
                    composed += row
                    Text("row $row", Modifier.fillMaxWidth().height(ROW_HEIGHT))
                }
            }
        }
        composeTestRule.runOnIdle { runBlocking { state.lazyListState.scrollBy(SMALL_SCROLL_PX) } }
        composeTestRule.waitForIdle()
        composed.clear()

        composeTestRule.runOnIdle { rows = (0 until PAGE * 3).toList() }
        composeTestRule.waitForIdle()

        // Still on the same row, with the inserted page above it.
        assertEquals(PAGE, state.lazyListState.firstVisibleItemIndex)
        val inserted = composed.filter { it < PAGE }
        assertTrue("composed ${inserted.size} of the $PAGE rows inserted above: $inserted", inserted.size <= 1)
    }

    private companion object {
        const val PAGE = 25
        const val SMALL_SCROLL_PX = 20f
        val ROW_HEIGHT = 120.dp
    }
}
