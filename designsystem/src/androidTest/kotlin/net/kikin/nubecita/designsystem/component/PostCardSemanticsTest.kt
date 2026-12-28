package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant

/**
 * What a post offers to a screen reader or assistant without entering its action row: the
 * custom actions on a [PostCard], and the heading on a thread's [FocusPostCard].
 */
class PostCardSemanticsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val callbacks =
        PostCallbacks(
            onReply = { calls += "reply ${it.id}" },
            onRepost = { calls += "repost ${it.id}" },
            onQuote = { calls += "quote ${it.id}" },
            onLike = { calls += "like ${it.id}" },
            onShare = { calls += "share ${it.id}" },
        )

    @Test
    fun post_offersEveryAction_andEachRunsItsCallback() {
        setPost(post())
        val actions = customActions().orEmpty()
        assertEquals(listOf("Reply", "Repost", "Quote post", "Like", "Share post"), actions.map { it.label })

        composeTestRule.runOnIdle { actions.forEach { it.action() } }

        assertEquals(listOf("reply p", "repost p", "quote p", "like p", "share p"), calls)
    }

    @Test
    fun likedAndRepostedPost_offersToUndo() {
        setPost(post(ViewerStateUi(isLikedByViewer = true, isRepostedByViewer = true)))
        assertEquals(listOf("Reply", "Undo repost", "Quote post", "Unlike", "Share post"), labels())
    }

    @Test
    fun postThatLimitsRepliesAndQuotes_offersNeither() {
        setPost(post(ViewerStateUi(canViewerReply = false, canViewerQuote = false)))
        assertEquals(listOf("Repost", "Like", "Share post"), labels())
    }

    @Test
    fun hostWithoutQuoting_offersNoQuote() {
        setPost(post(), callbacks.copy(onQuote = null))
        assertEquals(listOf("Reply", "Repost", "Like", "Share post"), labels())
    }

    @Test
    fun postWithoutCallbacks_offersNoActions() {
        setPost(post(), PostCallbacks.None)
        assertNull(customActions())
    }

    @Test
    fun focusPost_isOneHeading_namedAfterItsAuthor() {
        composeTestRule.setContent { NubecitaTheme { FocusPostCard(post = post(), callbacks = callbacks) } }
        composeTestRule.onAllNodes(isHeading()).assertCountEquals(1)
        composeTestRule.onNode(isHeading() and hasText("Alice Chen")).assertExists()
    }

    private fun setPost(
        post: PostUi,
        callbacks: PostCallbacks = this.callbacks,
    ) {
        composeTestRule.setContent { NubecitaTheme { PostCard(post = post, callbacks = callbacks) } }
    }

    private fun labels(): List<String>? = customActions()?.map { it.label }

    private fun customActions(): List<CustomAccessibilityAction>? = card().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)

    // The card's own clickable merges the body text and, unlike the action pills, has no role.
    private fun card(): SemanticsNodeInteraction =
        composeTestRule.onNode(
            hasClickAction() and hasText(BODY, substring = true) and SemanticsMatcher.keyNotDefined(SemanticsProperties.Role),
        )

    private fun post(viewer: ViewerStateUi = ViewerStateUi()) =
        PostUi(
            id = "p",
            cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
            author =
                AuthorUi(
                    did = "did:plc:fakedid000000000000000",
                    handle = "alice.bsky.social",
                    displayName = "Alice Chen",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2025-10-15T12:00:00Z"),
            text = BODY,
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(replyCount = 1, repostCount = 2, likeCount = 3),
            viewer = viewer,
            repostedBy = null,
        )

    private companion object {
        const val BODY = "A post body"
    }
}
