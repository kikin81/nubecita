package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant

/** Where a touch on a standard.site card goes, and what gives way when its text does not fit. */
class PostCardStandardSiteTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<String>()
    private var posts = 0
    private var quotes = 0

    @Test
    fun article_opensTheArticle() {
        setPost(ARTICLE)

        composeTestRule.onNodeWithText(ARTICLE.title, substring = true).performClick()

        assertOpened(ARTICLE.uri)
    }

    @Test
    fun publicationRow_opensThePublication() {
        setPost(ARTICLE)

        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true).performClick()

        assertOpened(PUBLICATION.uri)
    }

    @Test
    fun publicationCard_opensThePublication() {
        setPost(ARTICLE.copy(standardSite = StandardSiteUi.Publication(PUBLICATION)))

        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true).performClick()

        assertOpened(PUBLICATION.uri)
    }

    @Test
    fun publicationThatIsNotOnTheWeb_isNotALink() {
        setPost(ARTICLE.with(PUBLICATION.copy(uri = "at://did:plc:fixed/site.standard.publication/1")))

        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true, useUnmergedTree = true).performClick()

        assertEquals(emptyList<String>(), opened)
    }

    @Test
    fun inAQuotedPost_neitherPartOpensAnything() {
        setPost(EmbedUi.Record(quotedPost(ARTICLE)))

        composeTestRule.onNodeWithText(ARTICLE.title, substring = true, useUnmergedTree = true).performClick()
        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true, useUnmergedTree = true).performClick()

        assertEquals(emptyList<String>(), opened)
        assertEquals(2, quotes)
    }

    @Test
    fun article_andPublication_areTwoStops() {
        setCard(ARTICLE)

        composeTestRule.onAllNodes(hasClickAction()).assertCountEquals(2)
        composeTestRule.onAllNodes(hasClickLabel("open the publication")).assertCountEquals(1)
    }

    @Test
    fun publicationRow_isAtLeast48dpTall() {
        setCard(ARTICLE)

        composeTestRule.onNode(hasClickLabel("open the publication")).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun count_showsWhenItFits() {
        setCard(ARTICLE, width = 400.dp)

        composeTestRule.onNodeWithText(PUBLICATION.domain, useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText(" · 630 subscribers", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun count_isDroppedWhole_whenItDoesNotFit() {
        setCard(ARTICLE, width = 240.dp)

        composeTestRule.onNodeWithText(PUBLICATION.domain, useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("subscribers", substring = true, useUnmergedTree = true).assertIsNotDisplayed()
    }

    @Test
    fun publicationWithoutAName_showsItsAddressOnce() {
        setCard(ARTICLE.with(PUBLICATION.copy(name = PUBLICATION.domain)), width = 400.dp)

        composeTestRule.onAllNodes(hasText(PUBLICATION.domain), useUnmergedTree = true).assertCountEquals(1)
        composeTestRule.onNodeWithText("630 subscribers", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun articlesOwnHost_showsOnlyWhenItIsNotThePublications() {
        setCard(ARTICLE.copy(uri = "https://elsewhere.example/slow", domain = "elsewhere.example"))

        composeTestRule.onNodeWithText("elsewhere.example", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun articlesOwnHost_isNotRepeated() {
        setCard(ARTICLE.copy(domain = "FieldNotes.example"))

        composeTestRule.onNodeWithText("FieldNotes.example", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun assertOpened(uri: String) {
        assertEquals(listOf(uri), opened)
        assertEquals(0, posts)
    }

    private fun setPost(embed: EmbedUi) {
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = POST.copy(embed = embed),
                    callbacks =
                        PostCallbacks(
                            onTap = { posts++ },
                            onExternalEmbedTap = { opened += it },
                            onQuotedPostTap = { quotes++ },
                        ),
                )
            }
        }
    }

    private fun setCard(
        embed: EmbedUi.External,
        width: Dp = 360.dp,
    ) {
        composeTestRule.setContent {
            NubecitaTheme {
                Box(Modifier.width(width)) {
                    PostCardExternalEmbed(
                        uri = embed.uri,
                        domain = embed.domain,
                        title = embed.title,
                        description = embed.description,
                        thumbUrl = embed.thumbUrl,
                        onTap = { opened += it },
                        standardSite = embed.standardSite,
                    )
                }
            }
        }
    }

    private fun EmbedUi.External.with(publication: PublicationUi) = copy(standardSite = StandardSiteUi.Article(null, null, publication))

    private fun quotedPost(embed: EmbedUi.External) =
        QuotedPostUi(
            uri = "at://did:plc:fixed/app.bsky.feed.post/2",
            cid = POST.cid,
            author = POST.author,
            createdAt = POST.createdAt,
            text = "The quoted post",
            facets = persistentListOf(),
            embed =
                QuotedEmbedUi.External(
                    uri = embed.uri,
                    domain = embed.domain,
                    title = embed.title,
                    description = embed.description,
                    thumbUrl = embed.thumbUrl,
                    standardSite = embed.standardSite,
                ),
        )

    private companion object {
        val PUBLICATION =
            PublicationUi(
                uri = "https://fieldnotes.example",
                domain = "fieldnotes.example",
                name = "Field Notes",
                iconUrl = null,
                subscriberCount = 630,
            )

        val ARTICLE =
            EmbedUi.External(
                uri = "https://fieldnotes.example/slow",
                domain = "fieldnotes.example",
                title = "A slow garden is still a garden",
                description = "",
                thumbUrl = null,
                standardSite = StandardSiteUi.Article(Instant.parse("2024-12-21T12:00:00Z"), 5, PUBLICATION),
            )

        val POST =
            PostUi(
                id = "at://did:plc:fixed/app.bsky.feed.post/1",
                cid = "bafyreifakecid000000000000000000000000000000000",
                author = AuthorUi(did = "did:plc:fixed", handle = "author.example", displayName = "Author", avatarUrl = null),
                createdAt = Instant.parse("2026-04-26T10:00:00Z"),
                text = "New post is up.",
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
    }
}
