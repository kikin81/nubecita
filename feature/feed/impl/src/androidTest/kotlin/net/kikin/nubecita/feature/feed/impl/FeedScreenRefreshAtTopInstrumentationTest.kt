package net.kikin.nubecita.feature.feed.impl

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.feedcache.CachedFeedRow
import net.kikin.nubecita.core.feedcache.FeedRepository
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.feed.impl.testing.FakeFeedRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/**
 * A refresh that lands while the list rests at the top leaves it at the top,
 * on the newest post (nubecita-mj5w).
 *
 * This is the one feed test without a Compose test rule, on purpose. The feed
 * decides "is the list at the top?" in a `SideEffect`, which has to run before
 * the list is measured with the new rows: once measured, the list has followed
 * its first row's key one place down and no longer looks like it was at the
 * top. On a device that order is fixed, because composition and layout are two
 * steps of the same frame.
 *
 * A Compose test rule replaces the frame clock with its own. Composition then
 * runs when the test thread pumps it, while layout still runs on the device's
 * frames, so rows that arrive asynchronously (as Paging's do) can be measured
 * first. Under the rule this scenario failed on every run on an API 35
 * emulator while the feed itself behaved correctly there (nubecita-avdd). Here
 * the activity composes on the real clock, and the semantics are read straight
 * from the view.
 */
@HiltAndroidTest
class FeedScreenRefreshAtTopInstrumentationTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    internal lateinit var feedRepository: FeedRepository

    private val fake: FakeFeedRepository get() = feedRepository as FakeFeedRepository

    private lateinit var scenario: ActivityScenario<HiltTestActivity>

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        if (::scenario.isInitialized) scenario.close()
    }

    @Test
    fun refreshLandingWhileTheReaderIsAtTheTop_showsTheNewestPost() {
        // LazyListState follows the old first row's key, which parks a post
        // arriving above it out of sight.
        val posts = FakeFeedRepository.posts(FIXTURE_SIZE)
        fake.rows = stored(posts.drop(1))
        launchFeed()
        val topOfTheList = awaitTopOf(1)

        fake.rows = stored(posts)
        val topOfTheNewestPost = awaitTopOf(0)

        // Where it is, not only that it is there: under content padding, a post
        // parked above the first row still has a sliver on screen.
        assertEquals(topOfTheList, topOfTheNewestPost, HALF_A_PIXEL)
        assertEquals(emptyList<SemanticsNode>(), nodes { NEW_POSTS_LABEL in it.contentDescriptions() })
    }

    /** [posts] as a refresh stores them: numbered from 0. */
    private fun stored(posts: List<FeedItemUi>): List<CachedFeedRow> = posts.mapIndexed { index, item -> CachedFeedRow.Item(item, position = index) }

    private fun launchFeed() {
        val navState =
            MainShellNavState(
                startRoute = Feed,
                topLevelKeyState = mutableStateOf(Feed),
                backStacks = mapOf<NavKey, NavBackStack<NavKey>>(Feed to NavBackStack(Feed)),
            )
        scenario = ActivityScenario.launch(HiltTestActivity::class.java)
        scenario.onActivity { activity ->
            activity.setContent {
                NubecitaTheme {
                    CompositionLocalProvider(LocalMainShellNavState provides navState) {
                        FeedScreen()
                    }
                }
            }
        }
    }

    /**
     * The top of post [index] in the window, in pixels, once it is on screen
     * and has stopped moving.
     */
    private fun awaitTopOf(index: Int): Float {
        val deadline = System.nanoTime() + WAIT_TIMEOUT_NANOS
        var last: Float? = null
        while (System.nanoTime() < deadline) {
            Thread.sleep(POLL_MILLIS)
            val top = topOf(index)
            if (top != null && top == last) return top
            last = top
        }
        throw AssertionError("post $index did not settle on screen; its last top was $last")
    }

    /** Matches the whole text: as a substring, post 1 is also posts 10 to 19. */
    private fun topOf(index: Int): Float? = nodes { postText(index) in it.texts() }.firstOrNull()?.positionInRoot?.y

    /** The semantics nodes of the feed that match, read on the main thread between frames. */
    private fun nodes(matching: (SemanticsNode) -> Boolean): List<SemanticsNode> {
        var found = emptyList<SemanticsNode>()
        scenario.onActivity { activity ->
            found =
                activity.window.decorView
                    .composeRoots()
                    .flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false) }
                    .filter(matching)
        }
        return found
    }

    private fun View.composeRoots(): List<ViewRootForTest> =
        buildList {
            if (this@composeRoots is ViewRootForTest) add(this@composeRoots)
            if (this@composeRoots is ViewGroup) {
                for (child in 0 until childCount) addAll(getChildAt(child).composeRoots())
            }
        }

    private fun SemanticsNode.texts(): List<String> = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun SemanticsNode.contentDescriptions(): List<String> = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun postText(index: Int) = "scroll fixture post number $index"

    private companion object {
        const val FIXTURE_SIZE = 20
        const val WAIT_TIMEOUT_NANOS = 10_000_000_000L
        const val POLL_MILLIS = 50L
        const val HALF_A_PIXEL = 0.5f

        /** Mirrors `R.string.feed_new_posts`; the pill shows faces, so the label is its only text. */
        const val NEW_POSTS_LABEL = "New posts"
    }
}
