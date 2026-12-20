package net.kikin.nubecita.feature.profile.impl

import app.cash.turbine.test
import io.github.kikin81.atproto.runtime.XrpcError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.actors.MuteRepository
import net.kikin.nubecita.core.analytics.ActorAction
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.InteractActor
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.billing.EntitlementRepository
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.posting.OutgoingPost
import net.kikin.nubecita.core.posting.OutgoingPostStatus
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.PostDraft
import net.kikin.nubecita.core.postinteractions.InteractionEffect
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.SignedInOnlyProfileException
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.data.models.VerifierUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.profile.api.ProfileConnections
import net.kikin.nubecita.feature.profile.api.ProfileConnectionsTab
import net.kikin.nubecita.feature.profile.impl.data.ConnectionFollowStore
import net.kikin.nubecita.feature.profile.impl.data.ProfileHeaderWithViewer
import net.kikin.nubecita.feature.profile.impl.data.ProfileRepository
import net.kikin.nubecita.feature.profile.impl.data.ProfileTabPage
import net.kikin.nubecita.feature.search.api.Hashtag
import net.kikin.nubecita.feature.videos.api.VideoFeed
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant

/**
 * Behavior tests for [ProfileViewModel]. Mirrors the structure of
 * `PostDetailViewModelTest` — fake repository, `MainDispatcherExtension`
 * for `runTest`, Turbine for effect collection.
 *
 * Each test asserts one ViewModel invariant from the
 * `feature-profile/spec.md` capability spec.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ProfileViewModelTest {
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    @Test
    fun `own-profile init kicks off five concurrent loads (header + four tabs incl likes)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeProfileRepository()
            newVm(repo = repo) // route handle == null -> own profile
            advanceUntilIdle()

            assertEquals(1, repo.headerCalls.get(), "header MUST be loaded exactly once on init")
            assertEquals(1, repo.tabCalls[ProfileTab.Posts]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Replies]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Media]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Likes]?.get(), "own profile MUST eager-load the Likes tab")
        }

    @Test
    fun `EditTapped carries the header's pronouns into the editor route`() =
        runTest(mainDispatcher.dispatcher) {
            // The editor always writes its pronouns back; a route without them
            // would erase the user's pronouns on any unrelated edit.
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER.copy(pronouns = "he/him"), ViewerRelationship.None)),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.EditTapped)
                val effect = awaitItem() as ProfileEffect.NavigateTo
                assertEquals("he/him", (effect.key as net.kikin.nubecita.feature.profile.api.EditProfile).pronouns)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `a cached header renders before the network header arrives`() =
        runTest(mainDispatcher.dispatcher) {
            val cached = SAMPLE_HEADER.copy(displayName = "Cached Alice", pronouns = "she/her")
            val repo =
                FakeProfileRepository().apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(cached, ViewerRelationship.None)
                    headerGate = kotlinx.coroutines.CompletableDeferred()
                }
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            assertEquals(
                "Cached Alice",
                vm.uiState.value.header
                    ?.displayName,
                "cached header MUST render while the fetch is in flight",
            )
            assertNull(vm.uiState.value.headerError)

            repo.headerGate?.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                SAMPLE_HEADER.displayName,
                vm.uiState.value.header
                    ?.displayName,
                "the fresh header MUST replace the cached one",
            )
        }

    @Test
    fun `Edit and Follow are inert while the header is only from cache`() =
        runTest(mainDispatcher.dispatcher) {
            // A cached header can be stale: editing would write stale fields
            // back, and following could duplicate or orphan a follow record.
            val own =
                FakeProfileRepository().apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)
                    headerGate = kotlinx.coroutines.CompletableDeferred()
                }
            val ownVm = newVm(repo = own)
            advanceUntilIdle()
            assertTrue(ownVm.uiState.value.isShowingCachedHeader)
            ownVm.effects.test {
                ownVm.handleEvent(ProfileEvent.EditTapped)
                advanceUntilIdle()
                expectNoEvents()
            }

            val other =
                FakeProfileRepository().apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.NotFollowing(isPending = false))
                    headerGate = kotlinx.coroutines.CompletableDeferred()
                }
            val otherVm = newVm(repo = other, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()
            otherVm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()
            assertEquals(0, other.followCalls.get(), "no follow write from a cached relationship")
        }

    @Test
    fun `a fresh header clears the cached flag`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository().apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)
                }
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            assertEquals(false, vm.uiState.value.isShowingCachedHeader)
        }

    @Test
    fun `a transient failure after a cached header keeps the header and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(headerWithViewerResult = Result.failure(IOException("offline"))).apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)
                }
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))

            vm.effects.test {
                advanceUntilIdle()
                assertTrue(awaitItem() is ProfileEffect.ShowError)
                cancelAndIgnoreRemainingEvents()
            }
            assertNotNull(vm.uiState.value.header, "a cached header MUST stay up through a transient failure")
            assertNull(vm.uiState.value.headerError, "no error screen over a cached header")
        }

    @Test
    fun `a definitive gone failure after a cached header shows the error state`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.failure(XrpcError("AccountDeactivated", "Account is deactivated", 400)),
                ).apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)
                }
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            assertNull(vm.uiState.value.header, "a gone profile MUST NOT stay up from cache")
            assertNotNull(vm.uiState.value.headerError)
        }

    @Test
    fun `a signed-in-only profile is taken down over a cached header and says why`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(headerWithViewerResult = Result.failure(SignedInOnlyProfileException())).apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)
                }
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            assertNull(vm.uiState.value.header, "a profile the reader may not see MUST NOT stay up from cache")
            assertEquals(ProfileError.SignedInOnly, vm.uiState.value.headerError)
        }

    @Test
    fun `other-profile init skips the own-profile-only Likes tab`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeProfileRepository()
            newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            assertEquals(1, repo.tabCalls[ProfileTab.Posts]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Replies]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Media]?.get())
            assertEquals(
                0,
                repo.tabCalls[ProfileTab.Likes]?.get(),
                "Likes (getActorLikes) is private — MUST NOT load on another user's profile",
            )
        }

    @Test
    fun `a guest on someone's profile gets Posts, Replies and Media and no Likes tab`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeProfileRepository()
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"), sessionState = SessionState.SignedOut)
            advanceUntilIdle()

            // ownProfile drives the pill row (rememberProfilePillTabs): false
            // leaves Likes out, and getActorLikes, which needs a session, is
            // never asked for.
            assertFalse(vm.uiState.value.ownProfile)
            assertEquals(1, repo.tabCalls[ProfileTab.Posts]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Replies]?.get())
            assertEquals(1, repo.tabCalls[ProfileTab.Media]?.get())
            assertEquals(0, repo.tabCalls[ProfileTab.Likes]?.get())
        }

    @Test
    fun `signing in re-reads the header and the loaded tabs and keeps them up meanwhile`() =
        runTest(mainDispatcher.dispatcher) {
            val asGuest = TabItemUi.Post(samplePostUi(id = "at://post-A"))
            val asAccount = TabItemUi.Post(samplePostUi(id = "at://post-B"))
            val repo =
                FakeProfileRepository(
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to Result.success(ProfileTabPage(items = persistentListOf(asGuest), nextCursor = null)),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val session = MutableStateFlow<SessionState>(SessionState.SignedOut)
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"), sessionFlow = session)
            advanceUntilIdle()

            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            repo.headerGate = gate
            repo.tabResults =
                repo.tabResults + (ProfileTab.Posts to Result.success(ProfileTabPage(items = persistentListOf(asAccount), nextCursor = null)))
            session.value = SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer123")
            advanceUntilIdle()

            // The header read is still out; the guest's header has not gone.
            assertEquals(SAMPLE_HEADER, vm.uiState.value.header)
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(2, repo.headerCalls.get())
            ProfileTab.entries.filter { it != ProfileTab.Likes }.forEach { tab ->
                assertEquals(2, repo.tabCalls.getValue(tab).get(), "$tab is re-read")
            }
            val posts = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            assertEquals(listOf(asAccount), posts.items)
            assertFalse(posts.isRefreshing)
        }

    @Test
    fun `own-profile save signal refetches the header`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeProfileRepository()
            newVm(repo = repo) // route handle == null -> own profile
            advanceUntilIdle()
            assertEquals(1, repo.headerCalls.get(), "init loads the header once")

            repo.emitOwnProfileUpdate()
            advanceUntilIdle()

            assertEquals(2, repo.headerCalls.get(), "an own-profile save MUST refetch the header")
        }

    @Test
    fun `other-actor profile ignores the own-profile save signal`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = FakeProfileRepository()
            newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()
            assertEquals(1, repo.headerCalls.get())

            repo.emitOwnProfileUpdate()
            advanceUntilIdle()

            assertEquals(1, repo.headerCalls.get(), "a save can only target the OWN profile; skip refetch here")
        }

    @Test
    fun `own profile with Pro entitlement shows the supporter badge`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository(), route = Profile(handle = null), isPro = true)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(state.isProSupporter, "isProSupporter MUST mirror isPro == true")
            assertTrue(state.ownProfile, "route handle == null MUST be the own profile")
            assertTrue(state.showSupporterBadge, "own profile + Pro MUST show the badge")
        }

    @Test
    fun `own profile without Pro entitlement hides the supporter badge`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository(), route = Profile(handle = null), isPro = false)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertFalse(state.isProSupporter, "isProSupporter MUST mirror isPro == false")
            assertFalse(state.showSupporterBadge, "own profile + non-Pro MUST hide the badge")
        }

    @Test
    fun `other-user profile with Pro entitlement still hides the supporter badge`() =
        runTest(mainDispatcher.dispatcher) {
            // Tier 1 is self-visible only: even a Pro viewer sees no badge on
            // someone else's profile. The ownProfile gate (not isPro) is what
            // suppresses it here.
            val vm =
                newVm(repo = FakeProfileRepository(), route = Profile(handle = "alice.bsky.social"), isPro = true)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(state.isProSupporter, "isProSupporter still mirrors the viewer's isPro == true")
            assertFalse(state.ownProfile, "a non-null route handle MUST be an other-user profile")
            assertFalse(state.showSupporterBadge, "other-user profile MUST hide the badge regardless of Pro")
        }

    @Test
    fun `other-user profile without Pro entitlement hides the supporter badge`() =
        runTest(mainDispatcher.dispatcher) {
            val vm =
                newVm(repo = FakeProfileRepository(), route = Profile(handle = "alice.bsky.social"), isPro = false)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.showSupporterBadge, "other-user profile + non-Pro MUST hide the badge")
        }

    @Test
    fun `per-tab independent failure leaves siblings intact`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to Result.success(EMPTY_PAGE),
                            ProfileTab.Replies to Result.failure(IOException("net down")),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertNotNull(state.header, "header MUST load when its own call succeeds")
            assertTrue(state.postsStatus is TabLoadStatus.Loaded, "posts MUST be Loaded")
            assertTrue(state.repliesStatus is TabLoadStatus.InitialError, "replies MUST be InitialError")
            assertEquals(
                ProfileError.Network,
                (state.repliesStatus as TabLoadStatus.InitialError).error,
                "IOException MUST map to ProfileError.Network",
            )
            assertTrue(state.mediaStatus is TabLoadStatus.Loaded, "media MUST be Loaded")
        }

    @Test
    fun `self-handle tap is a silent no-op`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "alice.bsky.social"),
                                ViewerRelationship.None,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.HandleTapped("alice.bsky.social"))
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    // Regression: a @mention routes through HandleTapped carrying a DID (not a
    // handle). Tapping a self-mention on the profile you're viewing must still be
    // a no-op — the guard has to match the header DID, not only the handle.

    @Test
    fun `TagTapped emits NavigateTo the Hashtag route with the author`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.TagTapped("Kotlin", "bob.bsky.social"))

                assertEquals(ProfileEffect.NavigateTo(Hashtag("Kotlin", "bob.bsky.social")), awaitItem())
            }
        }

    @Test
    fun `self-mention DID tap is a silent no-op`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "alice.bsky.social"),
                                ViewerRelationship.None,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                // SAMPLE_HEADER.did — the DID of the profile currently on screen.
                vm.handleEvent(ProfileEvent.HandleTapped("did:plc:alice"))
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `cross-handle tap emits NavigateToProfile`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "alice.bsky.social"),
                                ViewerRelationship.None,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.HandleTapped("bob.bsky.social"))
                val effect = awaitItem()
                assertEquals(ProfileEffect.NavigateToProfile("bob.bsky.social"), effect)
                cancelAndIgnoreRemainingEvents()
            }
        }

    private fun connectionsRepo(header: ProfileHeaderUi = SAMPLE_HEADER) =
        FakeProfileRepository(
            headerWithViewerResult = Result.success(ProfileHeaderWithViewer(header, ViewerRelationship.NotFollowing())),
            tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
        )

    @Test
    fun `following from the profile reaches the shared store`() =
        runTest(mainDispatcher.dispatcher) {
            val store = ConnectionFollowStore()
            val header = SAMPLE_HEADER.copy(did = "did:plc:bob")
            val vm = newVm(repo = connectionsRepo(header), route = Profile(handle = "bob.bsky.social"), followStore = store)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()

            assertTrue(store.committed.value["did:plc:bob"] != null)
        }

    /** The screen asks for a review on this; a follow that failed is no positive moment. */
    @Test
    fun `a committed follow is a positive moment`() =
        runTest(mainDispatcher.dispatcher) {
            val header = SAMPLE_HEADER.copy(did = "did:plc:bob")
            val vm = newVm(repo = connectionsRepo(header), route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.FollowTapped)
                advanceUntilIdle()
                assertEquals(ProfileEffect.FollowCommitted, awaitItem())
            }
        }

    @Test
    fun `a failed follow doesn't reach the shared store`() =
        runTest(mainDispatcher.dispatcher) {
            val store = ConnectionFollowStore()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.NotFollowing())),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    followResult = Result.failure(IOException("net down")),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), followStore = store)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()

            assertTrue(store.committed.value.isEmpty())
        }

    @Test
    fun `unfollowing from the profile reaches the shared store`() =
        runTest(mainDispatcher.dispatcher) {
            val store = ConnectionFollowStore()
            val header = SAMPLE_HEADER.copy(did = "did:plc:bob")
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(header, ViewerRelationship.Following(followUri = "at://follow"))),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), followStore = store)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()

            assertTrue(store.committed.value.containsKey("did:plc:bob"))
            assertEquals(null, store.committed.value["did:plc:bob"])
        }

    @Test
    fun `tapping followers emits a route with the header's did, name and counts`() =
        runTest(mainDispatcher.dispatcher) {
            val header = SAMPLE_HEADER.copy(did = "did:plc:bob", displayName = "Bob", followersCount = 12, followsCount = 7)
            val vm = newVm(repo = connectionsRepo(header), route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Followers))

                assertEquals(
                    ProfileEffect.NavigateTo(
                        ProfileConnections(
                            actor = "did:plc:bob",
                            initialTab = ProfileConnectionsTab.Followers,
                            title = "Bob",
                            followersCount = 12,
                            followsCount = 7,
                        ),
                    ),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `tapping following opens that tab`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = connectionsRepo(), route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Following))

                val effect = awaitItem() as ProfileEffect.NavigateTo
                assertEquals(ProfileConnectionsTab.Following, (effect.key as ProfileConnections).initialTab)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `the connections title falls back to the handle without a display name`() =
        runTest(mainDispatcher.dispatcher) {
            val header = SAMPLE_HEADER.copy(handle = "bob.bsky.social", displayName = " ")
            val vm = newVm(repo = connectionsRepo(header), route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Followers))

                val effect = awaitItem() as ProfileEffect.NavigateTo
                assertEquals("bob.bsky.social", (effect.key as ProfileConnections).title)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `nothing is emitted before the header loads`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = connectionsRepo(), route = Profile(handle = "bob.bsky.social"))

            vm.effects.test {
                vm.handleEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Followers))

                expectNoEvents()
            }
        }

    @Test
    fun `a guest's follow asks for sign-in for that account and writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"), sessionState = SessionState.SignedOut)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.FollowTapped)
                advanceUntilIdle()

                assertEquals(ProfileEffect.RequireSignIn(PendingAction.Follow("did:plc:alice"), SignInTrigger.Follow), awaitItem())
            }
            assertEquals(0, repo.followCalls.get())
            assertEquals(ViewerRelationship.None, vm.uiState.value.viewerRelationship)
        }

    @Test
    fun `a guest's hero mute asks for sign-in and writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm =
                newVm(repo = repo, route = Profile(handle = "alice.bsky.social"), sessionState = SessionState.SignedOut, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.HeroMuteTapped)
                advanceUntilIdle()

                assertEquals(ProfileEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other), awaitItem())
            }
            assertEquals(0, fakeMuteRepo.muteCalls.get())
            assertFalse(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
            )
        }

    @Test
    fun `a guest's mute from a post menu goes to the handler, not the mute repository`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val handler = FakePostInteractionHandler().apply { guest = true }
            val vm =
                newVm(
                    repo = FakeProfileRepository(),
                    route = Profile(handle = "alice.bsky.social"),
                    sessionState = SessionState.SignedOut,
                    muteRepository = fakeMuteRepo,
                    handler = handler,
                )
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.OnPostOverflowAction(samplePostUi(id = "at://did:plc:t/app.bsky.feed.post/p1"), PostOverflowAction.MuteAuthor))
            advanceUntilIdle()

            assertEquals(listOf(PostOverflowAction.MuteAuthor), handler.overflowActions)
            assertEquals(0, fakeMuteRepo.muteCalls.get())
        }

    @Test
    fun `FollowTapped on NotFollowing optimistically flips to Following pending then commits the wire AT-URI`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    followResult = Result.success(SAMPLE_FOLLOW_URI),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            // Tap; gate the repo so the test can observe the pending state in
            // between the optimistic flip and the wire commit.
            repo.gateFollow = true
            vm.handleEvent(ProfileEvent.FollowTapped)
            // The optimistic flip is synchronous on the dispatcher.
            mainDispatcher.dispatcher.scheduler.runCurrent()
            assertEquals(
                ViewerRelationship.Following(followUri = null, isPending = true),
                vm.uiState.value.viewerRelationship,
                "FollowTapped MUST optimistically flip to Following(pending=true) before the wire call returns",
            )

            // Release the gate and let the success commit.
            repo.releaseFollow()
            advanceUntilIdle()
            assertEquals(
                ViewerRelationship.Following(followUri = SAMPLE_FOLLOW_URI, isPending = false),
                vm.uiState.value.viewerRelationship,
                "follow success MUST commit the wire AT-URI and clear pending",
            )
            assertEquals(1, repo.followCalls.get(), "exactly one follow call MUST be issued")
            assertEquals("did:plc:alice", repo.lastFollowSubject, "follow MUST target the rendered profile's DID")
        }

    @Test
    fun `FollowTapped on Following optimistically flips to NotFollowing pending then commits unfollow`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                SAMPLE_FOLLOWING,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    unfollowResult = Result.success(Unit),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            repo.gateUnfollow = true
            vm.handleEvent(ProfileEvent.FollowTapped)
            mainDispatcher.dispatcher.scheduler.runCurrent()
            assertEquals(
                ViewerRelationship.NotFollowing(isPending = true),
                vm.uiState.value.viewerRelationship,
                "FollowTapped on Following MUST optimistically flip to NotFollowing(pending=true)",
            )

            repo.releaseUnfollow()
            advanceUntilIdle()
            assertEquals(
                ViewerRelationship.NotFollowing(isPending = false),
                vm.uiState.value.viewerRelationship,
                "unfollow success MUST clear pending on NotFollowing",
            )
            assertEquals(1, repo.unfollowCalls.get(), "exactly one unfollow call MUST be issued")
            assertEquals(
                SAMPLE_FOLLOW_URI,
                repo.lastUnfollowUri,
                "unfollow MUST target the AT-URI carried on the prior Following state",
            )
        }

    @Test
    fun `FollowTapped failure rolls back to the prior relationship and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    followResult = Result.failure(IOException("net down")),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.FollowTapped)
                advanceUntilIdle()
                val effect = awaitItem()
                assertTrue(effect is ProfileEffect.ShowError, "follow failure MUST surface ShowError")
                assertEquals(
                    ProfileError.Network,
                    (effect as ProfileEffect.ShowError).error,
                    "IOException MUST map to ProfileError.Network",
                )
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(
                ViewerRelationship.NotFollowing(),
                vm.uiState.value.viewerRelationship,
                "follow failure MUST roll back to the prior relationship",
            )
        }

    @Test
    fun `unfollow failure rolls back to Following with the original AT-URI`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                SAMPLE_FOLLOWING,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    unfollowResult = Result.failure(IOException("net down")),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.FollowTapped)
                advanceUntilIdle()
                val effect = awaitItem()
                assertTrue(effect is ProfileEffect.ShowError)
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(
                SAMPLE_FOLLOWING,
                vm.uiState.value.viewerRelationship,
                "unfollow failure MUST restore Following with the original AT-URI so a retry can target it",
            )
        }

    @Test
    fun `double-tap during pending is single-flighted`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    followResult = Result.success(SAMPLE_FOLLOW_URI),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            repo.gateFollow = true
            vm.handleEvent(ProfileEvent.FollowTapped)
            mainDispatcher.dispatcher.scheduler.runCurrent()
            // Second tap while pending — must NOT issue a second follow call.
            vm.handleEvent(ProfileEvent.FollowTapped)
            mainDispatcher.dispatcher.scheduler.runCurrent()

            repo.releaseFollow()
            advanceUntilIdle()

            assertEquals(
                1,
                repo.followCalls.get(),
                "double-tap during pending MUST NOT fan out into a second follow call",
            )
        }

    @Test
    fun `FollowTapped on Self is a silent no-op (own profile)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = null))
            advanceUntilIdle()
            assertEquals(ViewerRelationship.Self, vm.uiState.value.viewerRelationship)

            vm.effects.test {
                vm.handleEvent(ProfileEvent.FollowTapped)
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(0, repo.followCalls.get(), "FollowTapped on Self MUST NOT call follow")
            assertEquals(0, repo.unfollowCalls.get(), "FollowTapped on Self MUST NOT call unfollow")
            assertEquals(ViewerRelationship.Self, vm.uiState.value.viewerRelationship)
        }

    @Test
    fun `TabSelected does not re-fetch when target tab is already Loaded`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            val priorRepliesCalls = repo.tabCalls[ProfileTab.Replies]!!.get()

            vm.handleEvent(ProfileEvent.TabSelected(ProfileTab.Replies))
            advanceUntilIdle()

            assertEquals(ProfileTab.Replies, vm.uiState.value.selectedTab)
            assertEquals(
                priorRepliesCalls,
                repo.tabCalls[ProfileTab.Replies]!!.get(),
                "Tab switch to an already-Loaded tab MUST NOT re-fetch",
            )
        }

    @Test
    fun `LoadMore issues a getAuthorFeed call with the correct per-tab cursor`() =
        runTest(mainDispatcher.dispatcher) {
            // First page returns a cursor; LoadMore re-issues with that cursor.
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to Result.success(ProfileTabPage(items = persistentListOf(), nextCursor = "cursor-page-2")),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()
            // After init, Posts cursor should be the one from page-1's response.
            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            assertEquals("cursor-page-2", loaded.cursor)

            vm.handleEvent(ProfileEvent.LoadMore(ProfileTab.Posts))
            advanceUntilIdle()

            // Repository MUST have been called for Posts with cursor=cursor-page-2.
            assertEquals(
                "cursor-page-2",
                repo.lastTabCursor[ProfileTab.Posts],
                "LoadMore MUST pass the tab's current cursor to the repository",
            )
            // Other tab cursors MUST be untouched (per the spec scenario).
            assertNull(repo.lastTabCursor[ProfileTab.Replies], "Replies cursor MUST be unchanged by Posts LoadMore")
            assertNull(repo.lastTabCursor[ProfileTab.Media], "Media cursor MUST be unchanged by Posts LoadMore")
        }

    @Test
    fun `LoadMore drops items with duplicate postUri from the new page`() =
        runTest(mainDispatcher.dispatcher) {
            val postA = TabItemUi.Post(samplePostUi(id = "at://post-A"))
            val postB = TabItemUi.Post(samplePostUi(id = "at://post-B"))
            val initialPage =
                ProfileTabPage(
                    items = persistentListOf(postA),
                    nextCursor = "c1",
                )

            // Server returns postA again (duplicate) and a new postB in the next page.
            // Reproduces the race / server-overlap shape that would otherwise crash LazyColumn.
            val nextPage =
                ProfileTabPage(
                    items = persistentListOf(postA, postB),
                    nextCursor = null,
                )

            val repo =
                FakeProfileRepository(
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to Result.success(initialPage),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            // Setup repo for next call
            repo.tabResults =
                mapOf(
                    ProfileTab.Posts to Result.success(nextPage),
                    ProfileTab.Replies to Result.success(EMPTY_PAGE),
                    ProfileTab.Media to Result.success(EMPTY_PAGE),
                )

            vm.handleEvent(ProfileEvent.LoadMore(ProfileTab.Posts))
            advanceUntilIdle()

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            // MUST only have postA once, followed by postB.
            assertEquals(2, loaded.items.size)
            assertEquals(listOf("at://post-A", "at://post-B"), loaded.items.map { it.postUri })
        }

    @Test
    fun `initial load keeps an authors original post and their own repost as two entries`() =
        runTest(mainDispatcher.dispatcher) {
            // Same post twice: the original (no reposter) and the author's
            // own repost (reposterDid set). They share a postUri but have
            // distinct keys, so the dedup keeps both — matching bsky.app and
            // avoiding the duplicate-slot-key crash without dropping a row.
            val original = TabItemUi.Post(samplePostUi(id = "at://post-A"))
            val selfRepost = TabItemUi.Post(samplePostUi(id = "at://post-A"), reposterDid = "did:plc:fake")
            val repo =
                FakeProfileRepository(
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(original, selfRepost),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            assertEquals(2, loaded.items.size)
            assertEquals(listOf("at://post-A", "at://post-A"), loaded.items.map { it.postUri })
            assertEquals(
                listOf("at://post-A", "repost:did:plc:fake:at://post-A"),
                loaded.items.map { it.key },
            )
        }

    @Test
    fun `RetryTab re-launches initial tab load for the named tab`() =
        runTest(mainDispatcher.dispatcher) {
            // First call fails (initial load), second call succeeds (the retry).
            val firstResult = Result.failure<ProfileTabPage>(IOException("net down"))
            val secondResult = Result.success(EMPTY_PAGE)
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to firstResult,
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.postsStatus is TabLoadStatus.InitialError,
                "after init the Posts tab MUST be in InitialError",
            )
            // Flip the fake's result for the next call.
            repo.tabResults =
                repo.tabResults.toMutableMap().apply {
                    put(ProfileTab.Posts, secondResult)
                }
            val priorPostsCalls = repo.tabCalls[ProfileTab.Posts]!!.get()

            vm.handleEvent(ProfileEvent.RetryTab(ProfileTab.Posts))
            advanceUntilIdle()

            assertEquals(
                priorPostsCalls + 1,
                repo.tabCalls[ProfileTab.Posts]!!.get(),
                "RetryTab MUST issue exactly one additional fetchTab call",
            )
            assertTrue(
                vm.uiState.value.postsStatus is TabLoadStatus.Loaded,
                "after RetryTab succeeds the Posts tab MUST be in Loaded",
            )
        }

    @Test
    fun `LoadMore on Replies does not touch Posts or Media cursors`() =
        runTest(mainDispatcher.dispatcher) {
            // All three tabs Loaded with a non-null cursor so LoadMore is legal on each.
            val pagedPage = ProfileTabPage(items = persistentListOf(), nextCursor = "next-cursor")
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(pagedPage) },
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()
            val priorPostsCalls = repo.tabCalls[ProfileTab.Posts]!!.get()
            val priorMediaCalls = repo.tabCalls[ProfileTab.Media]!!.get()

            vm.handleEvent(ProfileEvent.LoadMore(ProfileTab.Replies))
            advanceUntilIdle()

            assertEquals(
                priorPostsCalls,
                repo.tabCalls[ProfileTab.Posts]!!.get(),
                "Replies LoadMore MUST NOT issue a Posts fetch",
            )
            assertEquals(
                priorMediaCalls,
                repo.tabCalls[ProfileTab.Media]!!.get(),
                "Replies LoadMore MUST NOT issue a Media fetch",
            )
            assertEquals(
                "next-cursor",
                repo.lastTabCursor[ProfileTab.Replies],
                "Replies LoadMore MUST pass the Replies cursor",
            )
            assertNull(
                repo.lastTabCursor[ProfileTab.Posts],
                "Replies LoadMore MUST NOT touch Posts cursor",
            )
            assertNull(
                repo.lastTabCursor[ProfileTab.Media],
                "Replies LoadMore MUST NOT touch Media cursor",
            )
        }

    @Test
    fun `Media tab PostTapped emits NavigateToPost effect with the tapped postUri`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.TabSelected(ProfileTab.Media))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.PostTapped("at://did:plc:alice/post/abc"))
                val effect = awaitItem()
                assertEquals(
                    ProfileEffect.NavigateToPost("at://did:plc:alice/post/abc"),
                    effect,
                    "Media-tab PostTapped MUST emit the same NavigateToPost effect shape as Posts-tab PostTapped",
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnImageTapped emits NavigateToMediaViewer with the tapped post's URI and image index`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()
            val post = samplePostUi(id = "at://did:plc:alice/post/imgs", cid = "bafyI")

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnImageTapped(post = post, imageIndex = 2))
                val effect = awaitItem()
                assertEquals(
                    ProfileEffect.NavigateToMediaViewer(postUri = post.id, imageIndex = 2),
                    effect,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnQuotedImageTapped emits NavigateToMediaViewer with the quoted post's URI`() =
        runTest(mainDispatcher.dispatcher) {
            // A tap on a quoted post's own image opens the media viewer for the
            // QUOTED post — distinct from OnQuotedPostTapped (opens its detail).
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()
            val quotedUri = "at://did:plc:other/app.bsky.feed.post/q1"

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnQuotedImageTapped(quotedPostUri = quotedUri, imageIndex = 3))
                val effect = awaitItem()
                assertEquals(
                    ProfileEffect.NavigateToMediaViewer(postUri = quotedUri, imageIndex = 3),
                    effect,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnQuotedPostTapped emits NavigateToPost with the quoted post's URI`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()
            val quotedUri = "at://did:plc:other/app.bsky.feed.post/q1"

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnQuotedPostTapped(quotedUri))
                val effect = awaitItem()
                assertEquals(ProfileEffect.NavigateToPost(quotedUri), effect)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnMediaCellTapped emits NavigateToMediaViewer at imageIndex 0`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()

            vm.effects.test {
                // Media cells in the grid render one thumb per post (the
                // post's first image). Tapping the cell opens the carousel
                // at index 0 — the same image the thumb is showing.
                vm.handleEvent(ProfileEvent.OnMediaCellTapped(postUri = "at://did:plc:alice/post/m1"))
                val effect = awaitItem()
                assertEquals(
                    ProfileEffect.NavigateToMediaViewer(postUri = "at://did:plc:alice/post/m1", imageIndex = 0),
                    effect,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun onMediaCellTapped_video_navigatesToVideoFeedForThisAuthor() =
        runTest(mainDispatcher.dispatcher) {
            // Own-profile route (handle = null) resolves via resolveActor() to
            // the signed-in session DID — the same TEST_ACTOR newVm's default
            // sessionState carries. Mirrors the existing header/tab test setup
            // (newVm(repo = FakeProfileRepository())) used throughout this file.
            val viewModel = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()

            viewModel.effects.test {
                viewModel.handleEvent(ProfileEvent.OnMediaCellTapped(postUri = "at://post/vid", isVideo = true))
                val effect = awaitItem()
                assertInstanceOf(ProfileEffect.NavigateTo::class.java, effect)
                val key = (effect as ProfileEffect.NavigateTo).key
                assertInstanceOf(VideoFeed::class.java, key)
                assertEquals("at://post/vid", (key as VideoFeed).startPostUri)
                assertEquals(TEST_ACTOR, key.authorDid)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun onMediaCellTapped_image_stillOpensMediaViewer() =
        runTest(mainDispatcher.dispatcher) {
            val viewModel = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()

            viewModel.effects.test {
                viewModel.handleEvent(ProfileEvent.OnMediaCellTapped(postUri = "at://post/img", isVideo = false))
                assertInstanceOf(ProfileEffect.NavigateToMediaViewer::class.java, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnVideoTapped emits NavigateToVideoPlayer with the same URI`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()

            vm.effects.test {
                // Posts/Replies tab in-card video taps route to the
                // fullscreen player on the outer NavDisplay, bypassing
                // the PostDetail detour an outer-card tap takes.
                vm.handleEvent(ProfileEvent.OnVideoTapped(postUri = "at://did:plc:alice/post/v1"))
                val effect = awaitItem()
                assertEquals(
                    ProfileEffect.NavigateToVideoPlayer(postUri = "at://did:plc:alice/post/v1"),
                    effect,
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `StubActionTapped(Edit, Block) emits ShowComingSoon, Mute no longer stubbed`() =
        // Regression guard: only Report graduated out of ShowComingSoon
        // in oftc.3 (it now flows through OnReportAccountRequested →
        // NavigateTo(Report)). Mute graduated in oftc.5 — hero mute taps
        // now flow through HeroMuteTapped → real muteActor/unmuteActor
        // calls. Edit / Block remain stubbed until their own children land.
        // This test pins the still-stubbed rows so a future migration
        // doesn't silently graduate them without an explicit test diff.
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()
            val priorHeaderCalls = repo.headerCalls.get()
            val priorPostsCalls = repo.tabCalls[ProfileTab.Posts]!!.get()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.StubActionTapped(StubbedAction.Edit))
                assertEquals(ProfileEffect.ShowComingSoon(StubbedAction.Edit), awaitItem())
                vm.handleEvent(ProfileEvent.StubActionTapped(StubbedAction.Block))
                assertEquals(ProfileEffect.ShowComingSoon(StubbedAction.Block), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(
                priorHeaderCalls,
                repo.headerCalls.get(),
                "StubActionTapped MUST NOT issue a repository call",
            )
            assertEquals(
                priorPostsCalls,
                repo.tabCalls[ProfileTab.Posts]!!.get(),
                "StubActionTapped MUST NOT issue a tab fetch",
            )
        }

    @Test
    fun `OnReportAccountRequested emits NavigateTo with a Report Account NavKey`() =
        // Pin: oftc.3 graduates the ProfileHero overflow "Report account"
        // row out of the ShowComingSoon stub. The VM emits exactly one
        // ProfileEffect.NavigateTo carrying a Report(ReportSubject.Account(did))
        // whose DID matches the loaded header's. The screen's effect
        // collector pushes the NavKey via its onNavigateTo callback,
        // which the host (ProfileNavigationModule) wires to
        // LocalMainShellNavState.current.add(...). No ShowComingSoon
        // for this event; no state field changes; no repository calls.
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()
            val priorHeaderCalls = repo.headerCalls.get()
            val priorPostsCalls = repo.tabCalls[ProfileTab.Posts]!!.get()
            val stateBefore = vm.uiState.value

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnReportAccountRequested)
                val effect = awaitItem()
                assertTrue(
                    effect is ProfileEffect.NavigateTo,
                    "expected NavigateTo, got $effect",
                )
                val key = (effect as ProfileEffect.NavigateTo).key
                assertTrue(
                    key is net.kikin.nubecita.feature.moderation.api.Report,
                    "expected Report NavKey, got $key",
                )
                val subject = (key as net.kikin.nubecita.feature.moderation.api.Report).subject
                assertTrue(
                    subject is net.kikin.nubecita.feature.moderation.api.ReportSubject.Account,
                    "expected ReportSubject.Account, got $subject",
                )
                assertEquals(
                    SAMPLE_HEADER.did,
                    (subject as net.kikin.nubecita.feature.moderation.api.ReportSubject.Account).did,
                )
                cancelAndIgnoreRemainingEvents()
            }

            // No state mutation (sticky reference equality — the VM
            // never called setState during the reduction).
            assertEquals(stateBefore, vm.uiState.value)
            assertEquals(
                priorHeaderCalls,
                repo.headerCalls.get(),
                "OnReportAccountRequested MUST NOT issue a repository call",
            )
            assertEquals(
                priorPostsCalls,
                repo.tabCalls[ProfileTab.Posts]!!.get(),
                "OnReportAccountRequested MUST NOT issue a tab fetch",
            )
        }

    // ---------- live avatar -------------------------------------------------

    private fun loadedVm(header: ProfileHeaderUi): ProfileViewModel =
        newVm(
            repo =
                FakeProfileRepository(
                    headerWithViewerResult = Result.success(ProfileHeaderWithViewer(header, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                ),
            route = Profile(handle = header.handle),
        )

    @Test
    fun `tapping the profile's live avatar opens the live card, told it sits over this profile`() =
        runTest(mainDispatcher.dispatcher) {
            val status = LiveStatusUiFixtures.live(thumbUrl = "https://cdn.example/thumb.jpg")
            val vm = loadedVm(SAMPLE_HEADER.copy(verifiedBadge = VerifiedBadge.Verified, liveStatus = status))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.LiveAvatarTapped())
                assertEquals(
                    ProfileEffect.NavigateTo(
                        LiveNow(
                            did = "did:plc:alice",
                            handle = "alice.bsky.social",
                            displayName = "Alice",
                            avatarUrl = null,
                            verifiedBadge = VerifiedBadge.Verified,
                            statusUri = status.uri,
                            statusCid = status.cid,
                            link = "https://stream.place/marisol.dev",
                            domain = "stream.place",
                            title = status.title,
                            thumbUrl = "https://cdn.example/thumb.jpg",
                            openedFromProfile = true,
                        ),
                    ),
                    awaitItem(),
                )
            }
        }

    @Test
    fun `tapping the profile's avatar opens nothing when the status has ended or there is none`() =
        runTest(mainDispatcher.dispatcher) {
            listOf(
                SAMPLE_HEADER.copy(liveStatus = LiveStatusUiFixtures.live(expiresAt = Instant.parse("2020-01-01T00:00:00Z"))),
                SAMPLE_HEADER,
            ).forEach { header ->
                val vm = loadedVm(header)
                advanceUntilIdle()
                vm.effects.test {
                    vm.handleEvent(ProfileEvent.LiveAvatarTapped())
                    expectNoEvents()
                }
            }
        }

    @Test
    fun `a live avatar on a post opens that author's card`() =
        runTest(mainDispatcher.dispatcher) {
            val status = LiveStatusUiFixtures.live()
            val vm = loadedVm(SAMPLE_HEADER)
            advanceUntilIdle()
            val someoneElse =
                AuthorUi(did = "did:plc:marisol", handle = "marisol.dev", displayName = "Marisol Vega", avatarUrl = null, liveStatus = status)
            val profileOwner =
                AuthorUi(did = SAMPLE_HEADER.did, handle = SAMPLE_HEADER.handle, displayName = "Alice", avatarUrl = null, liveStatus = status)

            vm.effects.test {
                vm.handleEvent(ProfileEvent.LiveAvatarTapped(someoneElse))
                assertEquals(ProfileEffect.NavigateTo(LiveNow.from(someoneElse, status)), awaitItem())

                // The profile's own author: "Open profile" on the card must not
                // push this profile over itself.
                vm.handleEvent(ProfileEvent.LiveAvatarTapped(profileOwner))
                assertEquals(
                    ProfileEffect.NavigateTo(LiveNow.from(profileOwner, status, openedFromProfile = true)),
                    awaitItem(),
                )

                vm.handleEvent(ProfileEvent.LiveAvatarTapped(someoneElse.copy(liveStatus = null)))
                expectNoEvents()
            }
        }

    @Test
    fun `OnPostOverflowAction BlockAuthor emits NavigateToBlock on interactionEffects`() =
        // Block→real in PR4 (nubecita-tgqv): BlockAuthor now delegates to the injected
        // PostInteractionHandler which emits InteractionEffect.NavigateToBlock — the real
        // Block dialog, NOT a coming-soon snackbar. The effect lands on vm.interactionEffects
        // (the delegated PostInteractionHandler channel), NOT on vm.effects (ProfileEffect).
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            val authorDid = "did:plc:blockme"
            val authorHandle = "blockme.bsky.social"
            val post = samplePostUi("at://did:plc:fake/app.bsky.feed.post/x", authorDid = authorDid, handle = authorHandle)
            vm.interactionEffects.test {
                vm.handleEvent(
                    ProfileEvent.OnPostOverflowAction(
                        post = post,
                        action = PostOverflowAction.BlockAuthor,
                    ),
                )
                assertEquals(
                    InteractionEffect.NavigateToBlock(did = authorDid, handle = authorHandle),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnPostOverflowAction delegated variants emit ShowComingSoon on interactionEffects`() =
        // UnblockAuthor/MuteThread/UnmuteThread/CopyPostText are now forwarded to the
        // injected PostInteractionHandler (via the onOverflowAction else branch).
        // The FakePostInteractionHandler emits InteractionEffect.ShowComingSoon onto
        // handler.interactionEffects. Callers assert on vm.interactionEffects — the
        // delegated property from PostInteractionHandler by handler.
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            val post = samplePostUi("at://did:plc:fake/app.bsky.feed.post/x")
            val delegatedVariants =
                listOf(
                    PostOverflowAction.UnblockAuthor,
                    PostOverflowAction.MuteThread,
                    PostOverflowAction.UnmuteThread,
                    PostOverflowAction.CopyPostText,
                )
            vm.interactionEffects.test {
                for (action in delegatedVariants) {
                    vm.handleEvent(ProfileEvent.OnPostOverflowAction(post = post, action = action))
                    assertEquals(
                        InteractionEffect.ShowComingSoon(action),
                        awaitItem(),
                    )
                }
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `OnPostOverflowAction(ReportPost) delegates to handler interactionEffects as NavigateToReport`() =
        // Pin: ReportPost delegates to the injected PostInteractionHandler via
        // the onOverflowAction else branch (block now delegates to the handler
        // → NavigateToBlock the same way; was a coming-soon effect before PR4).
        // The FakePostInteractionHandler emits InteractionEffect.NavigateToReport
        // onto interactionEffects; the real rememberPostInteractions composable
        // handles that by calling LocalMainShellNavState.add(Report.forPost(post)).
        // Tests assert on vm.interactionEffects (the delegated handler channel),
        // NOT vm.effects — the VM's own UiEffect channel no longer emits this.
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            val post = samplePostUi(id = "at://did:plc:author/app.bsky.feed.post/rprt1", cid = "bafyreitestreportcid")
            vm.interactionEffects.test {
                vm.handleEvent(
                    ProfileEvent.OnPostOverflowAction(
                        post = post,
                        action = PostOverflowAction.ReportPost,
                    ),
                )
                val effect = awaitItem()
                assertTrue(
                    effect is InteractionEffect.NavigateToReport,
                    "expected NavigateToReport, got $effect",
                )
                assertEquals(post, (effect as InteractionEffect.NavigateToReport).post)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `MessageTapped on other-user profile emits NavigateToMessage with the header DID`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(
                                    did = "did:plc:bob",
                                    handle = "bob.bsky.social",
                                ),
                                ViewerRelationship.None,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.MessageTapped)
                assertEquals(
                    ProfileEffect.NavigateToMessage(otherUserDid = "did:plc:bob"),
                    awaitItem(),
                )
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `MessageTapped on own profile is a silent no-op (defensive — UI gates the button)`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            // route.handle = null → ownProfile = true
            val vm = newVm(repo = repo, route = Profile(handle = null))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.MessageTapped)
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `MessageTapped before header loads is a silent no-op`() =
        runTest(mainDispatcher.dispatcher) {
            // Header failure → state.header stays null, but ownProfile is false
            // (other-user route). MessageTapped must still no-op because the
            // VM has no DID to route on.
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = Result.failure(IOException("boom")),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            vm.effects.test {
                // Drain the header-failure ShowError that init's launchHeaderLoad emits.
                awaitItem()
                vm.handleEvent(ProfileEvent.MessageTapped)
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `own-profile header load overrides mapper-reported viewerRelationship to Self`() =
        runTest(mainDispatcher.dispatcher) {
            // Mapper reports NotFollowing (own user has no follow record pointing
            // at themselves). The VM MUST override this to Self for the own-profile
            // route.
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                header = SAMPLE_HEADER,
                                viewerRelationship = ViewerRelationship.NotFollowing(),
                            ),
                        ),
                )
            val vm = newVm(repo = repo, route = Profile(handle = null))
            advanceUntilIdle()

            assertEquals(
                ViewerRelationship.Self,
                vm.uiState.value.viewerRelationship,
                "Own-profile MUST override mapper-reported relationship to Self",
            )
        }

    @Test
    fun `other-user header load preserves mapper-reported viewerRelationship`() =
        runTest(mainDispatcher.dispatcher) {
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                header = SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                viewerRelationship = SAMPLE_FOLLOWING,
                            ),
                        ),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"))
            advanceUntilIdle()

            assertEquals(
                SAMPLE_FOLLOWING,
                vm.uiState.value.viewerRelationship,
                "Other-user route MUST preserve mapper-reported relationship",
            )
        }

    @Test
    fun `FollowTapped from NotFollowing logs InteractActor follow`() =
        runTest(mainDispatcher.dispatcher) {
            val analytics = RecordingAnalyticsClient()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    followResult = Result.success(SAMPLE_FOLLOW_URI),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), analytics = analytics)
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()
            assertEquals(
                listOf(InteractActor(ActorAction.Follow, PostSurface.Profile)),
                analytics.events,
            )
        }

    @Test
    fun `FollowTapped from Following logs InteractActor unfollow`() =
        runTest(mainDispatcher.dispatcher) {
            val analytics = RecordingAnalyticsClient()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                SAMPLE_FOLLOWING,
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                    unfollowResult = Result.success(Unit),
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), analytics = analytics)
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()
            assertEquals(
                listOf(InteractActor(ActorAction.Unfollow, PostSurface.Profile)),
                analytics.events,
            )
        }

    @Test
    fun `FollowTapped on Self logs no analytics event (silent branch invariant)`() =
        runTest(mainDispatcher.dispatcher) {
            // The follow-analytics path MUST only fire on real toggles (NotFollowing→Following
            // or Following→NotFollowing). Any non-toggle relationship must remain silent.
            // Self is the most concrete silent case: own-profile route overrides the mapper
            // result to ViewerRelationship.Self (see own-profile override test), and the VM
            // must no-op FollowTapped entirely — no wire call, no analytics event.
            val analytics = RecordingAnalyticsClient()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = null), analytics = analytics)
            advanceUntilIdle()
            assertEquals(
                ViewerRelationship.Self,
                vm.uiState.value.viewerRelationship,
                "own-profile route MUST override mapper result to Self (pre-condition)",
            )

            vm.handleEvent(ProfileEvent.FollowTapped)
            advanceUntilIdle()

            assertTrue(
                analytics.events.isEmpty(),
                "FollowTapped on Self MUST fire zero analytics events; got: ${analytics.events}",
            )
        }

    @Test
    fun `cache emission projects onto the active tab's items`() =
        runTest(mainDispatcher.dispatcher) {
            val postsPage =
                ProfileTabPage(
                    items =
                        persistentListOf(
                            TabItemUi.Post(samplePostUi(id = "at://post-A", cid = "bafyA")),
                        ),
                    nextCursor = null,
                )
            val cache = FakePostInteractionsCache()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None),
                        ),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to Result.success(postsPage),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, postInteractionsCache = cache)
            advanceUntilIdle()

            cache.emit(
                kotlinx.collections.immutable.persistentMapOf(
                    "at://post-A" to
                        PostInteractionState(
                            viewerLikeUri = "at://did:plc:viewer/app.bsky.feed.like/test",
                            likeCount = 42,
                        ),
                ),
            )
            advanceUntilIdle()

            val merged =
                (vm.uiState.value.postsStatus as TabLoadStatus.Loaded)
                    .items
                    .filterIsInstance<TabItemUi.Post>()
                    .first { it.post.id == "at://post-A" }
            assertTrue(merged.post.viewer.isLikedByViewer)
            assertEquals(42, merged.post.stats.likeCount)
        }

    // -- Mute / Unmute tests (oftc.5) -----------------------------------------

    @Test
    fun `HeroMuteTapped on unmuted profile optimistically flips isMutedByViewer to true and calls muteActor`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            // SAMPLE_HEADER has viewerModeration.isMutedByViewer = false by default.
            assertFalse(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "pre-condition: profile must start as unmuted",
            )

            vm.handleEvent(ProfileEvent.HeroMuteTapped)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "HeroMuteTapped on unmuted profile MUST flip isMutedByViewer to true",
            )
            assertEquals(1, fakeMuteRepo.muteCalls.get(), "muteActor MUST be called exactly once")
            assertEquals(SAMPLE_HEADER.did, fakeMuteRepo.lastMuteDid, "muteActor MUST target the header DID")
            assertEquals(0, fakeMuteRepo.unmuteCalls.get(), "unmuteActor MUST NOT be called")
        }

    @Test
    fun `HeroMuteTapped on muted profile optimistically flips isMutedByViewer to false and calls unmuteActor`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val mutedHeader =
                SAMPLE_HEADER.copy(
                    handle = "bob.bsky.social",
                    viewerModeration = ViewerModerationState(isMutedByViewer = true),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(mutedHeader, ViewerRelationship.NotFollowing())),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "pre-condition: profile must start as muted",
            )

            vm.handleEvent(ProfileEvent.HeroMuteTapped)
            advanceUntilIdle()

            assertFalse(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "HeroMuteTapped on muted profile MUST flip isMutedByViewer to false",
            )
            assertEquals(1, fakeMuteRepo.unmuteCalls.get(), "unmuteActor MUST be called exactly once")
            assertEquals(0, fakeMuteRepo.muteCalls.get(), "muteActor MUST NOT be called")
        }

    @Test
    fun `HeroMuteTapped mute failure rolls back header and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(muteResult = Result.failure(IOException("net")))
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(
                            ProfileHeaderWithViewer(
                                SAMPLE_HEADER.copy(handle = "bob.bsky.social"),
                                ViewerRelationship.NotFollowing(),
                            ),
                        ),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.HeroMuteTapped)
                advanceUntilIdle()
                assertTrue(awaitItem() is ProfileEffect.ShowError, "mute failure MUST surface ShowError")
                cancelAndIgnoreRemainingEvents()
            }

            assertFalse(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "mute failure MUST roll back isMutedByViewer to false",
            )
        }

    @Test
    fun `HeroMuteTapped unmute failure rolls back header and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(unmuteResult = Result.failure(IOException("net")))
            val mutedHeader =
                SAMPLE_HEADER.copy(
                    handle = "bob.bsky.social",
                    viewerModeration = ViewerModerationState(isMutedByViewer = true),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(mutedHeader, ViewerRelationship.NotFollowing())),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.HeroMuteTapped)
                advanceUntilIdle()
                assertTrue(awaitItem() is ProfileEffect.ShowError, "unmute failure MUST surface ShowError")
                cancelAndIgnoreRemainingEvents()
            }

            assertTrue(
                vm.uiState.value.header!!
                    .viewerModeration.isMutedByViewer,
                "unmute failure MUST roll back isMutedByViewer to true",
            )
        }

    @Test
    fun `HeroMuteTapped before header loads is a silent no-op`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = Result.failure(IOException("boom")),
                    tabResults = ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
                )
            val vm = newVm(repo = repo, route = Profile(handle = "bob.bsky.social"), muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            assertNull(vm.uiState.value.header, "pre-condition: header must be null after load failure")

            vm.effects.test {
                // Drain the header-failure ShowError that init emits.
                awaitItem()
                vm.handleEvent(ProfileEvent.HeroMuteTapped)
                advanceUntilIdle()
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }

            assertEquals(0, fakeMuteRepo.muteCalls.get(), "no-op: muteActor MUST NOT be called")
            assertEquals(0, fakeMuteRepo.unmuteCalls.get(), "no-op: unmuteActor MUST NOT be called")
        }

    @Test
    fun `OnPostOverflowAction MuteAuthor flips isAuthorMutedByViewer to true on matching posts and calls muteActor`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null))
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.MuteAuthor))
            advanceUntilIdle()

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            val item = loaded.items.filterIsInstance<TabItemUi.Post>().first()
            assertTrue(
                item.post.viewer.isAuthorMutedByViewer,
                "MuteAuthor MUST flip isAuthorMutedByViewer to true on matching posts",
            )
            assertEquals(1, fakeMuteRepo.muteCalls.get(), "muteActor MUST be called exactly once")
            assertEquals(targetDid, fakeMuteRepo.lastMuteDid, "muteActor MUST target the author DID")
        }

    @Test
    fun `OnPostOverflowAction MuteAuthor failure rolls back and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(muteResult = Result.failure(IOException("net")))
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null))
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.MuteAuthor))
                advanceUntilIdle()
                assertTrue(awaitItem() is ProfileEffect.ShowError, "MuteAuthor failure MUST surface ShowError")
                cancelAndIgnoreRemainingEvents()
            }

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            val item = loaded.items.filterIsInstance<TabItemUi.Post>().first()
            assertFalse(
                item.post.viewer.isAuthorMutedByViewer,
                "MuteAuthor failure MUST roll back isAuthorMutedByViewer to false",
            )
        }

    @Test
    fun `OnPostOverflowAction UnmuteAuthor flips isAuthorMutedByViewer to false on matching posts and calls unmuteActor`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(
                        author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null),
                        viewer = ViewerStateUi(isAuthorMutedByViewer = true),
                    )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.UnmuteAuthor))
            advanceUntilIdle()

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            val item = loaded.items.filterIsInstance<TabItemUi.Post>().first()
            assertFalse(
                item.post.viewer.isAuthorMutedByViewer,
                "UnmuteAuthor MUST flip isAuthorMutedByViewer to false on matching posts",
            )
            assertEquals(1, fakeMuteRepo.unmuteCalls.get(), "unmuteActor MUST be called exactly once")
            assertEquals(targetDid, fakeMuteRepo.lastUnmuteDid, "unmuteActor MUST target the author DID")
            assertEquals(0, fakeMuteRepo.muteCalls.get(), "muteActor MUST NOT be called")
        }

    @Test
    fun `OnPostOverflowAction UnmuteAuthor failure rolls back and emits ShowError`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(unmuteResult = Result.failure(IOException("net")))
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(
                        author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null),
                        viewer = ViewerStateUi(isAuthorMutedByViewer = true),
                    )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.UnmuteAuthor))
                advanceUntilIdle()
                assertTrue(awaitItem() is ProfileEffect.ShowError, "UnmuteAuthor failure MUST surface ShowError")
                cancelAndIgnoreRemainingEvents()
            }

            val loaded = vm.uiState.value.postsStatus as TabLoadStatus.Loaded
            val item = loaded.items.filterIsInstance<TabItemUi.Post>().first()
            assertTrue(
                item.post.viewer.isAuthorMutedByViewer,
                "UnmuteAuthor failure MUST roll back isAuthorMutedByViewer to true",
            )
        }

    @Test
    fun `OnPostOverflowAction MuteAuthor also flips isAuthorMutedByViewer on matching posts in the Replies tab`() =
        // Regression pin: updateMutedByAuthor maps all three tabs.
        // The existing MuteAuthor test only loads Posts; this test loads
        // both Posts and Replies with the same target post and asserts
        // that the Replies tab's items are also updated — and that
        // reference equality is preserved for unchanged items.
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null))
            val otherPost =
                samplePostUi(id = "at://did:plc:other/app.bsky.feed.post/p2")
                    .copy(author = AuthorUi(did = "did:plc:other", handle = "other.bsky.social", displayName = "Other", avatarUrl = null))
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost), TabItemUi.Post(otherPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.MuteAuthor))
            advanceUntilIdle()

            val repliesLoaded = vm.uiState.value.repliesStatus as TabLoadStatus.Loaded
            val repliesItems = repliesLoaded.items.filterIsInstance<TabItemUi.Post>()

            // Target post in Replies tab MUST have isAuthorMutedByViewer flipped to true.
            val targetInReplies = repliesItems.first { it.post.id == targetPost.id }
            assertTrue(
                targetInReplies.post.viewer.isAuthorMutedByViewer,
                "MuteAuthor MUST flip isAuthorMutedByViewer to true for matching posts in the Replies tab",
            )

            // Unrelated post in Replies tab MUST be untouched (reference equality).
            val otherInReplies = repliesItems.first { it.post.id == otherPost.id }
            assertFalse(
                otherInReplies.post.viewer.isAuthorMutedByViewer,
                "MuteAuthor MUST NOT flip isAuthorMutedByViewer for posts by a different author",
            )

            assertEquals(1, fakeMuteRepo.muteCalls.get(), "muteActor MUST be called exactly once")
        }

    @Test
    fun `OnPostOverflowAction UnmuteAuthor also flips isAuthorMutedByViewer on matching posts in the Replies tab`() =
        // Mirror of the MuteAuthor multi-tab test for the inverse action.
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository()
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(
                        author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null),
                        viewer = ViewerStateUi(isAuthorMutedByViewer = true),
                    )
            val otherPost =
                samplePostUi(id = "at://did:plc:other/app.bsky.feed.post/p2")
                    .copy(
                        author = AuthorUi(did = "did:plc:other", handle = "other.bsky.social", displayName = "Other", avatarUrl = null),
                        viewer = ViewerStateUi(isAuthorMutedByViewer = true),
                    )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost), TabItemUi.Post(otherPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.UnmuteAuthor))
            advanceUntilIdle()

            val repliesLoaded = vm.uiState.value.repliesStatus as TabLoadStatus.Loaded
            val repliesItems = repliesLoaded.items.filterIsInstance<TabItemUi.Post>()

            // Target post in Replies tab MUST have isAuthorMutedByViewer flipped to false.
            val targetInReplies = repliesItems.first { it.post.id == targetPost.id }
            assertFalse(
                targetInReplies.post.viewer.isAuthorMutedByViewer,
                "UnmuteAuthor MUST flip isAuthorMutedByViewer to false for matching posts in the Replies tab",
            )

            // Unrelated muted post in Replies tab MUST NOT be unmuted (different author DID).
            val otherInReplies = repliesItems.first { it.post.id == otherPost.id }
            assertTrue(
                otherInReplies.post.viewer.isAuthorMutedByViewer,
                "UnmuteAuthor MUST NOT touch posts by a different author",
            )

            assertEquals(1, fakeMuteRepo.unmuteCalls.get(), "unmuteActor MUST be called exactly once")
        }

    @Test
    fun `OnPostOverflowAction MuteAuthor rollback only reverts tab statuses not concurrent unrelated state`() =
        // Regression pin for whole-state restore bug (nubecita-oftc.5 Gemini fix):
        // the MuteAuthor arm must use a targeted flag flip (not a snapshot restore)
        // on failure so concurrent mutations (e.g. a tab selection) that land while
        // muteActor is in-flight are not clobbered. The rollback calls
        // updateMutedByAuthor(authorDid, muted = false) on the CURRENT state inside
        // setState, so only the mute flag is reverted — all other fields are untouched.
        // This test drives a gated muteActor failure, injects a concurrent
        // TabSelected during the in-flight call, and asserts that selectedTab
        // survives the rollback while the muted flag is correctly reverted.
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(muteResult = Result.failure(IOException("net")))
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null))
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            // Pre-condition: Posts tab is selected.
            assertEquals(ProfileTab.Posts, vm.uiState.value.selectedTab)

            // Gate muteActor so we can inject a concurrent state change mid-flight.
            fakeMuteRepo.gateMute = true
            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.MuteAuthor))
            // With UnconfinedTestDispatcher the coroutine runs eagerly until the
            // first suspension point (gate.await). The optimistic flip has happened.
            assertTrue(
                (vm.uiState.value.postsStatus as TabLoadStatus.Loaded)
                    .items
                    .filterIsInstance<TabItemUi.Post>()
                    .first()
                    .post.viewer.isAuthorMutedByViewer,
                "optimistic mute flip MUST have applied before muteActor suspends",
            )

            // Concurrent state mutation: select Replies while muteActor is in-flight.
            vm.handleEvent(ProfileEvent.TabSelected(ProfileTab.Replies))
            assertEquals(
                ProfileTab.Replies,
                vm.uiState.value.selectedTab,
                "concurrent TabSelected MUST take effect while muteActor is suspended",
            )

            // Release the gate → muteActor fails → rollback executes.
            fakeMuteRepo.releaseMute()
            advanceUntilIdle()

            // Field-level rollback: selectedTab MUST survive (it's not a tab-status field).
            assertEquals(
                ProfileTab.Replies,
                vm.uiState.value.selectedTab,
                "rollback MUST preserve concurrent selectedTab change — field-level restore, not whole-state",
            )
            // Tab-status rollback: the optimistic mute MUST be reverted.
            assertFalse(
                (vm.uiState.value.postsStatus as TabLoadStatus.Loaded)
                    .items
                    .filterIsInstance<TabItemUi.Post>()
                    .first()
                    .post.viewer.isAuthorMutedByViewer,
                "rollback MUST revert the optimistic mute on tab items",
            )
        }

    @Test
    fun `OnPostOverflowAction UnmuteAuthor rollback only reverts tab statuses not concurrent unrelated state`() =
        // Mirror of the MuteAuthor rollback-isolation test for the inverse action.
        // Confirms that targeted flag flip (updateMutedByAuthor on current state)
        // is applied to both arms of the per-post mute handler in ProfileViewModel.
        runTest(mainDispatcher.dispatcher) {
            val fakeMuteRepo = FakeMuteRepository(unmuteResult = Result.failure(IOException("net")))
            val targetDid = "did:plc:target"
            val targetPost =
                samplePostUi(id = "at://did:plc:target/app.bsky.feed.post/p1")
                    .copy(
                        author = AuthorUi(did = targetDid, handle = "target.bsky.social", displayName = "Target", avatarUrl = null),
                        viewer = ViewerStateUi(isAuthorMutedByViewer = true),
                    )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult =
                        Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
                    tabResults =
                        mapOf(
                            ProfileTab.Posts to
                                Result.success(
                                    ProfileTabPage(
                                        items = persistentListOf(TabItemUi.Post(targetPost)),
                                        nextCursor = null,
                                    ),
                                ),
                            ProfileTab.Replies to Result.success(EMPTY_PAGE),
                            ProfileTab.Media to Result.success(EMPTY_PAGE),
                        ),
                )
            val vm = newVm(repo = repo, muteRepository = fakeMuteRepo)
            advanceUntilIdle()

            assertEquals(ProfileTab.Posts, vm.uiState.value.selectedTab)

            fakeMuteRepo.gateUnmute = true
            vm.handleEvent(ProfileEvent.OnPostOverflowAction(targetPost, PostOverflowAction.UnmuteAuthor))
            assertFalse(
                (vm.uiState.value.postsStatus as TabLoadStatus.Loaded)
                    .items
                    .filterIsInstance<TabItemUi.Post>()
                    .first()
                    .post.viewer.isAuthorMutedByViewer,
                "optimistic unmute flip MUST have applied before unmuteActor suspends",
            )

            vm.handleEvent(ProfileEvent.TabSelected(ProfileTab.Media))
            assertEquals(
                ProfileTab.Media,
                vm.uiState.value.selectedTab,
                "concurrent TabSelected MUST take effect while unmuteActor is suspended",
            )

            fakeMuteRepo.releaseUnmute()
            advanceUntilIdle()

            assertEquals(
                ProfileTab.Media,
                vm.uiState.value.selectedTab,
                "rollback MUST preserve concurrent selectedTab change — field-level restore, not whole-state",
            )
            assertTrue(
                (vm.uiState.value.postsStatus as TabLoadStatus.Loaded)
                    .items
                    .filterIsInstance<TabItemUi.Post>()
                    .first()
                    .post.viewer.isAuthorMutedByViewer,
                "rollback MUST revert the optimistic unmute on tab items",
            )
        }

    @Test
    fun `construction binds handler to PostSurface Profile`() =
        runTest(mainDispatcher.dispatcher) {
            val fakeHandler = FakePostInteractionHandler()
            newVm(repo = FakeProfileRepository(), handler = fakeHandler)
            assertEquals(PostSurface.Profile, fakeHandler.boundSurface)
        }

    @Test
    fun `own profile shows outgoing posts on Posts and outgoing replies on Replies`() =
        runTest(mainDispatcher.dispatcher) {
            val store = FakeOutgoingPostStore()
            store.set(
                outgoingPost("new", postId = "local:new"),
                outgoingPost("reply", postId = "local:reply", replyToUri = "at://parent"),
                outgoingPost("loaded", postId = "at://loaded", status = OutgoingPostStatus.Sent("at://loaded")),
            )
            val repo =
                FakeProfileRepository(
                    tabResults =
                        ProfileTab.entries.associateWith { tab ->
                            if (tab == ProfileTab.Posts) {
                                Result.success(ProfileTabPage(items = persistentListOf(TabItemUi.Post(samplePostUi("at://loaded"))), nextCursor = null))
                            } else {
                                Result.success(EMPTY_PAGE)
                            }
                        },
                )
            val vm = newVm(repo = repo, outgoingPostStore = store)
            advanceUntilIdle()

            assertEquals(
                listOf("new"),
                vm.uiState.value.outgoingPosts
                    .map { it.localId },
            )
            assertEquals(
                listOf("reply"),
                vm.uiState.value.outgoingReplies
                    .map { it.localId },
            )
        }

    @Test
    fun `another user's profile shows no outgoing posts`() =
        runTest(mainDispatcher.dispatcher) {
            val store = FakeOutgoingPostStore()
            store.set(outgoingPost("new", postId = "local:new"))
            val vm = newVm(repo = FakeProfileRepository(), route = Profile(handle = "alice.bsky.social"), outgoingPostStore = store)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.outgoingPosts
                    .isEmpty(),
            )
        }

    @Test
    fun `retry and discard on the profile go to the outgoing-post store`() =
        runTest(mainDispatcher.dispatcher) {
            val store = FakeOutgoingPostStore()
            val vm = newVm(repo = FakeProfileRepository(), outgoingPostStore = store)

            vm.handleEvent(ProfileEvent.RetryOutgoing("a"))
            vm.handleEvent(ProfileEvent.DiscardOutgoing("b"))

            assertEquals(listOf("a"), store.retried)
            assertEquals(listOf("b"), store.discarded)
        }

    // -- Test helpers ----------------------------------------------------------

    private fun outgoingPost(
        localId: String,
        postId: String,
        replyToUri: String? = null,
        status: OutgoingPostStatus = OutgoingPostStatus.Sending,
    ): OutgoingPost =
        OutgoingPost(
            localId = localId,
            draft = PostDraft(text = "hi", attachments = emptyList(), replyTo = null, replyToUri = replyToUri),
            post = samplePostUi(postId),
            status = status,
            threadId = localId,
            threadIndex = 0,
            threadSize = 1,
        )

    private fun samplePostUi(
        id: String,
        cid: String = "bafyreifakefakefakefakefakefakefakefakefakefake",
        authorDid: String = "did:plc:fake",
        handle: String = "fake.bsky.social",
    ): PostUi =
        PostUi(
            id = id,
            cid = cid,
            author =
                AuthorUi(
                    did = authorDid,
                    handle = handle,
                    displayName = "Fake",
                    avatarUrl = null,
                ),
            createdAt = Instant.parse("2026-04-25T12:00:00Z"),
            text = "fake text $id",
            facets = persistentListOf(),
            embed = EmbedUi.Empty,
            stats = PostStatsUi(),
            viewer = ViewerStateUi(),
            repostedBy = null,
        )

    private fun newVm(
        repo: ProfileRepository,
        route: Profile = Profile(handle = null),
        sessionState: SessionState =
            SessionState.SignedIn(handle = "viewer.bsky.social", did = "did:plc:viewer123"),
        postInteractionsCache: PostInteractionsCache = FakePostInteractionsCache(),
        isPro: Boolean = false,
        analytics: AnalyticsClient = RecordingAnalyticsClient(),
        muteRepository: MuteRepository = FakeMuteRepository(),
        handler: PostInteractionHandler = FakePostInteractionHandler(),
        postRepository: PostRepository = mockk(relaxed = true),
        outgoingPostStore: OutgoingPostStore = FakeOutgoingPostStore(),
        followStore: ConnectionFollowStore = ConnectionFollowStore(),
        sessionFlow: MutableStateFlow<SessionState> = MutableStateFlow(sessionState),
    ): ProfileViewModel {
        val sessionProvider =
            mockk<SessionStateProvider>(relaxed = true).also {
                every { it.state } returns sessionFlow
            }
        val entitlementRepository =
            mockk<EntitlementRepository>(relaxed = true).also {
                every { it.isPro } returns MutableStateFlow(isPro)
            }
        return ProfileViewModel(
            route = route,
            repository = repo,
            sessionStateProvider = sessionProvider,
            postInteractionsCache = postInteractionsCache,
            entitlementRepository = entitlementRepository,
            analytics = analytics,
            muteRepository = muteRepository,
            handler = handler,
            postRepository = postRepository,
            outgoingPostStore = outgoingPostStore,
            followStore = followStore,
        )
    }

    // --- Verification badge / lazy issuer resolution (nubecita-vw45.3) ---

    private fun verifiedRepo(
        resolveResult: Result<ImmutableList<VerifierUi>> = Result.success(persistentListOf(RESOLVED_VERIFIER)),
        refs: ImmutableList<VerifierRef> = persistentListOf(SAMPLE_VERIFIER_REF),
    ) = FakeProfileRepository(
        headerWithViewerResult =
            Result.success(
                ProfileHeaderWithViewer(
                    SAMPLE_HEADER.copy(verifiedBadge = VerifiedBadge.Verified, verifierRefs = refs),
                    ViewerRelationship.None,
                ),
            ),
        resolveVerifiersResult = resolveResult,
    )

    @Test
    fun `links overflow tap opens the sheet and dismiss closes it`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = newVm(repo = FakeProfileRepository())
            advanceUntilIdle()
            assertFalse(vm.uiState.value.linksSheetVisible)

            vm.handleEvent(ProfileEvent.LinksOverflowTapped)
            assertTrue(vm.uiState.value.linksSheetVisible)

            vm.handleEvent(ProfileEvent.LinksSheetDismissed)
            assertFalse(vm.uiState.value.linksSheetVisible)
        }

    @Test
    fun `verifiers are NOT resolved on profile load - only lazily on badge tap`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo()
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            assertEquals(0, repo.resolveVerifiersCalls.get())
            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )
            assertFalse(vm.uiState.value.verificationSheetVisible)
        }

    @Test
    fun `badge tap resolves verifiers once and shows the sheet`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo()
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertEquals(1, repo.resolveVerifiersCalls.get())
            assertEquals(persistentListOf(RESOLVED_VERIFIER), vm.uiState.value.verifiers)
            assertFalse(vm.uiState.value.verifiersLoading)
            assertTrue(vm.uiState.value.verificationSheetVisible)
        }

    @Test
    fun `re-tapping the badge does not re-resolve`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo()
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.VerificationSheetDismissed)
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertEquals(1, repo.resolveVerifiersCalls.get())
            assertTrue(vm.uiState.value.verificationSheetVisible)
        }

    @Test
    fun `a resolution returning an empty list is cached and not re-fetched`() =
        runTest(mainDispatcher.dispatcher) {
            // Non-empty refs, but every issuer DID is unresolvable → resolveVerifiers
            // succeeds with an empty list. This must still be treated as resolved.
            val repo = verifiedRepo(resolveResult = Result.success(persistentListOf()))
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.VerificationSheetDismissed)
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertEquals(1, repo.resolveVerifiersCalls.get())
            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )
            assertTrue(vm.uiState.value.verificationSheetVisible)
        }

    @Test
    fun `a header refresh that changes verifier refs invalidates the cache and re-resolves`() =
        runTest(mainDispatcher.dispatcher) {
            val refsA = persistentListOf(SAMPLE_VERIFIER_REF)
            val refsB =
                persistentListOf(VerifierRef(did = "did:plc:other", verifiedAt = Instant.parse("2026-06-01T00:00:00Z")))

            fun headerWith(refs: ImmutableList<VerifierRef>) =
                Result.success(
                    ProfileHeaderWithViewer(
                        SAMPLE_HEADER.copy(verifiedBadge = VerifiedBadge.Verified, verifierRefs = refs),
                        ViewerRelationship.None,
                    ),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = headerWith(refsA),
                    resolveVerifiersResult = Result.success(persistentListOf(RESOLVED_VERIFIER)),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            assertEquals(1, repo.resolveVerifiersCalls.get())

            // Header refreshes with a different verifier ref set → cache is stale.
            repo.headerWithViewerResult = headerWith(refsB)
            repo.emitOwnProfileUpdate()
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationSheetDismissed)
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertEquals(2, repo.resolveVerifiersCalls.get())
        }

    @Test
    fun `a header refresh that removes verification clears the stale verifier list`() =
        runTest(mainDispatcher.dispatcher) {
            val refsA = persistentListOf(SAMPLE_VERIFIER_REF)

            fun headerWith(refs: ImmutableList<VerifierRef>) =
                Result.success(
                    ProfileHeaderWithViewer(
                        SAMPLE_HEADER.copy(
                            verifiedBadge = if (refs.isEmpty()) VerifiedBadge.None else VerifiedBadge.Verified,
                            verifierRefs = refs,
                        ),
                        ViewerRelationship.None,
                    ),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = headerWith(refsA),
                    resolveVerifiersResult = Result.success(persistentListOf(RESOLVED_VERIFIER)),
                )
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            assertEquals(persistentListOf(RESOLVED_VERIFIER), vm.uiState.value.verifiers)
            vm.handleEvent(ProfileEvent.VerificationSheetDismissed)

            // Verification is revoked; header refreshes with no refs.
            repo.headerWithViewerResult = headerWith(persistentListOf())
            repo.emitOwnProfileUpdate()
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )
            assertTrue(vm.uiState.value.verificationSheetVisible)
            // No new resolve was issued for the empty ref set.
            assertEquals(1, repo.resolveVerifiersCalls.get())
        }

    @Test
    fun `refs changing to a new set mid-resolve cancels the stale resolve and resolves the new set`() =
        runTest(mainDispatcher.dispatcher) {
            val refsA = persistentListOf(SAMPLE_VERIFIER_REF)
            val refsB =
                persistentListOf(VerifierRef(did = "did:plc:other", verifiedAt = Instant.parse("2026-06-01T00:00:00Z")))

            fun headerWith(refs: ImmutableList<VerifierRef>) =
                Result.success(
                    ProfileHeaderWithViewer(
                        SAMPLE_HEADER.copy(verifiedBadge = VerifiedBadge.Verified, verifierRefs = refs),
                        ViewerRelationship.None,
                    ),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = headerWith(refsA),
                    resolveVerifiersResult = Result.success(persistentListOf(RESOLVED_VERIFIER)),
                )
            repo.gateResolveVerifiers = true
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.verifiersLoading)
            assertEquals(1, repo.resolveVerifiersCalls.get())

            // Header refreshes to a DIFFERENT non-empty ref set while resolve A is gated.
            repo.headerWithViewerResult = headerWith(refsB)
            repo.emitOwnProfileUpdate()
            advanceUntilIdle()
            // A tap must NOT short-circuit on "loading" — it cancels resolve A and starts B.
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            assertEquals(2, repo.resolveVerifiersCalls.get())

            repo.releaseResolveVerifiers()
            advanceUntilIdle()
            // The landed list corresponds to the latest refs, not the cancelled A resolve.
            assertEquals(refsB, vm.uiState.value.resolvedVerifierRefs)
            assertFalse(vm.uiState.value.verifiersLoading)
        }

    @Test
    fun `refs emptying while a resolve is in flight cancels it and clears loading`() =
        runTest(mainDispatcher.dispatcher) {
            val refsA = persistentListOf(SAMPLE_VERIFIER_REF)

            fun headerWith(refs: ImmutableList<VerifierRef>) =
                Result.success(
                    ProfileHeaderWithViewer(
                        SAMPLE_HEADER.copy(
                            verifiedBadge = if (refs.isEmpty()) VerifiedBadge.None else VerifiedBadge.Verified,
                            verifierRefs = refs,
                        ),
                        ViewerRelationship.None,
                    ),
                )
            val repo =
                FakeProfileRepository(
                    headerWithViewerResult = headerWith(refsA),
                    resolveVerifiersResult = Result.success(persistentListOf(RESOLVED_VERIFIER)),
                )
            repo.gateResolveVerifiers = true
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.verifiersLoading)

            // Verification revoked mid-flight: header refreshes to no refs, then a tap.
            repo.headerWithViewerResult = headerWith(persistentListOf())
            repo.emitOwnProfileUpdate()
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.verifiersLoading)
            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )

            // The original resolve unblocking must not repopulate the cleared list.
            repo.releaseResolveVerifiers()
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )
            assertFalse(vm.uiState.value.verifiersLoading)
        }

    @Test
    fun `resolve failure surfaces verifiersError, keeps the sheet open`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo(resolveResult = Result.failure(IOException("offline")))
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.verifiersError)
            assertFalse(vm.uiState.value.verifiersLoading)
            assertTrue(vm.uiState.value.verificationSheetVisible)
            assertTrue(
                vm.uiState.value.verifiers
                    .isEmpty(),
            )
        }

    @Test
    fun `badge tap with no verifier refs shows the sheet without resolving`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo(refs = persistentListOf())
            val vm = newVm(repo = repo)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            assertEquals(0, repo.resolveVerifiersCalls.get())
            assertTrue(vm.uiState.value.verificationSheetVisible)
        }

    @Test
    fun `dismiss hides the verification sheet`() =
        runTest(mainDispatcher.dispatcher) {
            val repo = verifiedRepo()
            val vm = newVm(repo = repo)
            advanceUntilIdle()
            vm.handleEvent(ProfileEvent.VerificationBadgeTapped)
            advanceUntilIdle()

            vm.handleEvent(ProfileEvent.VerificationSheetDismissed)

            assertFalse(vm.uiState.value.verificationSheetVisible)
        }

    // --- pinned post (nubecita-iwjz.1: display) ---

    private fun headerWithPinned(ref: PinnedPostRef) =
        FakeProfileRepository(
            headerWithViewerResult = Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER.copy(pinnedPost = ref), ViewerRelationship.None)),
        )

    @Test
    fun pinnedPostRef_resolvedToPost_populatesPinnedState() =
        runTest(mainDispatcher.dispatcher) {
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/pinned", cid = "bafypinned")
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(pinned.id) } returns Result.success(pinned)
                }

            val vm = newVm(repo = headerWithPinned(PinnedPostRef(uri = pinned.id, cid = pinned.cid)), postRepository = postRepo)
            advanceUntilIdle()

            assertEquals(pinned, vm.uiState.value.pinnedPost)
        }

    @Test
    fun pinnedPost_cachedThenFreshHeaderWithTheSameRef_resolvesOnce() =
        runTest(mainDispatcher.dispatcher) {
            // The cached header starts the resolve; a fresh header pointing at the
            // same pinned post must not cancel and restart it.
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/pinned", cid = "bafypinned")
            val ref = PinnedPostRef(uri = pinned.id, cid = pinned.cid)
            val calls =
                java.util.concurrent.atomic
                    .AtomicInteger(0)
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(pinned.id) } coAnswers {
                        calls.incrementAndGet()
                        Result.success(pinned)
                    }
                }
            val repo =
                headerWithPinned(ref).apply {
                    cachedHeaderResult = ProfileHeaderWithViewer(SAMPLE_HEADER.copy(pinnedPost = ref), ViewerRelationship.None)
                    headerGate = kotlinx.coroutines.CompletableDeferred()
                }

            val vm = newVm(repo = repo, route = Profile(handle = "alice.bsky.social"), postRepository = postRepo)
            advanceUntilIdle()
            assertEquals(pinned, vm.uiState.value.pinnedPost, "the cached header resolves the pinned post")

            repo.headerGate?.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, calls.get(), "the same ref from the fresh header must not refetch")
            assertEquals(pinned, vm.uiState.value.pinnedPost)
        }

    @Test
    fun pinnedPostRef_danglingOrDeleted_leavesPinnedNull() =
        runTest(mainDispatcher.dispatcher) {
            // getPost fails (post deleted / not found) — the pinned slot is omitted, not a crash.
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(any()) } returns Result.failure(RuntimeException("gone"))
                }

            val vm = newVm(repo = headerWithPinned(PinnedPostRef(uri = "at://gone", cid = "c")), postRepository = postRepo)
            advanceUntilIdle()

            assertNull(vm.uiState.value.pinnedPost)
        }

    @Test
    fun noPinnedRef_leavesPinnedNull_andSkipsResolve() =
        runTest(mainDispatcher.dispatcher) {
            // SAMPLE_HEADER has pinnedPost = null → no resolve call at all.
            val postRepo = mockk<PostRepository>(relaxed = true)

            val vm = newVm(repo = FakeProfileRepository(), postRepository = postRepo)
            advanceUntilIdle()

            assertNull(vm.uiState.value.pinnedPost)
            coVerify(exactly = 0) { postRepo.getPost(any()) }
        }

    // --- pinned post follows pin changes from any surface (nubecita-iwjz.2) ---

    @Test
    fun pinFromAnotherSurface_resolvesAndFillsTheSlot() =
        runTest(mainDispatcher.dispatcher) {
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/new", cid = "bafynew")
            val postRepo = mockk<PostRepository> { coEvery { getPost(pinned.id) } returns Result.success(pinned) }
            val cache = FakePostInteractionsCache()
            val vm = newVm(repo = FakeProfileRepository(), postRepository = postRepo, postInteractionsCache = cache)
            advanceUntilIdle()

            cache.emit(persistentMapOf(pinned.id to PostInteractionState(isPinned = true, pinOverride = true)))
            advanceUntilIdle()

            assertEquals(
                pinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )
            coVerify(exactly = 1) { postRepo.getPost(pinned.id) }
        }

    @Test
    fun unpinFromAnotherSurface_clearsTheSlot() =
        runTest(mainDispatcher.dispatcher) {
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/pinned", cid = "bafypinned")
            val postRepo = mockk<PostRepository> { coEvery { getPost(pinned.id) } returns Result.success(pinned) }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = pinned.id, cid = pinned.cid)),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )
            advanceUntilIdle()
            assertEquals(
                pinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )

            cache.emit(persistentMapOf(pinned.id to PostInteractionState(isPinned = false, pinOverride = false)))
            advanceUntilIdle()

            assertNull(vm.uiState.value.pinnedPost)
        }

    @Test
    fun failedPinnedResolve_isNotRetriedOnEveryCacheEmission() =
        runTest(mainDispatcher.dispatcher) {
            val uri = "at://did:plc:alice/app.bsky.feed.post/new"
            val postRepo = mockk<PostRepository> { coEvery { getPost(uri) } returns Result.failure(RuntimeException("offline")) }
            val cache = FakePostInteractionsCache()
            newVm(repo = FakeProfileRepository(), postRepository = postRepo, postInteractionsCache = cache)
            advanceUntilIdle()

            val pinned = PostInteractionState(isPinned = true, pinOverride = true)
            cache.emit(persistentMapOf(uri to pinned))
            advanceUntilIdle()
            cache.emit(persistentMapOf(uri to pinned, "at://did:plc:x/app.bsky.feed.post/other" to PostInteractionState(likeCount = 1)))
            advanceUntilIdle()

            coVerify(exactly = 1) { postRepo.getPost(uri) }
        }

    @Test
    fun failedPin_rollback_restoresTheHeaderPinnedPost() =
        runTest(mainDispatcher.dispatcher) {
            val headerPinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/a", cid = "bafa")
            val attempted = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/b", cid = "bafb")
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(headerPinned.id) } returns Result.success(headerPinned)
                    coEvery { getPost(attempted.id) } returns Result.success(attempted)
                }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = headerPinned.id, cid = headerPinned.cid)),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )
            advanceUntilIdle()

            // Optimistic pin of B moves the slot to B…
            cache.emit(
                persistentMapOf(
                    attempted.id to PostInteractionState(isPinned = true, pinOverride = true),
                    headerPinned.id to PostInteractionState(isPinned = false, pinOverride = false),
                ),
            )
            advanceUntilIdle()
            assertEquals(
                attempted.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )

            // …and the failed write's rollback puts A back.
            cache.emit(
                persistentMapOf(
                    attempted.id to PostInteractionState(isPinned = false),
                    headerPinned.id to PostInteractionState(isPinned = true),
                ),
            )
            advanceUntilIdle()

            assertEquals(
                headerPinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )
        }

    @Test
    fun failedUnpin_rollback_restoresTheSlot() =
        runTest(mainDispatcher.dispatcher) {
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/pinned", cid = "bafypinned")
            val postRepo = mockk<PostRepository> { coEvery { getPost(pinned.id) } returns Result.success(pinned) }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = pinned.id, cid = pinned.cid)),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )
            advanceUntilIdle()

            cache.emit(persistentMapOf(pinned.id to PostInteractionState(isPinned = false, pinOverride = false)))
            advanceUntilIdle()
            assertNull(vm.uiState.value.pinnedPost)

            cache.emit(persistentMapOf(pinned.id to PostInteractionState(isPinned = true)))
            advanceUntilIdle()

            assertEquals(
                pinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )
        }

    @Test
    fun anotherProfilesPinnedPost_survivesTheAppviewsUnsetPinnedFlag() =
        runTest(mainDispatcher.dispatcher) {
            // The appview only sets viewer.pinned when the viewer authored the post,
            // so someone else's pinned post always seeds the cache with isPinned=false.
            val theirPinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/pinned", cid = "bafypinned")
            val postRepo = mockk<PostRepository> { coEvery { getPost(theirPinned.id) } returns Result.success(theirPinned) }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = theirPinned.id, cid = theirPinned.cid)),
                    route = Profile(handle = "alice.bsky.social"),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )
            advanceUntilIdle()

            cache.emit(persistentMapOf(theirPinned.id to PostInteractionState(isPinned = false)))
            advanceUntilIdle()

            assertEquals(
                theirPinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )
        }

    @Test
    fun rollbackDuringAnInFlightResolve_cancelsIt() =
        runTest(mainDispatcher.dispatcher) {
            val uri = "at://did:plc:alice/app.bsky.feed.post/new"
            val gate = CompletableDeferred<Unit>()
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(uri) } coAnswers {
                        gate.await()
                        Result.success(samplePostUi(id = uri, cid = "bafy"))
                    }
                }
            val cache = FakePostInteractionsCache()
            val vm = newVm(repo = FakeProfileRepository(), postRepository = postRepo, postInteractionsCache = cache)
            advanceUntilIdle()

            cache.emit(persistentMapOf(uri to PostInteractionState(isPinned = true, pinOverride = true)))
            advanceUntilIdle()
            // The pin fails and rolls back while getPost is still in flight.
            cache.emit(persistentMapOf(uri to PostInteractionState(isPinned = false)))
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertNull(vm.uiState.value.pinnedPost)
        }

    @Test
    fun staleHeaderRefresh_keepsTheLocallyPinnedPost() =
        runTest(mainDispatcher.dispatcher) {
            val stale = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/a", cid = "bafa")
            val pinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/b", cid = "bafb")
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(stale.id) } returns Result.success(stale)
                    coEvery { getPost(pinned.id) } returns Result.success(pinned)
                }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = stale.id, cid = stale.cid)),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )
            advanceUntilIdle()
            cache.emit(
                persistentMapOf(
                    pinned.id to PostInteractionState(isPinned = true, pinOverride = true),
                    stale.id to PostInteractionState(isPinned = false, pinOverride = false),
                ),
            )
            advanceUntilIdle()
            assertEquals(
                pinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )

            // A pull-to-refresh before the appview indexes the new pin still reports A.
            vm.handleEvent(ProfileEvent.Refresh)
            advanceUntilIdle()

            assertEquals(
                pinned.id,
                vm.uiState.value.pinnedPost
                    ?.id,
            )
        }

    @Test
    fun localPin_emitsRevealPinnedPost_butHeaderLoadDoesNot() =
        runTest(mainDispatcher.dispatcher) {
            val headerPinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/a", cid = "bafa")
            val newlyPinned = samplePostUi(id = "at://did:plc:alice/app.bsky.feed.post/b", cid = "bafb")
            val postRepo =
                mockk<PostRepository> {
                    coEvery { getPost(headerPinned.id) } returns Result.success(headerPinned)
                    coEvery { getPost(newlyPinned.id) } returns Result.success(newlyPinned)
                }
            val cache = FakePostInteractionsCache()
            val vm =
                newVm(
                    repo = headerWithPinned(PinnedPostRef(uri = headerPinned.id, cid = headerPinned.cid)),
                    postRepository = postRepo,
                    postInteractionsCache = cache,
                )

            vm.effects.test {
                advanceUntilIdle()
                // The header's own pin resolving on load is not a reveal.
                expectNoEvents()

                cache.emit(
                    persistentMapOf(
                        newlyPinned.id to PostInteractionState(isPinned = true, pinOverride = true),
                        headerPinned.id to PostInteractionState(isPinned = false, pinOverride = false),
                    ),
                )
                advanceUntilIdle()

                assertEquals(ProfileEffect.RevealPinnedPost, awaitItem())
                assertEquals(
                    newlyPinned.id,
                    vm.uiState.value.pinnedPost
                        ?.id,
                )
            }
        }

    @Test
    fun anotherAccountsPinOverride_isIgnored() =
        runTest(mainDispatcher.dispatcher) {
            val postRepo = mockk<PostRepository>(relaxed = true)
            val cache = FakePostInteractionsCache()
            val vm = newVm(repo = FakeProfileRepository(), postRepository = postRepo, postInteractionsCache = cache)
            advanceUntilIdle()

            cache.emit(
                persistentMapOf(
                    "at://did:plc:someoneelse/app.bsky.feed.post/x" to PostInteractionState(isPinned = true, pinOverride = true),
                ),
            )
            advanceUntilIdle()

            assertNull(vm.uiState.value.pinnedPost)
            coVerify(exactly = 0) { postRepo.getPost(any()) }
        }

    private companion object {
        val SAMPLE_HEADER =
            ProfileHeaderUi(
                did = "did:plc:alice",
                handle = "alice.bsky.social",
                displayName = "Alice",
                avatarUrl = null,
                bannerUrl = null,
                bio = null,
                location = null,
                website = null,
                joinedAt = null,
                postsCount = 0L,
                followersCount = 0L,
                followsCount = 0L,
            )
        val SAMPLE_VERIFIER_REF = VerifierRef(did = "did:plc:nyt", verifiedAt = Instant.parse("2026-05-01T00:00:00Z"))
        val RESOLVED_VERIFIER =
            VerifierUi(
                did = "did:plc:nyt",
                handle = "nytimes.com",
                displayName = "The New York Times",
                verifiedAt = Instant.parse("2026-05-01T00:00:00Z"),
            )
        val EMPTY_PAGE = ProfileTabPage(items = persistentListOf(), nextCursor = null)
        const val SAMPLE_FOLLOW_URI = "at://did:plc:viewer123/app.bsky.graph.follow/sample-rkey"
        val SAMPLE_FOLLOWING = ViewerRelationship.Following(followUri = SAMPLE_FOLLOW_URI)

        // resolveActor() for the own-profile route (handle = null, newVm's
        // default) falls back to the signed-in session DID — newVm's default
        // sessionState is SessionState.SignedIn(did = "did:plc:viewer123").
        const val TEST_ACTOR = "did:plc:viewer123"
    }

    /**
     * In-memory [ProfileRepository] for VM tests. Tracks call counts +
     * cursor history per tab so the test assertions can introspect
     * what the VM actually requested.
     */
    private class FakeProfileRepository(
        // var so a test can swap the header (e.g. a refresh that changes verifierRefs)
        // and fire emitOwnProfileUpdate() to drive a re-fetch.
        var headerWithViewerResult: Result<ProfileHeaderWithViewer> =
            Result.success(ProfileHeaderWithViewer(SAMPLE_HEADER, ViewerRelationship.None)),
        var tabResults: Map<ProfileTab, Result<ProfileTabPage>> =
            ProfileTab.entries.associateWith { Result.success(EMPTY_PAGE) },
        private val followResult: Result<String> = Result.success(SAMPLE_FOLLOW_URI),
        private val unfollowResult: Result<Unit> = Result.success(Unit),
        private val resolveVerifiersResult: Result<ImmutableList<VerifierUi>> =
            Result.success(persistentListOf()),
    ) : ProfileRepository {
        private val _ownProfileUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        override val ownProfileUpdates: SharedFlow<Unit> = _ownProfileUpdates

        /** Simulates a successful own-profile write firing the refetch signal. */
        suspend fun emitOwnProfileUpdate() = _ownProfileUpdates.emit(Unit)

        val headerCalls = AtomicInteger(0)

        /** What [cachedHeader] returns — a header from the local cache, or null. */
        var cachedHeaderResult: ProfileHeaderWithViewer? = null

        /** When set, [fetchHeader] suspends until this completes. */
        var headerGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        override suspend fun cachedHeader(actor: String): ProfileHeaderWithViewer? = cachedHeaderResult

        val tabCalls: Map<ProfileTab, AtomicInteger> =
            ProfileTab.entries.associateWith { AtomicInteger(0) }
        val lastTabCursor: MutableMap<ProfileTab, String?> = mutableMapOf()

        val followCalls = AtomicInteger(0)
        val unfollowCalls = AtomicInteger(0)
        var lastFollowSubject: String? = null
        var lastUnfollowUri: String? = null

        // Gates let pending-state tests synchronize the optimistic-flip
        // observation with the wire commit. Set the gate before issuing
        // FollowTapped, observe the pending state, then `release*` to
        // let the suspended call complete.
        var gateFollow: Boolean = false
        var gateUnfollow: Boolean = false
        private var followGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        private var unfollowGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        fun releaseFollow() {
            followGate?.complete(Unit)
            followGate = null
            gateFollow = false
        }

        fun releaseUnfollow() {
            unfollowGate?.complete(Unit)
            unfollowGate = null
            gateUnfollow = false
        }

        override suspend fun fetchHeader(actor: String): Result<ProfileHeaderWithViewer> {
            headerCalls.incrementAndGet()
            headerGate?.await()
            return headerWithViewerResult
        }

        val resolveVerifiersCalls = AtomicInteger(0)

        // When set, resolveVerifiers suspends until releaseResolveVerifiers() —
        // lets a test hold a resolve in-flight and observe the loading state.
        var gateResolveVerifiers: Boolean = false
        private var resolveGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        fun releaseResolveVerifiers() {
            resolveGate?.complete(Unit)
            resolveGate = null
            gateResolveVerifiers = false
        }

        override suspend fun resolveVerifiers(refs: ImmutableList<VerifierRef>): Result<ImmutableList<VerifierUi>> {
            resolveVerifiersCalls.incrementAndGet()
            if (gateResolveVerifiers) {
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
                resolveGate = gate
                gate.await()
            }
            return resolveVerifiersResult
        }

        override suspend fun fetchTab(
            actor: String,
            tab: ProfileTab,
            cursor: String?,
            limit: Int,
        ): Result<ProfileTabPage> {
            tabCalls.getValue(tab).incrementAndGet()
            // Only record cursors for non-initial calls. Initial loads
            // pass cursor=null (the default); LoadMore passes the
            // current cursor — that's what the spec scenario asserts.
            if (cursor != null) lastTabCursor[tab] = cursor
            // Own-profile init also eager-loads Likes, so tolerate a missing Likes
            // stub (many tests supply only a 3-entry Posts/Replies/Media map). The
            // original three stay strict via getValue() — a missing stub there is a
            // test bug, not something to silently paper over.
            return if (tab == ProfileTab.Likes) {
                tabResults[tab] ?: Result.success(EMPTY_PAGE)
            } else {
                tabResults.getValue(tab)
            }
        }

        override suspend fun follow(subjectDid: String): Result<String> {
            followCalls.incrementAndGet()
            lastFollowSubject = subjectDid
            if (gateFollow) {
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>().also { followGate = it }
                gate.await()
            }
            return followResult
        }

        override suspend fun unfollow(followUri: String): Result<Unit> {
            unfollowCalls.incrementAndGet()
            lastUnfollowUri = followUri
            if (gateUnfollow) {
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>().also { unfollowGate = it }
                gate.await()
            }
            return unfollowResult
        }

        // The Profile ViewModel doesn't exercise the write path; the
        // updateProfile contract is covered by
        // DefaultProfileRepositoryUpdateProfileTest. This stub just
        // satisfies the interface so ProfileViewModelTest still compiles.
        override suspend fun updateProfile(
            displayName: String?,
            description: String?,
            avatar: net.kikin.nubecita.feature.profile.impl.data.ImageChange,
            banner: net.kikin.nubecita.feature.profile.impl.data.ImageChange,
            links: net.kikin.nubecita.feature.profile.impl.data.LinksChange,
            pronouns: String?,
        ): Result<Unit> = Result.success(Unit)

        override suspend fun fetchOwnLinks(): Result<List<net.kikin.nubecita.feature.profile.impl.data.EditableProfileLink>> = Result.success(emptyList())
    }

    /**
     * In-memory [MuteRepository] for VM tests. Tracks call counts and
     * the last DID passed to each operation so tests can assert exactly
     * what the VM requested and with which identity.
     *
     * Gate support mirrors [FakeProfileRepository]'s `gateFollow` /
     * `gateUnfollow` pattern: set `gateMute` or `gateUnmute` before
     * firing the event to suspend the call at the network boundary,
     * inject a concurrent state mutation, then call `releaseMute()` /
     * `releaseUnmute()` to let the coroutine resume with the
     * pre-configured result.
     */
    private class FakeMuteRepository(
        private val muteResult: Result<Unit> = Result.success(Unit),
        private val unmuteResult: Result<Unit> = Result.success(Unit),
    ) : MuteRepository {
        val muteCalls = AtomicInteger(0)
        val unmuteCalls = AtomicInteger(0)
        var lastMuteDid: String? = null
        var lastUnmuteDid: String? = null

        var gateMute: Boolean = false
        private var muteGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        fun releaseMute() {
            muteGate?.complete(Unit)
            muteGate = null
            gateMute = false
        }

        var gateUnmute: Boolean = false
        private var unmuteGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

        fun releaseUnmute() {
            unmuteGate?.complete(Unit)
            unmuteGate = null
            gateUnmute = false
        }

        override suspend fun muteActor(did: String): Result<Unit> {
            muteCalls.incrementAndGet()
            lastMuteDid = did
            if (gateMute) {
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>().also { muteGate = it }
                gate.await()
            }
            return muteResult
        }

        override suspend fun unmuteActor(did: String): Result<Unit> {
            unmuteCalls.incrementAndGet()
            lastUnmuteDid = did
            if (gateUnmute) {
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>().also { unmuteGate = it }
                gate.await()
            }
            return unmuteResult
        }
    }
}
