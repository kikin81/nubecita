package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.time.Instant

/**
 * A mouse right-click on a post opens that post's context menu, the overflow actions the
 * "…" sheet offers, in a dropdown at the pointer (large-screen quality asks for a context
 * menu next to the item, not a sheet at the window's edge), and never also runs the click
 * it landed on (open the thread, the author's profile, the image viewer). The "…" button
 * still opens the sheet. Without an overflow handler the card has no menu to show, so a
 * right-click is swallowed and nothing happens. Touch is unchanged: a tap still opens the
 * thread and shows no menu.
 */
@OptIn(ExperimentalTestApi::class)
class PostCardContextMenuTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val copyTextLabel: String
        get() = composeTestRule.activity.getString(R.string.moderation_action_copy_post_text)

    @Test
    fun rightClickOnCardOpensOverflowMenu() {
        val taps = setCard()

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertExists()
        composeTestRule.onNodeWithTag(POST_OVERFLOW_SHEET_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithText(copyTextLabel).assertIsDisplayed()
        assertEquals("a right-click must not open the thread", 0, taps.thread)
    }

    @Test
    fun contextMenuOpensAtThePointer() {
        // Away from the window's top: Material's dropdown keeps 48dp clear of the edges.
        setCard(top = 200.dp)
        val click = Offset(240f, 40f)

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick(click) }
        composeTestRule.waitForIdle()

        // On screen: the menu is in a popup window of its own, so window positions don't compare.
        val card = composeTestRule.onNodeWithTag(POST_CARD_TAG).fetchSemanticsNode().positionOnScreen
        val menu = composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).fetchSemanticsNode().positionOnScreen
        val tolerance = with(composeTestRule.density) { 24.dp.toPx() }
        val pointer = card + click
        assertTrue("menu left ${menu.x} should be at the pointer ${pointer.x}", abs(menu.x - pointer.x) <= tolerance)
        assertTrue("menu top ${menu.y} should be at the pointer ${pointer.y}", abs(menu.y - pointer.y) <= tolerance)
    }

    @Test
    fun pickingAContextMenuRowRunsItOnceAndCloses() {
        val actions = mutableListOf<PostOverflowAction>()
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = POST,
                    modifier = Modifier.testTag(POST_CARD_TAG),
                    callbacks = PostCallbacks(onOverflowAction = { _, action -> actions += action }),
                )
            }
        }

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }
        composeTestRule.onNodeWithText(copyTextLabel).performClick()
        composeTestRule.waitForIdle()

        assertEquals(listOf(PostOverflowAction.CopyPostText), actions)
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun moreButtonStillOpensTheSheet() {
        setCard()

        // The "…" stat carries its label as an onClick label (see PostOverflowSheetLazinessTest).
        composeTestRule
            .onNode(hasClickLabel(composeTestRule.activity.getString(R.string.postcard_action_more)), useUnmergedTree = true)
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_OVERFLOW_SHEET_TAG).assertExists()
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun rightClickWithoutOverflowHandlerDoesNothing() {
        val taps = setCard(post = IMAGE_POST, withOverflow = false)

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }
        composeTestRule.onNodeWithContentDescription(IMAGE_ALT).performMouseInput { rightClick() }
        composeTestRule.onNodeWithContentDescription(IMAGE_POST.author.displayName).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_OVERFLOW_SHEET_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithText(copyTextLabel).assertDoesNotExist()
        assertEquals("a right-click must not open the thread", 0, taps.thread)
        assertEquals("a right-click must not open the profile", 0, taps.author)
        assertEquals("a right-click must not open the image viewer", 0, taps.image)
    }

    @Test
    fun touchTapWithoutOverflowHandlerStillOpensTheThread() {
        val taps = setCard(withOverflow = false)

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performTouchInput { click() }
        composeTestRule.waitForIdle()

        assertEquals(1, taps.thread)
    }

    @Test
    fun rightClickOnAvatarOpensOverflowMenuNotTheProfile() {
        val taps = setCard()

        composeTestRule.onNodeWithContentDescription(POST.author.displayName).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertExists()
        assertEquals("a right-click must not open the profile", 0, taps.author)
        assertEquals(0, taps.thread)
    }

    @Test
    fun rightClickOnImageOpensOverflowMenuNotTheViewer() {
        val taps = setCard(post = IMAGE_POST)

        composeTestRule.onNodeWithContentDescription(IMAGE_ALT).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertExists()
        assertEquals("a right-click must not open the image viewer", 0, taps.image)
        assertEquals(0, taps.thread)
    }

    @Test
    fun primaryMouseClickStillOpensTheThread() {
        val taps = setCard()

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { click() }
        composeTestRule.waitForIdle()

        assertEquals(1, taps.thread)
        composeTestRule.onNodeWithTag(POST_OVERFLOW_SHEET_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun touchTapStillOpensTheThreadAndShowsNoMenu() {
        val taps = setCard()

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performTouchInput { click() }
        composeTestRule.waitForIdle()

        assertEquals(1, taps.thread)
        composeTestRule.onNodeWithTag(POST_OVERFLOW_SHEET_TAG).assertDoesNotExist()
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun rightClickOnFocusPostOpensOverflowMenu() {
        composeTestRule.setContent {
            NubecitaTheme {
                FocusPostCard(
                    post = POST,
                    modifier = Modifier.testTag(POST_CARD_TAG),
                    callbacks = PostCallbacks(onOverflowAction = { _, _ -> }),
                )
            }
        }

        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertExists()
        composeTestRule.onNodeWithText(copyTextLabel).assertIsDisplayed()
    }

    @Test
    fun rebindingTheCardToAnotherPostClosesTheOpenMenu() {
        var post by mutableStateOf(POST)
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = post,
                    modifier = Modifier.testTag(POST_CARD_TAG),
                    callbacks = PostCallbacks(onOverflowAction = { _, _ -> }),
                )
            }
        }
        composeTestRule.onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertExists()

        post = POST.copy(id = "at://did:plc:a/app.bsky.feed.post/2")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(POST_CONTEXT_MENU_TAG).assertDoesNotExist()
    }

    private class Taps {
        var thread = 0
        var author = 0
        var image = 0
    }

    private fun setCard(
        post: PostUi = POST,
        withOverflow: Boolean = true,
        top: Dp = 0.dp,
    ): Taps {
        val taps = Taps()
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = post,
                    modifier = Modifier.padding(top = top).testTag(POST_CARD_TAG),
                    callbacks =
                        PostCallbacks(
                            onTap = { taps.thread++ },
                            onAuthorTap = { taps.author++ },
                            onOverflowAction = if (withOverflow) ({ _, _ -> }) else null,
                        ),
                    onImageClick = { taps.image++ },
                )
            }
        }
        return taps
    }

    private companion object {
        const val POST_CARD_TAG = "post_card"
        const val IMAGE_ALT = "a ridge at first light"

        val POST =
            PostUi(
                id = "at://did:plc:a/app.bsky.feed.post/1",
                cid = "bafy",
                author = AuthorUi(did = "did:plc:a", handle = "a.bsky.social", displayName = "Ada", avatarUrl = null),
                createdAt = Instant.parse("2025-10-15T12:00:00Z"),
                text = "hello",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )

        val IMAGE_POST =
            POST.copy(
                embed =
                    EmbedUi.Images(
                        items =
                            persistentListOf(
                                ImageUi(
                                    fullsizeUrl = "https://example.com/full.jpg",
                                    thumbUrl = "https://example.com/thumb.jpg",
                                    altText = IMAGE_ALT,
                                    aspectRatio = 16f / 9f,
                                ),
                            ),
                    ),
            )
    }
}
