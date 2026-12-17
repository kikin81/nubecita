package net.kikin.nubecita.feature.onboarding.impl

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.preferences.AutoplayPreference
import net.kikin.nubecita.core.preferences.ThemePreference
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
internal class OnboardingViewModelTest {
    @RegisterExtension
    val mainDispatcher = MainDispatcherExtension()

    @Test
    fun `Skip marks the intro seen`() = assertExitMarksSeen(OnboardingEvent.Skip)

    @Test
    fun `Browse first marks the intro seen`() = assertExitMarksSeen(OnboardingEvent.BrowseFirst)

    @Test
    fun `Sign in marks the intro seen`() = assertExitMarksSeen(OnboardingEvent.SignIn)

    private fun assertExitMarksSeen(exit: OnboardingEvent) =
        runTest(mainDispatcher.dispatcher) {
            val prefs = RecordingPreferences()
            val vm = OnboardingViewModel(prefs)

            vm.handleEvent(exit)
            advanceUntilIdle()

            // The router leaves the intro on this flag; the VM navigates nowhere itself.
            assertEquals(1, prefs.markCalls)
            assertTrue(prefs.hasSeenOnboarding.first())
        }

    @Test
    fun `a failed write is swallowed, not thrown out of the ViewModel`() =
        runTest(mainDispatcher.dispatcher) {
            val prefs = FailingPreferences()
            val vm = OnboardingViewModel(prefs)

            vm.handleEvent(OnboardingEvent.BrowseFirst)
            advanceUntilIdle()

            assertEquals(1, prefs.markAttempts)
        }

    private class RecordingPreferences : UserPreferencesRepository {
        private val seen = MutableStateFlow(false)
        override val hasSeenOnboarding: Flow<Boolean> = seen.asStateFlow()
        var markCalls = 0

        override suspend fun markOnboardingSeen() {
            markCalls += 1
            seen.value = true
        }

        override val lastSelectedFeedUri: Flow<String?> = MutableStateFlow<String?>(null).asStateFlow()

        override suspend fun setLastSelectedFeedUri(uri: String) = Unit

        override val themePreference: Flow<ThemePreference> = flowOf(ThemePreference.DYNAMIC)

        override suspend fun setThemePreference(preference: ThemePreference) = Unit

        override val autoplayPreference: Flow<AutoplayPreference> = flowOf(AutoplayPreference.ALWAYS)

        override suspend fun setAutoplayPreference(preference: AutoplayPreference) = Unit

        override val autoplayGifs: Flow<Boolean> = flowOf(true)

        override suspend fun setAutoplayGifs(enabled: Boolean) = Unit

        override val pipEnabled: Flow<Boolean> = flowOf(true)

        override suspend fun setPipEnabled(enabled: Boolean) = Unit
    }

    private class FailingPreferences : UserPreferencesRepository {
        private val seen = MutableStateFlow(false)
        override val hasSeenOnboarding: Flow<Boolean> = seen.asStateFlow()
        var markAttempts = 0

        override suspend fun markOnboardingSeen() {
            markAttempts += 1
            error("simulated disk failure")
        }

        override val lastSelectedFeedUri: Flow<String?> = MutableStateFlow<String?>(null).asStateFlow()

        override suspend fun setLastSelectedFeedUri(uri: String) = Unit

        override val themePreference: Flow<ThemePreference> = flowOf(ThemePreference.DYNAMIC)

        override suspend fun setThemePreference(preference: ThemePreference) = Unit

        override val autoplayPreference: Flow<AutoplayPreference> = flowOf(AutoplayPreference.ALWAYS)

        override suspend fun setAutoplayPreference(preference: AutoplayPreference) = Unit

        override val autoplayGifs: Flow<Boolean> = flowOf(true)

        override suspend fun setAutoplayGifs(enabled: Boolean) = Unit

        override val pipEnabled: Flow<Boolean> = flowOf(true)

        override suspend fun setPipEnabled(enabled: Boolean) = Unit
    }
}
