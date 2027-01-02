package net.kikin.nubecita.feature.videos.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.postinteractions.ui.comments.CommentItemUi
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsSheetContent
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsState
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsStatus
import net.kikin.nubecita.core.postinteractions.ui.comments.PostCommentsTestTags
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Instant

/**
 * The last comment of a thread is readable above the docked "Add a comment" bar.
 *
 * The bar's height is not a constant: it includes the navigation bar's inset,
 * which is 24dp with gesture navigation and 48dp with three buttons. The list
 * used to reserve a fixed 80dp for it, so the end of the thread sat under the
 * bar wherever the inset made it taller than that (nubecita-l7tb).
 */
@RunWith(AndroidJUnit4::class)
class CommentsSheetLastCommentTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun gestureNavigation_lastCommentEndsAboveTheBar() {
        assertLastCommentEndsAboveTheBar(WindowInsets(bottom = 24.dp))
    }

    @Test
    fun threeButtonNavigation_lastCommentEndsAboveTheBar() {
        assertLastCommentEndsAboveTheBar(WindowInsets(bottom = 48.dp))
    }

    private fun assertLastCommentEndsAboveTheBar(navigationBar: WindowInsets) {
        val listState = LazyListState()
        composeTestRule.setContent {
            NubecitaTheme {
                Box(Modifier.size(width = 360.dp, height = 480.dp)) {
                    PostCommentsSheetContent(
                        state = THREAD,
                        onLikeClick = {},
                        onRetryClick = {},
                        onRefresh = {},
                        onOpenComposer = {},
                        lazyListState = listState,
                        windowInsets = navigationBar,
                    )
                }
            }
        }

        // All the way down, as far as the list goes.
        composeTestRule.runOnIdle { listState.requestScrollToItem(COMMENT_COUNT - 1, Int.MAX_VALUE) }
        composeTestRule.waitForIdle()

        // The bar is the pill's surface: the pill, the padding around it and the inset below.
        val barTop =
            composeTestRule
                .onNodeWithTag(PostCommentsTestTags.DOCKED_PILL, useUnmergedTree = true)
                .onParent()
                .getUnclippedBoundsInRoot()
                .top
        val lastCommentBottom =
            composeTestRule
                .onNodeWithText(commentText(COMMENT_COUNT - 1))
                .getUnclippedBoundsInRoot()
                .bottom

        assertTrue(
            "the last comment (bottom $lastCommentBottom) is under the bar (top $barTop)",
            lastCommentBottom <= barTop,
        )
    }

    private companion object {
        const val COMMENT_COUNT = 12

        fun commentText(index: Int) = "Comment number $index"

        val THREAD: PostCommentsState =
            List(COMMENT_COUNT) { comment(it) }.toImmutableList().let { comments ->
                PostCommentsState(
                    postUri = "at://did:plc:author/app.bsky.feed.post/video",
                    status = PostCommentsStatus.Loaded(comments),
                    comments = comments,
                )
            }

        fun comment(index: Int): CommentItemUi {
            val createdAt = Instant.parse("2026-10-20T10:00:00Z")
            val author = AuthorUi(did = "did:plc:commenter$index", handle = "commenter$index.test", displayName = "Commenter $index", avatarUrl = null)
            val post =
                PostUi(
                    id = "at://did:plc:commenter$index/app.bsky.feed.post/reply",
                    cid = "cid$index",
                    author = author,
                    createdAt = createdAt,
                    text = commentText(index),
                    facets = persistentListOf(),
                    embed = EmbedUi.Empty,
                    stats = PostStatsUi(),
                    viewer = ViewerStateUi(),
                    repostedBy = null,
                )
            return CommentItemUi(
                id = post.id,
                cid = post.cid,
                author = author,
                text = post.text,
                createdAt = createdAt,
                likeCount = 0,
                isLiked = false,
                post = post,
            )
        }
    }
}
