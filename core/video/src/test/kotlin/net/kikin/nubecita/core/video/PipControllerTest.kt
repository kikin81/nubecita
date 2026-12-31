package net.kikin.nubecita.core.video

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.preferences.AutoplayPreference
import net.kikin.nubecita.core.preferences.ThemePreference
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class PipControllerTest {
    private class FakePreferences(
        initialPip: Boolean,
    ) : UserPreferencesRepository {
        val pipFlow = MutableStateFlow(initialPip)
        override val pipEnabled: Flow<Boolean> get() = pipFlow.asStateFlow()

        override suspend fun setPipEnabled(enabled: Boolean) {
            pipFlow.value = enabled
        }

        override val hasSeenOnboarding: Flow<Boolean> = flowOf(true)

        override suspend fun markOnboardingSeen() = Unit

        override val lastSelectedFeedUri: Flow<String?> = flowOf(null)

        override suspend fun setLastSelectedFeedUri(uri: String) = Unit

        override val themePreference: Flow<ThemePreference> = flowOf(ThemePreference.DYNAMIC)

        override suspend fun setThemePreference(preference: ThemePreference) = Unit

        override val autoplayPreference: Flow<AutoplayPreference> = flowOf(AutoplayPreference.ALWAYS)

        override suspend fun setAutoplayPreference(preference: AutoplayPreference) = Unit

        override val autoplayGifs: Flow<Boolean> = flowOf(true)

        override suspend fun setAutoplayGifs(enabled: Boolean) = Unit
    }

    private fun controller(
        deviceSupportsPip: Boolean,
        pipEnabled: Boolean = true,
        scope: CoroutineScope,
    ): Pair<PipController, FakePreferences> {
        val prefs = FakePreferences(pipEnabled)
        return PipController(deviceSupportsPip, prefs, scope) to prefs
    }

    // isEnabled truth table: enabled only when BOTH device support and user setting hold.

    @Test
    fun `isEnabled starts false on supported device until preference emits`() =
        runTest(UnconfinedTestDispatcher()) {
            val pendingFlow = MutableSharedFlow<Boolean>()
            val delayedPrefs =
                object : UserPreferencesRepository by FakePreferences(true) {
                    override val pipEnabled: Flow<Boolean> get() = pendingFlow
                }
            val pip = PipController(deviceSupportsPip = true, delayedPrefs, backgroundScope)
            assertFalse(pip.isEnabled.value)

            pendingFlow.emit(true)
            assertTrue(pip.isEnabled.value)
        }

    @Test
    fun `isEnabled is false when the device does not support PiP even if setting enabled`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pip, _) = controller(deviceSupportsPip = false, pipEnabled = true, scope = backgroundScope)
            assertFalse(pip.isEnabled.value)
        }

    @Test
    fun `isEnabled is false when the device supports PiP but setting disabled`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pip, _) = controller(deviceSupportsPip = true, pipEnabled = false, scope = backgroundScope)
            assertFalse(pip.isEnabled.value)
        }

    @Test
    fun `isEnabled is true only when device support and setting both hold`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pip, _) = controller(deviceSupportsPip = true, pipEnabled = true, scope = backgroundScope)
            assertTrue(pip.isEnabled.value)
        }

    @Test
    fun `isEnabled reacts to pipEnabled transitions on a supported device`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pip, prefs) = controller(deviceSupportsPip = true, pipEnabled = true, scope = backgroundScope)

            pip.isEnabled.test {
                assertTrue(awaitItem()) // enabled initially

                prefs.pipFlow.value = false
                assertFalse(awaitItem())

                prefs.pipFlow.value = true
                assertTrue(awaitItem())

                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `isEnabled never flips on an unsupported device regardless of setting changes`() =
        runTest(UnconfinedTestDispatcher()) {
            val (pip, prefs) = controller(deviceSupportsPip = false, pipEnabled = true, scope = backgroundScope)

            prefs.pipFlow.value = false
            assertFalse(pip.isEnabled.value)

            prefs.pipFlow.value = true
            assertFalse(pip.isEnabled.value)
        }

    @Test
    fun `a window leaving PiP because another entered it keeps isInPip`() =
        runTest {
            val (pip, _) = controller(deviceSupportsPip = true, scope = backgroundScope)
            pip.setInPip("first", true)
            pip.setInPip("second", true)

            pip.setInPip("first", false)

            assertTrue(pip.isInPip.value)
        }

    // isInPip is the Activity-driven flag (set by each window's PiP bridge).

    @Test
    fun `isInPip defaults to false and reflects setInPip`() =
        runTest {
            val (pip, _) = controller(deviceSupportsPip = true, scope = backgroundScope)
            assertFalse(pip.isInPip.value)

            pip.setInPip("window", true)
            assertTrue(pip.isInPip.value)

            pip.setInPip("window", false)
            assertFalse(pip.isInPip.value)
        }
}
