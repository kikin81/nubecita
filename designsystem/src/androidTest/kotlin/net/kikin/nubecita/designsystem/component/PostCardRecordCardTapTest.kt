package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant

/** Where a touch on an embedded feed, list, starter pack or labeler goes. */
class PostCardRecordCardTapTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun card_opensTheRecord_notThePost() {
        val cards = mutableListOf<EmbedUi.RecordCard>()
        var posts = 0
        setPost(CARD, PostCallbacks(onTap = { posts++ }, onRecordCardTap = { cards += it }))

        composeTestRule.onNodeWithText(CARD.title, substring = true).performClick()

        assertEquals(listOf(CARD), cards)
        assertEquals(0, posts)
    }

    @Test
    fun card_besideThePostsOwnMedia_opensTheRecord() {
        val cards = mutableListOf<EmbedUi.RecordCard>()
        val media = EmbedUi.External(uri = "https://example.com", domain = "example.com", title = "A link", description = "", thumbUrl = null)
        setPost(EmbedUi.RecordWithMedia(record = CARD, media = media), PostCallbacks(onRecordCardTap = { cards += it }))

        composeTestRule.onNodeWithText(CARD.title, substring = true).performClick()

        assertEquals(listOf(CARD), cards)
    }

    @Test
    fun card_onAScreenThatDoesNotOpenIt_letsTheTapReachThePost() {
        var posts = 0
        setPost(CARD, PostCallbacks(onTap = { posts++ }))

        composeTestRule.onNodeWithText(CARD.title, substring = true).performClick()

        assertEquals(1, posts)
    }

    private fun setPost(
        embed: EmbedUi,
        callbacks: PostCallbacks,
    ) {
        composeTestRule.setContent {
            NubecitaTheme { PostCard(post = POST.copy(embed = embed), callbacks = callbacks) }
        }
    }

    private companion object {
        val CARD =
            EmbedUi.RecordCard(
                uri = "at://did:plc:fixed/app.bsky.graph.list/1",
                kind = EmbedUi.RecordCard.Kind.ModerationList,
                title = "Reply bots",
                creatorHandle = "creator.example",
            )

        val POST =
            PostUi(
                id = "at://did:plc:fixed/app.bsky.feed.post/1",
                cid = "bafyreifakecid000000000000000000000000000000000",
                author = AuthorUi(did = "did:plc:fixed", handle = "author.example", displayName = "Author", avatarUrl = null),
                createdAt = Instant.parse("2026-04-26T10:00:00Z"),
                text = "A post",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
