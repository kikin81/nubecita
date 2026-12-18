package net.kikin.nubecita.feature.profile.impl

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import net.kikin.nubecita.core.analytics.NoOpAnalyticsClient
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.billing.EntitlementRepository
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInLauncher
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.VerifierUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.profile.impl.data.ConnectionFollowStore
import net.kikin.nubecita.feature.profile.impl.data.ImageChange
import net.kikin.nubecita.feature.profile.impl.data.ProfileHeaderWithViewer
import net.kikin.nubecita.feature.profile.impl.data.ProfileRepository
import net.kikin.nubecita.feature.profile.impl.data.ProfileTabPage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant
import net.kikin.nubecita.designsystem.R as DesignsystemR

/**
 * A guest's like on a Profile Posts-tab card reaches `LocalSignInLauncher`:
 * the handler emits `InteractionEffect.RequireSignIn`, and the shared
 * `rememberPostInteractions` collector hands its action and trigger to the
 * launcher instead of writing anything. The real handler's signed-out branch
 * is unit-tested in `DefaultPostInteractionHandlerTest`; this pins the
 * forwarding on one surface. Setup mirrors
 * `ProfileScreenPostsTabOverflowReportInstrumentationTest`.
 */
@HiltAndroidTest
class ProfileScreenGuestLikeInstrumentationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun guestLike_asksTheSignInLauncherToFinishTheLike() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val likeLabel = context.getString(DesignsystemR.string.postcard_action_like)

        val targetUri = "at://did:plc:author/app.bsky.feed.post/guest1"
        val targetCid = "bafyreitestguestcid"
        val postText = "Sample post for the guest like test"
        val targetPost =
            PostUi(
                id = targetUri,
                cid = targetCid,
                author =
                    AuthorUi(
                        did = "did:plc:author",
                        handle = "author.bsky.social",
                        displayName = "Author",
                        avatarUrl = null,
                    ),
                createdAt = Instant.parse("2026-05-19T10:00:00Z"),
                text = postText,
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            )
        val header =
            ProfileHeaderUi(
                did = "did:plc:author",
                handle = "author.bsky.social",
                displayName = "Author",
                avatarUrl = null,
                bannerUrl = null,
                bio = null,
                location = null,
                website = null,
                joinedAt = null,
                postsCount = 1L,
                followersCount = 0L,
                followsCount = 0L,
            )
        val fakeRepo =
            object : ProfileRepository {
                override val ownProfileUpdates = MutableSharedFlow<Unit>()

                override suspend fun updateProfile(
                    displayName: String?,
                    description: String?,
                    avatar: ImageChange,
                    banner: ImageChange,
                    links: net.kikin.nubecita.feature.profile.impl.data.LinksChange,
                    pronouns: String?,
                ): Result<Unit> = Result.success(Unit)

                override suspend fun fetchOwnLinks(): Result<List<net.kikin.nubecita.feature.profile.impl.data.EditableProfileLink>> = Result.success(emptyList())

                override suspend fun fetchHeader(actor: String): Result<ProfileHeaderWithViewer> = Result.success(ProfileHeaderWithViewer(header, ViewerRelationship.NotFollowing()))

                override suspend fun resolveVerifiers(refs: ImmutableList<VerifierRef>): Result<ImmutableList<VerifierUi>> = Result.success(persistentListOf())

                override suspend fun fetchTab(
                    actor: String,
                    tab: ProfileTab,
                    cursor: String?,
                    limit: Int,
                ): Result<ProfileTabPage> =
                    when (tab) {
                        // Populate Posts with the target. Replies / Media stay
                        // empty so the screen lands on a single-post Posts tab.
                        ProfileTab.Posts ->
                            Result.success(
                                ProfileTabPage(
                                    items = persistentListOf(TabItemUi.Post(targetPost)),
                                    nextCursor = null,
                                ),
                            )
                        else -> Result.success(ProfileTabPage(nextCursor = null))
                    }

                override suspend fun follow(subjectDid: String): Result<String> = Result.failure(UnsupportedOperationException("not exercised"))

                override suspend fun unfollow(followUri: String): Result<Unit> = Result.failure(UnsupportedOperationException("not exercised"))
            }
        val sessionProvider =
            mockk<SessionStateProvider>(relaxed = true).also {
                every { it.state } returns
                    MutableStateFlow(
                        SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer"),
                    )
            }
        val cache =
            mockk<PostInteractionsCache>(relaxed = true).also {
                every { it.state } returns MutableStateFlow(persistentMapOf())
                coEvery { it.toggleLike(any(), any()) } returns Result.success(Unit)
                coEvery { it.toggleRepost(any(), any()) } returns Result.success(Unit)
            }
        val entitlementRepository =
            mockk<EntitlementRepository>(relaxed = true).also {
                every { it.isPro } returns MutableStateFlow(false)
            }
        val viewModel =
            ProfileViewModel(
                route = Profile(handle = header.handle),
                repository = fakeRepo,
                sessionStateProvider = sessionProvider,
                postInteractionsCache = cache,
                entitlementRepository = entitlementRepository,
                analytics = NoOpAnalyticsClient(),
                muteRepository = mockk(relaxed = true),
                handler = FakePostInteractionHandler().apply { guest = true },
                postRepository = mockk(relaxed = true),
                outgoingPostStore =
                    mockk {
                        every { posts } returns MutableStateFlow(persistentListOf())
                    },
                followStore = ConnectionFollowStore(),
            )

        val profileRoot: NavKey = Profile(handle = header.handle)
        val navState =
            MainShellNavState(
                startRoute = profileRoot,
                topLevelKeyState = mutableStateOf(profileRoot),
                backStacks = mapOf<NavKey, NavBackStack<NavKey>>(profileRoot to NavBackStack(profileRoot)),
            )

        val requests = mutableListOf<Pair<PendingAction, SignInTrigger>>()
        val launcher =
            object : SignInLauncher {
                override fun request(
                    action: PendingAction,
                    trigger: SignInTrigger,
                ) {
                    requests += action to trigger
                }

                override fun promptShown(trigger: SignInTrigger) = Unit

                override fun signIn(trigger: SignInTrigger) = Unit
            }

        composeTestRule.setContent {
            // ProfileScreen reads LocalMainShellNavState unconditionally
            // (back-handler wiring); the local has no default. Provide
            // explicitly so first composition doesn't crash before the
            // Posts tab renders. See ProfileScreenOverflowReportInstrumentationTest
            // for the same setup; sibling test for the hero-overflow path.
            NubecitaTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalMainShellNavState provides navState,
                    LocalSignInLauncher provides launcher,
                ) {
                    ProfileScreen(
                        viewModel = viewModel,
                        onNavigateToPost = {},
                        onNavigateToProfile = {},
                        onNavigateToSettings = {},
                        onNavigateToBookmarks = {},
                        onNavigateToMessage = {},
                        onNavigateToMediaViewer = { _, _ -> },
                        onNavigateToVideoPlayer = {},
                        onNavigateTo = { key -> navState.add(key) },
                    )
                }
            }
        }

        // Wait for the Posts-tab PostCard to render — its body text is the
        // signal that the tab body has resolved its `Loaded` status from
        // the fake repo's first emission.
        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) {
            composeTestRule
                .onAllNodes(hasText(postText, substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeTestRule
            .onAllNodesWithContentDescription(likeLabel, useUnmergedTree = true)[0]
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = WAIT_TIMEOUT_MILLIS) { requests.isNotEmpty() }
        assertEquals(listOf(PendingAction.Like(uri = targetUri, cid = targetCid) to SignInTrigger.Like), requests)
        // Asking for sign-in pushes nothing onto the tab.
        assertEquals(listOf<NavKey>(profileRoot), navState.backStack.toList())
    }

    private companion object {
        const val WAIT_TIMEOUT_MILLIS = 5_000L
    }
}
