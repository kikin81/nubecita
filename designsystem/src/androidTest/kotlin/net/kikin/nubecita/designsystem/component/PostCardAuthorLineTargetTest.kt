package net.kikin.nubecita.designsystem.component

import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.runtime.Uri
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * The post author line's touch target (T-Touch_Targets): at least 48dp in the accessibility
 * tree — what `uiautomator` and Accessibility Scanner read — with the line's own layout
 * unchanged, and every tap near it still reaching the target under the finger.
 *
 * The author line is ~19dp tall with the body 4dp below. Compose sizes its touch target at
 * 48dp on its own; the tree used to give the bottom of that to the body text (38–40dp on
 * device), and clip its top to the card when the card is partly scrolled off (47.5dp).
 */
class PostCardAuthorLineTargetTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun accessibilityBounds_areAtLeast48dpTall() {
        setCard(post(text = PLAIN_BODY))

        val height = accessibilityHeightOfAuthorLine()
        assertTrue("author line reports $height in the accessibility tree, expected >= 48dp", height >= 48.dp)
    }

    @Test
    fun accessibilityBounds_areAtLeast48dpTall_whenTheCardIsPartlyScrolledOff() {
        composeTestRule.setContent {
            NubecitaTheme {
                // Shorter than the card, so the card is cut off at the bottom: the case where
                // the tree clips the card's children to the card itself.
                LazyColumn(modifier = Modifier.width(CARD_WIDTH).height(160.dp)) {
                    item { PostCard(post = post(text = LONG_BODY)) }
                }
            }
        }

        val height = accessibilityHeightOfAuthorLine()
        assertTrue("author line reports $height in a partly visible card, expected >= 48dp", height >= 48.dp)
    }

    @Test
    fun layout_isTheTextsOwnHeight_andTheBodyStays4dpBelow() {
        setCard(post(text = PLAIN_BODY))

        val line = authorLineBounds()
        val name = composeTestRule.onNodeWithText(AUTHOR_NAME, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val body = composeTestRule.onNodeWithTag(PostCardTestTags.BODY, useUnmergedTree = true).getUnclippedBoundsInRoot()

        // The row is exactly as tall as its tallest text (the display name), so nothing
        // has been added to its layout...
        assertEquals(name.bottom - name.top, line.bottom - line.top)
        // ...and the body sits where it always did, the 4dp spacer below the line.
        assertEquals(4.dp.value, (body.top - line.bottom).value, 0.5f)
    }

    @Test
    fun tapInTheStripAboveTheLine_opensTheAuthor() {
        var author: AuthorUi? = null
        var cardTaps = 0
        setCard(post(text = PLAIN_BODY), onTap = { cardTaps++ }, onAuthorTap = { author = it })

        val line = authorLineBounds()
        // In the card's top padding, outside the line's own bounds but inside its target.
        tapAt(x = line.centerX(), y = line.top - 8.dp)

        assertEquals(AUTHOR, author)
        assertEquals("the card must not open from a tap meant for the author", 0, cardTaps)
    }

    @Test
    fun tapOnThePostTextJustBelowTheTarget_opensThePost() {
        var author: AuthorUi? = null
        var cardTaps = 0
        setCard(post(text = PLAIN_BODY), onTap = { cardTaps++ }, onAuthorTap = { author = it })

        val line = authorLineBounds()
        val center = (line.top + line.bottom) / 2
        // Half of the (up to 50dp) target below the line's centre, plus a margin: on the body.
        tapAt(x = line.centerX(), y = center + 25.dp + 4.dp)

        assertEquals(1, cardTaps)
        assertNull("a tap on the post text below the target must not open the author", author)
    }

    @Test
    fun tapOnALinkInsideTheStripBelowTheLine_opensTheLink() {
        var author: AuthorUi? = null
        var facet: FacetTarget? = null
        var cardTaps = 0
        setCard(
            post(text = LINK_BODY, facets = LINK_FACETS),
            onTap = { cardTaps++ },
            onAuthorTap = { author = it },
            onFacetTap = { facet = it },
        )

        val line = authorLineBounds()
        val body = composeTestRule.onNodeWithTag(PostCardTestTags.BODY, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val linkX = body.left + charCenterX(LINK_CHAR)
        // The first body line's top edge: inside the author line's target, and on the link.
        val y = body.top + 3.dp
        assertTrue("the tap must land inside the author line's target", y < (line.top + line.bottom) / 2 + 24.dp)
        tapAt(x = linkX, y = y)

        assertEquals(FacetTarget.Link(LINK_URI), facet)
        assertNull("the author line must not take a tap that lands on a link", author)
        assertEquals(0, cardTaps)
    }

    private fun setCard(
        post: PostUi,
        onTap: (PostUi) -> Unit = {},
        onAuthorTap: (AuthorUi) -> Unit = {},
        onFacetTap: (FacetTarget) -> Unit = {},
    ) {
        composeTestRule.setContent {
            NubecitaTheme {
                Box(modifier = Modifier.width(CARD_WIDTH)) {
                    PostCard(
                        post = post,
                        callbacks = PostCallbacks(onTap = onTap, onAuthorTap = onAuthorTap, onFacetTap = onFacetTap),
                    )
                }
            }
        }
    }

    /** The author line's clickable: the merged node the display name belongs to. */
    private fun authorLineBounds(): DpRect = composeTestRule.onNodeWithText(AUTHOR_NAME).getUnclippedBoundsInRoot()

    /**
     * The author line's height as the platform accessibility tree reports it: the node info
     * Compose builds for the clickable's semantics id, after its overlap and clipping rules.
     */
    private fun accessibilityHeightOfAuthorLine(): Dp {
        composeTestRule.waitForIdle()
        val node = composeTestRule.onNodeWithText(AUTHOR_NAME).fetchSemanticsNode()
        val view = (node.root as ViewRootForTest).view
        val rect = Rect()
        composeTestRule.runOnUiThread {
            val info = requireNotNull(view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.id)) { "no node info for the author line" }
            info.getBoundsInScreen(rect)
        }
        return with(composeTestRule.density) { rect.height().toDp() }
    }

    private fun charCenterX(offset: Int): Dp {
        val results = mutableListOf<TextLayoutResult>()
        composeTestRule
            .onNodeWithTag(PostCardTestTags.BODY, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return with(composeTestRule.density) {
            results
                .first()
                .getBoundingBox(offset)
                .center.x
                .toDp()
        }
    }

    private fun tapAt(
        x: Dp,
        y: Dp,
    ) {
        val position = with(composeTestRule.density) { Offset(x.toPx(), y.toPx()) }
        composeTestRule.onRoot().performTouchInput { click(position) }
        composeTestRule.waitForIdle()
    }

    private fun DpRect.centerX(): Dp = (left + right) / 2

    private companion object {
        const val AUTHOR_NAME = "Post Author"
        const val LINK_URI = "https://nubecita.app"
        val CARD_WIDTH = 400.dp

        const val PLAIN_BODY =
            "A plain body with no links, long enough to wrap onto a second and a third line so " +
                "that there is post text well below the author line's touch target."
        val LONG_BODY = List(12) { PLAIN_BODY }.joinToString(" ")

        // The link opens the body, so it sits on the first line, right under the author line.
        const val LINK_BODY = "https://nubecita.app is where the post starts, and the rest is plain text."
        const val LINK_CHAR = 10 // inside "https://nubecita.app"
        val LINK_FACETS =
            persistentListOf(
                Facet(features = listOf(FacetLink(uri = Uri(LINK_URI))), index = FacetByteSlice(byteStart = 0, byteEnd = 20)),
            )

        val AUTHOR =
            AuthorUi(
                did = "did:plc:author",
                handle = "author.bsky.social",
                displayName = AUTHOR_NAME,
                avatarUrl = null,
            )

        fun post(
            text: String,
            facets: ImmutableList<Facet> = persistentListOf(),
        ): PostUi =
            PostUi(
                id = "at://did:plc:author/app.bsky.feed.post/target",
                cid = "bafyreitargetcid0000000000000000000000000000000000",
                author = AUTHOR,
                createdAt = Clock.System.now() - 3.minutes,
                text = text,
                facets = facets,
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
