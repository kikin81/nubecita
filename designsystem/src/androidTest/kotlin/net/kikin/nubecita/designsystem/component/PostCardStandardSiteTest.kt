package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.ContentWarningCategory
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.LinkCardTarget
import net.kikin.nubecita.data.models.MediaContentWarning
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.PublicationUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.StandardSiteUi
import net.kikin.nubecita.data.models.SubscriptionUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant

/** Where a touch on a standard.site card goes, and what gives way when its text does not fit. */
class PostCardStandardSiteTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<String>()
    private val targets = mutableListOf<LinkCardTarget>()
    private var posts = 0
    private var quotes = 0
    private val subscribed = mutableListOf<String>()
    private var embed by mutableStateOf<EmbedUi>(EmbedUi.Empty)

    @Test
    fun article_opensTheArticle() {
        setPost(ARTICLE)

        composeTestRule.onNodeWithText(ARTICLE.title, substring = true).performClick()

        assertOpened(ARTICLE.uri, LinkCardTarget.Article)
    }

    @Test
    fun publicationRow_opensThePublication() {
        setPost(ARTICLE)

        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true).performClick()

        assertOpened(PUBLICATION.uri, LinkCardTarget.Publication)
    }

    @Test
    fun publicationCard_opensThePublication() {
        setPost(ARTICLE.copy(standardSite = StandardSiteUi.Publication(PUBLICATION)))

        composeTestRule.onNodeWithText(PUBLICATION.name, substring = true).performClick()

        assertOpened(PUBLICATION.uri, LinkCardTarget.Publication)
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
    fun publicationCard_isOneStop_andReadsNoInitials() {
        val subscriber = AuthorUi(did = "did:plc:q", handle = "q.example", displayName = "Quill", avatarUrl = null)
        setCard(ARTICLE.copy(standardSite = StandardSiteUi.Publication(PUBLICATION.copy(subscribers = persistentListOf(subscriber)))))

        composeTestRule.onAllNodes(hasClickAction()).assertCountEquals(1)
        composeTestRule.onNodeWithText("630 subscribers", useUnmergedTree = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Q", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun publicationCard_showsItsPlatform_besideTheAddress() {
        setCard(ARTICLE.copy(standardSite = StandardSiteUi.Publication(PUBLICATION.copy(platform = "Leaflet"))), width = 400.dp)

        composeTestRule.onNodeWithText(" · Leaflet", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun publicationCard_hidesASensitiveCover_untilItIsRevealed() {
        var reveals = 0
        val warning = MediaContentWarning(ContentWarningCategory.GRAPHIC_MEDIA, overridable = true)
        setCard(
            ARTICLE.copy(thumbUrl = "https://example.com/cover.jpg", standardSite = StandardSiteUi.Publication(PUBLICATION)),
            cover = MediaCover(warning, onReveal = { reveals++ }),
        )

        composeTestRule.onNodeWithText("Show anyway").performClick()

        assertEquals(1, reveals)
        assertEquals(emptyList<String>(), opened)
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

    @Test
    fun subscribe_reachesTheHost_andOpensNothing() {
        setPost(ARTICLE)
        listOf(StandardSiteUi.Article(null, null, SUBSCRIBABLE), StandardSiteUi.Publication(SUBSCRIBABLE)).forEach { site ->
            embed = ARTICLE.copy(standardSite = site)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Subscribe").performClick()
        }

        assertEquals(listOf(POST.id, POST.id), subscribed)
        assertEquals(emptyList<String>(), opened)
        assertEquals(0, posts)
    }

    @Test
    fun subscribe_worksOnALinkBesideAQuote() {
        setPost(EmbedUi.RecordWithMedia(record = EmbedUi.Record(quotedPost(ARTICLE)), media = ARTICLE.with(SUBSCRIBABLE)))

        composeTestRule.onNodeWithText("Subscribe").performClick()

        assertEquals(listOf(POST.id), subscribed)
    }

    @Test
    fun subscribeButton_namesThePublication() {
        setCard(ARTICLE.with(SUBSCRIBABLE), onSubscribe = {})
        composeTestRule.onNode(hasClickLabel("subscribe to Field Notes")).assertIsDisplayed()
        composeTestRule.onAllNodes(hasClickAction()).assertCountEquals(3)
    }

    @Test
    fun subscribedButton_offersToUnsubscribe() {
        setCard(ARTICLE.with(PUBLICATION.copy(subscription = SUBSCRIPTION.copy(isSubscribed = true))), onSubscribe = {})
        composeTestRule.onNodeWithText("Subscribed").assertIsDisplayed()
        composeTestRule.onNode(hasClickLabel("unsubscribe from Field Notes")).assertIsDisplayed()
    }

    @Test
    fun noButton_whenTheSubscriptionIsUnknown() {
        setPost(ARTICLE)
        composeTestRule.onNodeWithText("Subscribe").assertDoesNotExist()
    }

    @Test
    fun noButton_whenTheHostDoesNotOfferOne() {
        setCard(ARTICLE.with(SUBSCRIBABLE))
        composeTestRule.onNodeWithText("Subscribe").assertDoesNotExist()
    }

    @Test
    fun noButton_inAQuotedPost() {
        setPost(EmbedUi.Record(quotedPost(ARTICLE.with(SUBSCRIBABLE))))
        composeTestRule.onNodeWithText("Subscribe", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun button_sharesTheLine_whenTheNameHasRoom() {
        setCard(ARTICLE.with(SUBSCRIBABLE), width = 400.dp, onSubscribe = {})
        assertTrue("the button should be beside the name", buttonTop() < nameBottom())
    }

    @Test
    fun button_movesBelow_whenTheNameWouldBeSqueezed() {
        setCard(ARTICLE.with(SUBSCRIBABLE), width = 240.dp, onSubscribe = {})
        assertTrue("the button should be below the name", buttonTop() >= nameBottom())
    }

    @Test
    fun button_movesBelow_atALargeFontSize() {
        setCard(ARTICLE.with(SUBSCRIBABLE), width = 400.dp, fontScale = 2f, onSubscribe = {})
        assertTrue("the button should be below the name", buttonTop() >= nameBottom())
    }

    private fun buttonTop() = composeTestRule.onNodeWithText("Subscribe").getUnclippedBoundsInRoot().top

    private fun nameBottom() = composeTestRule.onNodeWithText(PUBLICATION.name, useUnmergedTree = true).getUnclippedBoundsInRoot().bottom

    private fun assertOpened(
        uri: String,
        target: LinkCardTarget,
    ) {
        assertEquals(listOf(uri), opened)
        assertEquals(listOf(target), targets)
        assertEquals(0, posts)
    }

    private fun setPost(shown: EmbedUi) {
        embed = shown
        composeTestRule.setContent {
            NubecitaTheme {
                PostCard(
                    post = POST.copy(embed = embed),
                    callbacks =
                        PostCallbacks(
                            onTap = { posts++ },
                            onExternalEmbedTap = { uri, target ->
                                opened += uri
                                targets += target
                            },
                            onQuotedPostTap = { quotes++ },
                            onSubscribe = { subscribed += it.id },
                        ),
                )
            }
        }
    }

    private fun setCard(
        embed: EmbedUi.External,
        width: Dp = 360.dp,
        fontScale: Float = 1f,
        cover: MediaCover? = null,
        onSubscribe: (() -> Unit)? = null,
    ) {
        // From a real configuration, as Density(density, fontScale) scales every size alike and Android doesn't.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val density = Density(context.createConfigurationContext(Configuration(context.resources.configuration).also { it.fontScale = fontScale }))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                NubecitaTheme {
                    Box(Modifier.width(width)) {
                        PostCardExternalEmbed(
                            uri = embed.uri,
                            domain = embed.domain,
                            title = embed.title,
                            description = embed.description,
                            thumbUrl = embed.thumbUrl,
                            onTap = { opened += it },
                            cover = cover,
                            standardSite = embed.standardSite,
                            onSubscribe = onSubscribe,
                        )
                    }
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

        val SUBSCRIPTION = SubscriptionUi("at://did:plc:fixed/site.standard.publication/1", isSubscribed = false)

        val SUBSCRIBABLE = PUBLICATION.copy(subscription = SUBSCRIPTION)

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
