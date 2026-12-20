package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.LiveStatusUi
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * What a finger and a screen reader meet on a live author's avatar.
 *
 * The unit tests ([LiveAvatarTapTest]) cover the rule that picks the card or the
 * profile. These dispatch real touches, because the claims here are about where a
 * touch lands: the avatar and the author line are two targets side by side, the
 * avatar's target is the 48dp minimum around a 40dp picture, and the live mark must
 * not move either of them.
 */
class PostCardLiveAvatarTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val liveDescription get() = composeTestRule.activity.getString(R.string.postcard_live_avatar_description, AUTHOR_NAME)
    private val liveClickLabel get() = composeTestRule.activity.getString(R.string.postcard_live_avatar_click_label)

    @Test
    fun liveAvatar_isDescribedAsLive_andOpensTheCard_notTheProfile() {
        val taps = Taps()
        setPostCard(post(LIVE), taps)

        val avatar = composeTestRule.onNodeWithContentDescription(liveDescription)
        assertEquals(
            liveClickLabel,
            avatar
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.OnClick)
                ?.label,
        )
        avatar.performClick()

        assertEquals(Taps(card = 1), taps)
    }

    @Test
    fun authorLineOfALiveAuthor_stillOpensTheProfile() {
        val taps = Taps()
        setPostCard(post(LIVE), taps)

        composeTestRule.onNodeWithText(AUTHOR_NAME, substring = true).performClick()

        assertEquals(Taps(profile = 1), taps)
    }

    @Test
    fun liveAvatar_keepsA48dpTarget_thatStopsShortOfTheAuthorLine() {
        val taps = Taps()
        setPostCard(post(LIVE), taps)
        val avatar = composeTestRule.onNodeWithContentDescription(liveDescription)
        val avatarNode = avatar.fetchSemanticsNode()
        val authorLine = composeTestRule.onNodeWithText(AUTHOR_NAME, substring = true).fetchSemanticsNode()
        val minimum = with(composeTestRule.density) { 48.dp.toPx() }

        assertTrue("target width ${avatarNode.touchBoundsInRoot.width}", avatarNode.touchBoundsInRoot.width >= minimum - 0.5f)
        assertTrue("target height ${avatarNode.touchBoundsInRoot.height}", avatarNode.touchBoundsInRoot.height >= minimum - 0.5f)
        assertTrue(
            "avatar target ${avatarNode.touchBoundsInRoot} must end before the author line ${authorLine.boundsInRoot}",
            avatarNode.touchBoundsInRoot.right <= authorLine.boundsInRoot.left,
        )

        // 3dp outside the picture, inside the 48dp target: still the avatar.
        avatar.performTouchInput { click(Offset(-3.dp.toPx(), centerY)) }
        // The first pixels of the author line: the profile, not the card.
        composeTestRule.onNodeWithText(AUTHOR_NAME, substring = true).performTouchInput { click(Offset(1f, centerY)) }

        assertEquals(Taps(card = 1, profile = 1), taps)
    }

    @Test
    fun liveMark_movesNeitherTheAvatarNorTheAuthorLine() {
        var current by mutableStateOf(post(live = null))
        composeTestRule.setContent {
            NubecitaTheme { PostCard(post = current, callbacks = PostCallbacks(onLiveAvatarTap = {})) }
        }
        val plainAvatar = composeTestRule.onNodeWithContentDescription(AUTHOR_NAME).fetchSemanticsNode().boundsInRoot
        val plainLine = composeTestRule.onNodeWithText(AUTHOR_NAME, substring = true).fetchSemanticsNode().boundsInRoot

        current = post(LIVE)
        composeTestRule.waitForIdle()

        assertEquals(plainAvatar, composeTestRule.onNodeWithContentDescription(liveDescription).fetchSemanticsNode().boundsInRoot)
        assertEquals(plainLine, composeTestRule.onNodeWithText(AUTHOR_NAME, substring = true).fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun avatarOfAStatusThatEnded_isAPlainAvatar() {
        val taps = Taps()
        setPostCard(post(LiveStatusUiFixtures.live(expiresAt = Clock.System.now() - 1.hours)), taps)

        composeTestRule.onAllNodesWithContentDescription(liveDescription).assertCountEquals(0)
        composeTestRule.onNodeWithContentDescription(AUTHOR_NAME).performClick()

        assertEquals(Taps(profile = 1), taps)
    }

    @Test
    fun liveAvatar_onAScreenWithoutTheCard_opensTheProfile_andDoesNotPromiseAStream() {
        var profile = 0
        composeTestRule.setContent {
            NubecitaTheme { PostCard(post = post(LIVE), callbacks = PostCallbacks(onAuthorTap = { profile++ })) }
        }

        val avatar = composeTestRule.onNodeWithContentDescription(liveDescription)
        assertEquals(
            null,
            avatar
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.OnClick)
                ?.label,
        )
        avatar.performClick()

        assertEquals(1, profile)
    }

    @Test
    fun focusPost_notLive_isOneTargetWithADecorativeAvatar() {
        val taps = Taps()
        setFocusPostCard(post(live = null), taps)

        composeTestRule.onAllNodesWithContentDescription(AUTHOR_NAME, substring = true).assertCountEquals(0)
        composeTestRule.onNodeWithText(AUTHOR_NAME).performClick()

        assertEquals(Taps(profile = 1), taps)
    }

    @Test
    fun focusPost_live_splitsTheAvatarFromTheIdentityLines_withoutMovingThem() {
        val taps = Taps()
        var current by mutableStateOf(post(live = null))
        composeTestRule.setContent {
            NubecitaTheme {
                FocusPostCard(
                    post = current,
                    callbacks = PostCallbacks(onAuthorTap = { taps.profile++ }, onLiveAvatarTap = { taps.card++ }),
                )
            }
        }
        // Not live, the name is inside the header's one merged target; read its own bounds.
        val plainName = composeTestRule.onNodeWithText(AUTHOR_NAME, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

        current = post(LIVE)
        composeTestRule.waitForIdle()

        assertEquals(plainName, composeTestRule.onNodeWithText(AUTHOR_NAME, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot)
        val avatar = composeTestRule.onNodeWithContentDescription(liveDescription)
        assertEquals(
            liveClickLabel,
            avatar
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.OnClick)
                ?.label,
        )
        avatar.performClick()
        assertEquals(Taps(card = 1), taps)

        composeTestRule.onNodeWithText(AUTHOR_NAME).performClick()
        assertEquals(Taps(card = 1, profile = 1), taps)
    }

    private fun setPostCard(
        post: PostUi,
        taps: Taps,
    ) {
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = post,
                    callbacks =
                        PostCallbacks(
                            onTap = { taps.cardBody++ },
                            onAuthorTap = { taps.profile++ },
                            onLiveAvatarTap = { taps.card++ },
                        ),
                )
            }
        }
    }

    private fun setFocusPostCard(
        post: PostUi,
        taps: Taps,
    ) {
        composeTestRule.setContent {
            NubecitaTheme {
                FocusPostCard(
                    post = post,
                    callbacks = PostCallbacks(onAuthorTap = { taps.profile++ }, onLiveAvatarTap = { taps.card++ }),
                )
            }
        }
    }

    private data class Taps(
        var card: Int = 0,
        var profile: Int = 0,
        var cardBody: Int = 0,
    )

    private companion object {
        const val AUTHOR_NAME = "Marisol Vega"
        val LIVE: LiveStatusUi = LiveStatusUiFixtures.live()

        fun post(live: LiveStatusUi?): PostUi =
            PostUi(
                id = "at://did:plc:marisol/app.bsky.feed.post/p",
                cid = "bafyreilivecid000000000000000000000000000000000000",
                author =
                    AuthorUi(
                        did = "did:plc:marisol",
                        handle = "marisol.dev",
                        displayName = AUTHOR_NAME,
                        avatarUrl = null,
                        liveStatus = live,
                    ),
                createdAt = Clock.System.now() - 3.minutes,
                text = "Going live in a minute.",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
