package net.kikin.nubecita.feature.settings.impl

import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.feeds.PinnedFeedsRepository
import net.kikin.nubecita.core.feeds.PinnedFeedsResult
import net.kikin.nubecita.core.preferences.CompanionPanelPreference
import net.kikin.nubecita.core.preferences.CompanionPanelSelection
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.data.models.PinnedFeedUi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
internal class CompanionPanelSettingsViewModelTest {
    @JvmField
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    private val following = pinned(PinnedFeedsRepository.FOLLOWING_FEED_URI, FeedKind.Following, "Following")
    private val cats = pinned("at://feeds/cats", FeedKind.Generator, "Cats")
    private val art = pinned("at://lists/art", FeedKind.List, "Art")
    private val pinnedFlow = MutableStateFlow(listOf(following, cats, art))
    private val preference = FakePreference()

    private fun vm() =
        CompanionPanelSettingsViewModel(
            pinnedFeedsRepository =
                mockk<PinnedFeedsRepository> {
                    every { observePinnedFeeds() } returns pinnedFlow.map { PinnedFeedsResult(it.toImmutableList(), usedFallback = false) }
                },
            preference = preference,
        )

    @Test
    fun `off by default, with the pinned feeds to choose from but not Following`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            advanceUntilIdle()

            assertEquals(CompanionPanelSelection.Off, vm.uiState.value.selected)
            assertEquals(
                listOf("Cats", "Art"),
                vm.uiState.value.feeds
                    .map { it.displayName },
            )
        }

    @Test
    fun `choosing saves the choice and shows it`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            advanceUntilIdle()

            vm.handleEvent(CompanionPanelSettingsEvent.Selected(CompanionPanelSelection.Feed(cats.uri)))
            advanceUntilIdle()

            assertEquals(CompanionPanelSelection.Feed(cats.uri), preference.stored.value)
            assertEquals(CompanionPanelSelection.Feed(cats.uri), vm.uiState.value.selected)
        }

    @Test
    fun `tapping the current choice writes nothing`() =
        runTest(mainDispatcher.dispatcher) {
            val vm = vm()
            advanceUntilIdle()

            vm.handleEvent(CompanionPanelSettingsEvent.Selected(CompanionPanelSelection.Off))
            advanceUntilIdle()

            assertEquals(0, preference.writes)
        }

    @Test
    fun `a chosen feed that was unpinned shows as off`() =
        runTest(mainDispatcher.dispatcher) {
            preference.stored.value = CompanionPanelSelection.Feed(cats.uri)
            pinnedFlow.value = listOf(following, art)
            val vm = vm()
            advanceUntilIdle()

            assertEquals(CompanionPanelSelection.Off, vm.uiState.value.selected)
        }

    @Test
    fun `a failed write shows the save error`() =
        runTest(mainDispatcher.dispatcher) {
            preference.failWrites = true
            val vm = vm()
            advanceUntilIdle()

            vm.effects.test {
                vm.handleEvent(CompanionPanelSettingsEvent.Selected(CompanionPanelSelection.Notifications))
                advanceUntilIdle()
                assertEquals(CompanionPanelSettingsEffect.ShowSaveError, awaitItem())
            }
        }

    private class FakePreference : CompanionPanelPreference {
        val stored = MutableStateFlow<CompanionPanelSelection>(CompanionPanelSelection.Off)
        var writes = 0
        var failWrites = false

        override val selection = stored

        override suspend fun setSelection(selection: CompanionPanelSelection) {
            if (failWrites) error("disk full")
            writes++
            stored.value = selection
        }
    }

    private companion object {
        fun pinned(
            uri: String,
            kind: FeedKind,
            name: String,
        ) = PinnedFeedUi(id = uri, uri = uri, kind = kind, displayName = name, avatarUrl = null)
    }
}
