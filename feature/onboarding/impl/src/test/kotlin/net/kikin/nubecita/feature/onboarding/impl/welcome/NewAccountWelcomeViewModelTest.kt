package net.kikin.nubecita.feature.onboarding.impl.welcome

import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.AnalyticsEvent
import net.kikin.nubecita.core.analytics.AnalyticsScreen
import net.kikin.nubecita.core.analytics.OnboardingStep
import net.kikin.nubecita.core.analytics.OnboardingWelcomeCompleted
import net.kikin.nubecita.core.analytics.OnboardingWelcomeSkipped
import net.kikin.nubecita.core.analytics.UserProperty
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.core.profile.NubecitaAccount
import net.kikin.nubecita.core.suggestions.InterestsRepository
import net.kikin.nubecita.core.suggestions.SuggestedAccount
import net.kikin.nubecita.core.suggestions.SuggestedFeed
import net.kikin.nubecita.core.suggestions.SuggestionsRepository
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException

internal class NewAccountWelcomeViewModelTest {
    @JvmField
    @RegisterExtension
    val main = MainDispatcherExtension()

    private val account =
        MutableStateFlow<CurrentAccount?>(
            CurrentAccount(did = "did:plc:me", handle = "me.test", displayName = "me.test", avatarUrl = null, followsCount = 0),
        )
    private var refreshCalls = 0
    private val currentAccount =
        object : CurrentAccountRepository {
            override val account: StateFlow<CurrentAccount?> = this@NewAccountWelcomeViewModelTest.account

            override suspend fun refresh() {
                refreshCalls++
            }
        }
    private val suggestions =
        mockk<SuggestionsRepository> {
            coEvery { onboardingAccounts(any(), any()) } returns Result.success(persistentListOf(suggested("did:plc:a"), suggested("did:plc:b")))
            coEvery { suggestedFeeds(any()) } returns Result.success(persistentListOf(feed("at://f1"), feed("at://f2")))
        }
    private val interests = mockk<InterestsRepository> { coEvery { saveInterests(any()) } returns Result.success(Unit) }
    private val follows =
        mockk<FollowRepository> {
            coEvery { follow(any()) } answers { Result.success("at://follow/${firstArg<String>()}") }
            coEvery { unfollow(any()) } returns Result.success(Unit)
        }
    private val pinned =
        mockk<PinnedFeedsRepository> {
            coEvery { pinFeed(any()) } returns Result.success(Unit)
            coEvery { unpinFeed(any()) } returns Result.success(Unit)
        }
    private val analytics = RecordingAnalytics()

    @Test
    fun `welcome shows display name or handle`() =
        runTest(main.dispatcher) {
            val vm = vm()
            advanceUntilIdle()
            assertEquals("me.test", vm.uiState.value.handle)
            assertNull(vm.uiState.value.displayName)

            account.value = account.value?.copy(displayName = "Me")
            advanceUntilIdle()
            assertEquals("Me", vm.uiState.value.displayName)
        }

    @Test
    fun `nubecita follow toggles and is not preselected`() =
        runTest(main.dispatcher) {
            val vm = vm()
            assertFalse(vm.uiState.value.nubecitaFollowed)

            vm.handleEvent(NewAccountWelcomeEvent.ToggleNubecitaFollow)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.nubecitaFollowed)
            coVerify { follows.follow(NubecitaAccount.DID) }

