package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.time.Instant

/**
 * The author line's keyboard focus ring, through the path the card really uses: a plain
 * `clickable { }` (its ripple created lazily, on the first interaction) with the ring read
 * from focus events. Keyboard focus draws the ring just outside the line; a touch press
 * does not.
 *
 * Measured by colour: the pixel 3dp above the line's top edge sits in the ring's stroke
 * (2–4dp outside), and is the card's own background otherwise.
 */
class PostCardFocusRingTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModeManager: InputModeManager
    private var ringColor = Color.Unspecified

    @Test
    fun tabToTheAuthorLine_drawsTheRing() {
        setCard()
        assertFalse("no ring before anything is focused", ringPixelMatches())

        composeTestRule.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        composeTestRule.onNodeWithContentDescription(AUTHOR_NAME).requestFocus()
        // The avatar comes first in the header; Tab moves on to the author line.
        composeTestRule.onNodeWithContentDescription(AUTHOR_NAME).performKeyInput { pressKey(Key.Tab) }
        composeTestRule.onNodeWithText(AUTHOR_NAME).assertIsFocused()

        assertTrue("keyboard focus must draw the ring outside the author line", ringPixelMatches())
    }

    @Test
    fun touchPressOnTheAuthorLine_drawsNoRing() {
        setCard()
        val line = composeTestRule.onNodeWithText(AUTHOR_NAME).getUnclippedBoundsInRoot()
        val center = with(composeTestRule.density) { Offset(((line.left + line.right) / 2).toPx(), ((line.top + line.bottom) / 2).toPx()) }

        composeTestRule.onRoot().performTouchInput { down(center) }
        composeTestRule.waitForIdle()
        assertFalse("a press must not draw the focus ring", ringPixelMatches())
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertFalse("nor must the tap that follows", ringPixelMatches())
    }

    private fun setCard() {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                inputModeManager = LocalInputModeManager.current
                ringColor = MaterialTheme.colorScheme.secondary
                Box(modifier = Modifier.width(400.dp).padding(top = 16.dp)) {
                    PostCard(post = POST)
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun ringPixelMatches(): Boolean {
        val line = composeTestRule.onNodeWithText(AUTHOR_NAME).getUnclippedBoundsInRoot()
        val (x, y) =
            with(composeTestRule.density) {
                ((line.left + line.right) / 2).roundToPx() to (line.top - 3.dp).roundToPx()
            }
        val pixel = composeTestRule.onRoot().captureToImage().toPixelMap()[x, y]
        return abs(pixel.red - ringColor.red) < TOLERANCE &&
            abs(pixel.green - ringColor.green) < TOLERANCE &&
            abs(pixel.blue - ringColor.blue) < TOLERANCE
    }

    private companion object {
        const val AUTHOR_NAME = "Post Author"
        const val TOLERANCE = 0.08f

        val POST =
            PostUi(
                id = "at://did:plc:author/app.bsky.feed.post/ring",
                cid = "bafyreiringcid000000000000000000000000000000000000",
                author = AuthorUi(did = "did:plc:author", handle = "author.bsky.social", displayName = AUTHOR_NAME, avatarUrl = null),
                createdAt = Instant.parse("2025-10-15T12:00:00Z"),
                text = "A post whose author line takes keyboard focus.",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
