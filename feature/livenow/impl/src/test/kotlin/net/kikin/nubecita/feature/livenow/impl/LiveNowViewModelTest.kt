package net.kikin.nubecita.feature.livenow.impl

import app.cash.turbine.test
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.LiveCardAction
import net.kikin.nubecita.core.analytics.LiveCardActionType
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.profile.api.Profile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

internal class LiveNowViewModelTest {
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val analytics = mockk<AnalyticsClient>(relaxed = true)

    private fun vm(route: LiveNow = ROUTE) = LiveNowViewModel(route = route, analytics = analytics)

    private fun logged(action: LiveCardActionType) = LiveCardAction(action)

    @Test
    fun `it shows what the route carries and counts the card as opened, once`() =
        runTest(mainDispatcher.dispatcher) {
            val state = vm().uiState.value

            assertEquals(
                LiveNowState(
                    displayName = "Marisol Vega",
                    handle = "marisol.dev",
                    did = "did:plc:marisol",
                    avatarUrl = "https://cdn.example/avatar.jpg",
                    verifiedBadge = VerifiedBadge.Verified,
                    title = "Shape morphing in Compose, from scratch",
                    domain = "stream.place",
                    link = "https://stream.place/marisol.dev",
                    thumbUrl = "https://cdn.example/thumb.jpg",
                    canReport = true,
                    watchFailed = false,
                ),
                state,
            )
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Open)) }
            verify(exactly = 1) { analytics.log(any()) }
        }

    @Test
    fun `a status without a cid cannot be reported`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm(ROUTE.copy(statusCid = null))
            assertFalse(vm.uiState.value.canReport)

            vm.effects.test {
                vm.handleEvent(LiveNowEvent.ReportTapped)
                expectNoEvents()
            }
            verify(exactly = 0) { analytics.log(logged(LiveCardActionType.Report)) }
        }

    @Test
    fun `a stream that opened, in an app or a browser tab, is counted as watched`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.WatchFinished(WatchResult.OpenedApp))
                vm.handleEvent(LiveNowEvent.WatchFinished(WatchResult.OpenedBrowser))
                expectNoEvents()
            }
            assertFalse(vm.uiState.value.watchFailed)
            verify(exactly = 2) { analytics.log(logged(LiveCardActionType.Watch)) }
        }

    @Test
    fun `a stream that could not open says so and is not counted`() =
        runTest(mainDispatcher.dispatcher) {
            listOf(WatchResult.Failed, WatchResult.Refused).forEach { result ->
                val vm = vm()
                vm.effects.test {
                    vm.handleEvent(LiveNowEvent.WatchFinished(result))
                    expectNoEvents()
                }
                assertTrue(vm.uiState.value.watchFailed, "$result")
            }
            verify(exactly = 0) { analytics.log(logged(LiveCardActionType.Watch)) }
        }

    @Test
    fun `the failure note goes away once the stream opens`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            vm.handleEvent(LiveNowEvent.WatchFinished(WatchResult.Failed))
            assertTrue(vm.uiState.value.watchFailed)

            vm.handleEvent(LiveNowEvent.WatchFinished(WatchResult.OpenedBrowser))
            assertFalse(vm.uiState.value.watchFailed)
        }

    @Test
    fun `open profile closes the card and opens the author's profile, by DID`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                assertEquals(LiveNowEffect.CloseThen(Profile(handle = "did:plc:marisol")), awaitItem())
            }
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Profile)) }
        }

    @Test
    fun `open profile from the author's own profile only closes the card`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm(ROUTE.copy(openedFromProfile = true))
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                assertEquals(LiveNowEffect.CloseThen(null), awaitItem())
            }
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Profile)) }
        }

    @Test
    fun `a second open profile while the card is closing does nothing`() =
        runTest(mainDispatcher.dispatcher) {
            // Opened from the profile, the first tap only pops the card. The card
            // stays on screen while it slides out, so a second activation can
            // arrive; acted on, it would pop the profile underneath.
            val vm = vm(ROUTE.copy(openedFromProfile = true))
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                assertEquals(LiveNowEffect.CloseThen(null), awaitItem())
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                vm.handleEvent(LiveNowEvent.ReportTapped)
                expectNoEvents()
            }
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Profile)) }
            verify(exactly = 0) { analytics.log(logged(LiveCardActionType.Report)) }
        }

    @Test
    fun `report then open profile while the card is closing opens only the report`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.ReportTapped)
                awaitItem()
                vm.handleEvent(LiveNowEvent.ReportTapped)
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                expectNoEvents()
            }
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Report)) }
            verify(exactly = 0) { analytics.log(logged(LiveCardActionType.Profile)) }
        }

    @Test
    fun `a report that cannot be made does not close the card for good`() =
        runTest(mainDispatcher.dispatcher) {
            // No cid, no report (and no Report button). That tap must not use up
            // the card's one way out.
            val vm = vm(ROUTE.copy(statusCid = null))
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.ReportTapped)
                expectNoEvents()
                vm.handleEvent(LiveNowEvent.OpenProfileTapped)
                assertEquals(LiveNowEffect.CloseThen(Profile(handle = "did:plc:marisol")), awaitItem())
            }
        }

    @Test
    fun `report closes the card and opens the report sheet for the status record`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            vm.effects.test {
                vm.handleEvent(LiveNowEvent.ReportTapped)
                assertEquals(
                    LiveNowEffect.CloseThen(
                        Report.forLiveStatus(
                            uri = "at://did:plc:marisol/app.bsky.actor.status/self",
                            cid = "bafyreibenchlivestatus",
                        ),
                    ),
                    awaitItem(),
                )
            }
            verify(exactly = 1) { analytics.log(logged(LiveCardActionType.Report)) }
        }

    private companion object {
        val ROUTE =
            LiveNow(
                did = "did:plc:marisol",
                handle = "marisol.dev",
                displayName = "Marisol Vega",
                avatarUrl = "https://cdn.example/avatar.jpg",
                verifiedBadge = VerifiedBadge.Verified,
                statusUri = "at://did:plc:marisol/app.bsky.actor.status/self",
                statusCid = "bafyreibenchlivestatus",
                link = "https://stream.place/marisol.dev",
                domain = "stream.place",
                title = "Shape morphing in Compose, from scratch",
                thumbUrl = "https://cdn.example/thumb.jpg",
            )
    }
}
