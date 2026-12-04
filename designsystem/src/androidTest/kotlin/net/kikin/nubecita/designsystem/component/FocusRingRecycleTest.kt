package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.time.Instant

/**
 * A post whose author line holds keyboard focus leaves the list while focused (a mute
 * removes it, a refresh replaces the items). No other post may then draw the ring: not the
 * post that takes its slot, and not the posts that reuse its modifier nodes as the list
 * scrolls.
 *
 * Measured the same way as [PostCardFocusRingTest]: the pixel 3dp above an author line sits
 * in the ring's stroke when it is drawn.
 */
class FocusRingRecycleTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModeManager: InputModeManager
    private lateinit var listState: LazyListState
    private var ringColor = Color.Unspecified
    private val posts = mutableStateListOf<PostUi>().apply { addAll(List(POST_COUNT) { post(it) }) }

    @Test
    fun focusedPostRemoved_noOtherPostDrawsTheRing() {
        focusFirstAuthorLine()
        composeTestRule.runOnIdle { posts.removeAt(0) }
        composeTestRule.waitForIdle()
        assertNoRingWhileScrolling("after the focused post is removed", firstIndex = 0)
    }

    @Test
    fun itemsReplacedWhileFocused_noPostDrawsTheRing() {
        focusFirstAuthorLine()
        // A refresh: every item is new, keyed differently, and reuses the old items' nodes.
        composeTestRule.runOnIdle {
            posts.clear()
            posts.addAll(List(POST_COUNT) { post(it + POST_COUNT) })
        }
        composeTestRule.waitForIdle()
        assertNoRingWhileScrolling("after the items are replaced", firstIndex = POST_COUNT)
    }

    @Test
    fun focusedPostReplacedInItsSlot_noOtherPostDrawsTheRing() {
        focusFirstAuthorLine()
        composeTestRule.runOnIdle { posts.removeAt(0) }
        composeTestRule.runOnIdle { posts.add(0, post(POST_COUNT * 2)) }
        composeTestRule.waitForIdle()
        assertNoRingWhileScrolling("after the focused post is replaced in its slot", firstIndex = 1)
    }

    private fun focusFirstAuthorLine() {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                inputModeManager = LocalInputModeManager.current
                ringColor = MaterialTheme.colorScheme.secondary
                listState = rememberLazyListState()
                Box(modifier = Modifier.width(400.dp).height(600.dp)) {
                    LazyColumn(state = listState) {
                        items(posts, key = { it.id }, contentType = { "post" }) { PostCard(post = it) }
                    }
                }
            }
        }
        composeTestRule.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        composeTestRule.onNodeWithText(name(0)).requestFocus()
        composeTestRule.onNodeWithText(name(0)).assertIsFocused()
        assertTrue("the focused author line draws the ring", ringPixelMatches(name(0), composeTestRule.onRoot().captureToImage().toPixelMap()))
    }

    /** Checks the posts on screen now, then scrolls through the list so reused nodes come on screen too. */
    private fun assertNoRingWhileScrolling(
        moment: String,
        firstIndex: Int,
    ) {
        assertNoRing(moment, firstIndex)
        for (index in 2 until posts.size - 1 step 2) {
            composeTestRule.runOnIdle { listState.requestScrollToItem(index) }
            composeTestRule.waitForIdle()
            assertNoRing("$moment, scrolled to item $index", firstIndex)
        }
    }

    private fun assertNoRing(
        moment: String,
        firstIndex: Int,
    ) {
        val image = composeTestRule.onRoot().captureToImage().toPixelMap()
        val ringed = (firstIndex..POST_COUNT * 2).filter { it != 0 && ringPixelMatches(name(it), image) }
        assertTrue("$moment, no author line may draw a ring; drawn on: $ringed", ringed.isEmpty())
    }

    /** True if [author]'s line is on screen and the pixel 3dp above it is the ring's colour. */
    private fun ringPixelMatches(
        author: String,
        root: PixelMap,
    ): Boolean {
        if (composeTestRule.onAllNodesWithText(author).fetchSemanticsNodes().isEmpty()) return false
        val line = composeTestRule.onNodeWithText(author).getUnclippedBoundsInRoot()
        // A node the list has composed but not placed (prefetched, or kept for reuse) has no bounds.
        if (!line.top.isSpecified || !line.left.isSpecified || !line.right.isSpecified) return false
        val (x, y) =
            with(composeTestRule.density) {
                ((line.left + line.right) / 2).roundToPx() to (line.top - 3.dp).roundToPx()
            }
        if (y !in 0 until root.height || x !in 0 until root.width) return false
        val pixel = root[x, y]
        return abs(pixel.red - ringColor.red) < TOLERANCE &&
            abs(pixel.green - ringColor.green) < TOLERANCE &&
            abs(pixel.blue - ringColor.blue) < TOLERANCE
    }

    private companion object {
        const val POST_COUNT = 24
        const val TOLERANCE = 0.08f

        fun name(index: Int) = "Author $index"

        fun post(index: Int) =
            PostUi(
                id = "at://did:plc:author$index/app.bsky.feed.post/recycle",
                cid = "bafyreirecyclecid$index",
                author = AuthorUi(did = "did:plc:author$index", handle = "author$index.bsky.social", displayName = name(index), avatarUrl = null),
                createdAt = Instant.parse("2025-10-15T12:00:00Z"),
                text = "Post $index, in a list whose items are recycled.",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
