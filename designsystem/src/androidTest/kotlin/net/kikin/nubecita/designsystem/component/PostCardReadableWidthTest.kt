package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * In a pane wider than the readable width a post's text stays in the centred column, while
 * its click target, and with it the press, hover and focus fill, takes the whole pane.
 */
class PostCardReadableWidthTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun widePane_clickTargetFillsThePane_textStaysInTheColumn() {
        setPane(900.dp)

        card().assertWidthIsEqualTo(900.dp)
        val card = card().getUnclippedBoundsInRoot()
        val body = composeTestRule.onNodeWithText(BODY, useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The column is 600dp, centred: 150dp free on each side of it.
        assertTrue("text starts at ${body.left - card.left}", body.left - card.left >= 150.dp)
        assertTrue("text ends ${card.right - body.right} short of the pane", card.right - body.right >= 150.dp)
    }

    @Test
    fun narrowPane_clickTargetFillsThePane() {
        setPane(360.dp)

        card().assertWidthIsEqualTo(360.dp)
    }

    /** The post's own click target: the clickable that holds the body text. */
    private fun card() = composeTestRule.onNode(hasClickAction() and hasAnyDescendant(hasText(BODY)), useUnmergedTree = true)

    private fun setPane(width: Dp) {
        composeTestRule.setContent {
            NubecitaTheme {
                // requiredWidth: the pane may be wider than the test device's screen.
                Box(modifier = Modifier.requiredWidth(width)) {
                    PostCard(post = POST, callbacks = PostCallbacks(onTap = {}))
                }
            }
        }
    }

    private companion object {
        const val BODY = "A post in a wide pane."

        val POST: PostUi =
            PostUi(
                id = "at://did:plc:wide/app.bsky.feed.post/p",
                cid = "bafyreiwidecid00000000000000000000000000000000000",
                author =
                    AuthorUi(
                        did = "did:plc:wide",
                        handle = "wide.bsky.social",
                        displayName = "Wide Pane",
                        avatarUrl = null,
                    ),
                createdAt = Clock.System.now() - 3.minutes,
                text = BODY,
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