            vm.handleEvent(NewAccountWelcomeEvent.ToggleNubecitaFollow)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.nubecitaFollowed)
            coVerify { follows.unfollow("at://follow/${NubecitaAccount.DID}") }
        }

    @Test
    fun `interests next saves selection and loads accounts with topics`() =
        runTest(main.dispatcher) {
            val vm = vm()
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            vm.handleEvent(NewAccountWelcomeEvent.ToggleTag("tech"))
            vm.handleEvent(NewAccountWelcomeEvent.ToggleTag("art"))
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            advanceUntilIdle()

            assertEquals(WelcomeStep.Follow, vm.uiState.value.step)
            // InterestTags order, not tap order.
            coVerify { interests.saveInterests(listOf("art", "tech")) }
            coVerify { suggestions.onboardingAccounts(listOf("art", "tech"), 8) }
        }

    @Test
    fun `interests next with no selection loads uncategorised and does not save`() =
        runTest(main.dispatcher) {
            val vm = vm()
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            advanceUntilIdle()

            coVerify(exactly = 0) { interests.saveInterests(any()) }
            coVerify { suggestions.onboardingAccounts(emptyList(), 8) }
        }

    @Test
    fun `interest save failure still advances`() =
        runTest(main.dispatcher) {
            coEvery { interests.saveInterests(any()) } returns Result.failure(IOException("offline"))
            val vm = vm()
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            vm.handleEvent(NewAccountWelcomeEvent.ToggleTag("art"))
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            advanceUntilIdle()

            assertEquals(WelcomeStep.Follow, vm.uiState.value.step)
            assertEquals(2, vm.uiState.value.accounts.size)
        }

    @Test
    fun `accounts all preselected`() =
        runTest(main.dispatcher) {
            val vm = vmOnFollowStep()

            assertEquals(setOf("did:plc:a", "did:plc:b"), vm.uiState.value.selectedAccountDids)
            assertFalse(vm.uiState.value.accountsLoading)
        }

    @Test
    fun `follow selected follows only selected and advances`() =
        runTest(main.dispatcher) {
            val vm = vmOnFollowStep()
            vm.handleEvent(NewAccountWelcomeEvent.ToggleAccount("did:plc:b"))
            vm.handleEvent(NewAccountWelcomeEvent.FollowSelected)
            advanceUntilIdle()

            coVerify(exactly = 1) { follows.follow("did:plc:a") }
            coVerify(exactly = 0) { follows.follow("did:plc:b") }
            assertEquals(WelcomeStep.Feeds, vm.uiState.value.step)
            assertEquals(2, vm.uiState.value.feeds.size)
        }

    @Test
    fun `follow failures still advance`() =
        runTest(main.dispatcher) {
            coEvery { follows.follow(any()) } returns Result.failure(IOException("offline"))
            val vm = vmOnFollowStep()
            vm.effects.test {
                vm.handleEvent(NewAccountWelcomeEvent.FollowSelected)
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.ShowFollowPartialFailure(failed = 2), awaitItem())
                assertEquals(WelcomeStep.Feeds, vm.uiState.value.step)

                vm.handleEvent(NewAccountWelcomeEvent.Done)
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.Close, awaitItem())
            }
            assertEquals(0, (analytics.events.last() as OnboardingWelcomeCompleted).followedCount)
            assertEquals(0, refreshCalls)
        }

    @Test
    fun `refresh called after a successful follow`() =
        runTest(main.dispatcher) {
            val vm = vmOnFollowStep()
            vm.handleEvent(NewAccountWelcomeEvent.FollowSelected)
            advanceUntilIdle()

            assertEquals(1, refreshCalls)
        }

    @Test
    fun `feed toggle pins and reverts on failure`() =
        runTest(main.dispatcher) {
            val vm = vmOnFollowStep()
            vm.handleEvent(NewAccountWelcomeEvent.FollowSelected)
            advanceUntilIdle()

            vm.handleEvent(NewAccountWelcomeEvent.ToggleFeed("at://f1"))
            advanceUntilIdle()
            assertEquals(setOf("at://f1"), vm.uiState.value.pinnedFeedUris)
            coVerify { pinned.pinFeed("at://f1") }

            coEvery { pinned.pinFeed("at://f2") } returns Result.failure(IOException("offline"))
            vm.effects.test {
                vm.handleEvent(NewAccountWelcomeEvent.ToggleFeed("at://f2"))
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.ShowError, awaitItem())
            }
            assertEquals(setOf("at://f1"), vm.uiState.value.pinnedFeedUris)
        }

    @Test
    fun `skip logs step and closes`() =
        runTest(main.dispatcher) {
            val vm = vm()
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            vm.effects.test {
                vm.handleEvent(NewAccountWelcomeEvent.Skip)
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.Close, awaitItem())
            }
            assertEquals(listOf<AnalyticsEvent>(OnboardingWelcomeSkipped(OnboardingStep.Interests)), analytics.events)
        }

    @Test
    fun `a repeated skip closes and logs once`() =
        runTest(main.dispatcher) {
            val vm = vm()
            vm.effects.test {
                vm.handleEvent(NewAccountWelcomeEvent.Skip)
                vm.handleEvent(NewAccountWelcomeEvent.Skip)
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.Close, awaitItem())
                expectNoEvents()
            }
            assertEquals(listOf<AnalyticsEvent>(OnboardingWelcomeSkipped(OnboardingStep.Welcome)), analytics.events)
        }

    @Test
    fun `done logs completed counts and closes`() =
        runTest(main.dispatcher) {
            val vm = vm()
            vm.handleEvent(NewAccountWelcomeEvent.ToggleNubecitaFollow)
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            vm.handleEvent(NewAccountWelcomeEvent.ToggleTag("art"))
            vm.handleEvent(NewAccountWelcomeEvent.Next)
            advanceUntilIdle()
            vm.handleEvent(NewAccountWelcomeEvent.FollowSelected)
            advanceUntilIdle()
            vm.handleEvent(NewAccountWelcomeEvent.ToggleFeed("at://f1"))
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(NewAccountWelcomeEvent.Done)
                advanceUntilIdle()
                assertEquals(NewAccountWelcomeEffect.Close, awaitItem())
            }
            assertEquals(
                OnboardingWelcomeCompleted(interestsCount = 1, followedCount = 2, pinnedCount = 1, followedNubecita = true),
                analytics.events.last(),
            )
        }

    private fun TestScope.vmOnFollowStep(): NewAccountWelcomeViewModel {
        val vm = vm()
        vm.handleEvent(NewAccountWelcomeEvent.Next)
        vm.handleEvent(NewAccountWelcomeEvent.Next)
        advanceUntilIdle()
        return vm
    }

    private fun vm() =
        NewAccountWelcomeViewModel(
            currentAccountRepository = currentAccount,
            suggestionsRepository = suggestions,
            interestsRepository = interests,
            followRepository = follows,
            pinnedFeedsRepository = pinned,
            analytics = analytics,
        )

    private fun suggested(did: String) = SuggestedAccount(did = did, handle = "$did.test", displayName = null, avatarUrl = null, description = null)

    private fun feed(uri: String) = SuggestedFeed(uri = uri, displayName = uri, description = null, avatarUrl = null, creatorHandle = "c.test")

    private class RecordingAnalytics : AnalyticsClient {
        val events = mutableListOf<AnalyticsEvent>()

        override fun log(event: AnalyticsEvent) {
            events += event
        }

        override fun setUserProperty(property: UserProperty) = Unit

        override fun logScreen(screen: AnalyticsScreen) = Unit
    }
}
