package net.kikin.nubecita.feature.onboarding.impl.welcome

import app.cash.turbine.test
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.AnalyticsEvent
import net.kikin.nubecita.core.analytics.AnalyticsScreen
import net.kikin.nubecita.core.analytics.OnboardingWelcomeShown
import net.kikin.nubecita.core.analytics.UserProperty
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.preferences.NewAccountOnboardingStore
import net.kikin.nubecita.core.profile.CurrentAccount
import net.kikin.nubecita.core.profile.CurrentAccountRepository
import net.kikin.nubecita.feature.onboarding.api.NewAccountWelcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

internal class NewAccountOnboardingGateTest {
    private val alice = "did:plc:alice"
    private val bob = "did:plc:bob"
    private val account = MutableStateFlow<CurrentAccount?>(null)
    private val store = FakeStore()
    private val pinnedFeeds = mockk<PinnedFeedsRepository> { coEvery { seedDefaultFeedsIfEmpty() } returns Result.success(Unit) }
    private val analytics = RecordingAnalytics()

    @Test
    fun `pushes once for a new account with zero follows`() =
        runTest {
            val gate = gate()
            gate.pushRequests.test {
                account.value = account(alice, follows = 0)
                assertEquals(NewAccountWelcome, awaitItem())
                assertTrue(store.done.contains(alice))
                assertEquals(listOf<AnalyticsEvent>(OnboardingWelcomeShown), analytics.events)
                expectNoEvents()
            }
        }

    @Test
    fun `a welcome restored after process death was not pushed this process`() =
        runTest {
            val gate = gate()
            assertFalse(gate.wasPushedThisProcess)

            gate.pushRequests.test {
                account.value = account(alice, follows = 0)
                awaitItem()
                assertTrue(gate.wasPushedThisProcess)
            }
        }

    @Test
    fun `a sign-in that resumes an action skips the welcome this process and leaves it for the next`() =
        runTest {
            val resumed = gate()
            resumed.skipThisSession()
            resumed.pushRequests.test {
                account.value = account(alice, follows = 0)
                runCurrent()
                expectNoEvents()
            }
            assertFalse(store.done.contains(alice), "nothing marked done, so the next cold start can welcome")
            assertTrue(analytics.events.isEmpty())
            coVerify(exactly = 0) { pinnedFeeds.seedDefaultFeedsIfEmpty() }

            // The next cold start: a new process, a new gate, the same store.
            account.value = null
            gate().pushRequests.test {
                account.value = account(alice, follows = 0)
                assertEquals(NewAccountWelcome, awaitItem())
            }
        }

    @Test
    fun `a resumed follow still marks the welcome done`() =
        runTest {
            val resumed = gate()
            resumed.skipThisSession()
            resumed.pushRequests.test {
                account.value = account(alice, follows = 1)
                runCurrent()
                expectNoEvents()
            }
            assertTrue(store.done.contains(alice))
        }

    @Test
    fun `a guest has no account and is never welcomed`() =
        runTest {
            // Signed out, the current account stays null: nothing to welcome,
            // nothing written, nothing seeded or logged.
            gate().pushRequests.test {
                runCurrent()
                expectNoEvents()
            }
            assertTrue(store.done.isEmpty())
            assertTrue(analytics.events.isEmpty())
            coVerify(exactly = 0) { pinnedFeeds.seedDefaultFeedsIfEmpty() }
        }

    @Test
    fun `waits while followsCount is null`() =
        runTest {
            gate().pushRequests.test {
                account.value = account(alice, follows = null)
                expectNoEvents()
                assertFalse(store.done.contains(alice))
            }
        }

    @Test
    fun `marks done without pushing when followsCount above zero`() =
        runTest {
            gate().pushRequests.test {
                account.value = account(alice, follows = 3)
                runCurrent()
                expectNoEvents()
                assertTrue(store.done.contains(alice))
            }
        }

    @Test
    fun `does not push when already done`() =
        runTest {
            store.done += alice
            gate().pushRequests.test {
                account.value = account(alice, follows = 0)
                expectNoEvents()
            }
        }

    @Test
    fun `does not push twice in one process`() =
        runTest {
            // A store that never remembers, so only the in-process guard can stop the second push.
            store.forgetful = true
            val gate = gate()
            gate.pushRequests.test {
                account.value = account(alice, follows = 0)
                awaitItem()
                account.value = account(alice, follows = 0).copy(displayName = "Alice")
                account.value = account(alice, follows = 0)
                expectNoEvents()
            }
            gate.pushRequests.test {
                expectNoEvents()
            }
        }

    @Test
    fun `does not push for a DID that is no longer current`() =
        runTest {
            val pending = CompletableDeferred<Boolean>()
            store.isDoneOverride = { did -> if (did == alice) flow { emit(pending.await()) } else null }
            gate().pushRequests.test {
                account.value = account(alice, follows = 0)
                runCurrent()
                account.value = account(bob, follows = 5)
                pending.complete(false)
                runCurrent()
                expectNoEvents()
                assertFalse(store.done.contains(alice))
            }
        }

    @Test
    fun `seeds default feeds when pushing`() =
        runTest {
            gate().pushRequests.test {
                account.value = account(alice, follows = 0)
                awaitItem()
            }
            runCurrent()
            coVerify(exactly = 1) { pinnedFeeds.seedDefaultFeedsIfEmpty() }
        }

    @Test
    fun `seed failure still pushes`() =
        runTest {
            coEvery { pinnedFeeds.seedDefaultFeedsIfEmpty() } returns Result.failure(IOException("offline"))
            gate().pushRequests.test {
                account.value = account(alice, follows = 0)
                assertEquals(NewAccountWelcome, awaitItem())
            }
        }

    private fun TestScope.gate() =
        NewAccountOnboardingGate(
            currentAccountRepository =
                object : CurrentAccountRepository {
                    override val account: StateFlow<CurrentAccount?> = this@NewAccountOnboardingGateTest.account

                    override suspend fun refresh() = Unit
                },
            store = store,
            pinnedFeedsRepository = pinnedFeeds,
            analytics = analytics,
            scope = backgroundScope,
        )

    private fun account(
        did: String,
        follows: Long?,
    ) = CurrentAccount(did = did, handle = "$did.test", displayName = did, avatarUrl = null, followsCount = follows)

    private class FakeStore : NewAccountOnboardingStore {
        val done = mutableSetOf<String>()
        private val changes = MutableStateFlow(0)
        var forgetful = false
        var isDoneOverride: (String) -> Flow<Boolean>? = { null }

        override fun isDone(did: String): Flow<Boolean> = isDoneOverride(did) ?: changes.map { did in done }

        override suspend fun markDone(did: String) {
            if (!forgetful) done += did
            changes.value++
        }
    }

    private class RecordingAnalytics : AnalyticsClient {
        val events = mutableListOf<AnalyticsEvent>()

        override fun log(event: AnalyticsEvent) {
            events += event
        }

        override fun setUserProperty(property: UserProperty) = Unit

        override fun logScreen(screen: AnalyticsScreen) = Unit
    }
}
