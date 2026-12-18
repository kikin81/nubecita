package net.kikin.nubecita.feature.onboarding.impl

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val userPreferences: UserPreferencesRepository,
    ) : MviViewModel<OnboardingState, OnboardingEvent, OnboardingEffect>(OnboardingState) {
        override fun handleEvent(event: OnboardingEvent) {
            when (event) {
                OnboardingEvent.Skip,
                OnboardingEvent.BrowseFirst,
                OnboardingEvent.SignIn,
                -> finishOnboarding()
            }
        }

        /**
         * Marks the intro seen. `SessionRouter` reacts to the flag and leaves the
         * intro, so there is nothing to navigate here. The repository counts the
         * intro as seen for the rest of the process even when the write fails, so a
         * failure costs at most a second look at the intro on the next cold start.
         */
        private fun finishOnboarding() {
            viewModelScope.launch {
                try {
                    userPreferences.markOnboardingSeen()
                } catch (cancellation: CancellationException) {
                    // Structured concurrency: rethrow so the scope's teardown propagates.
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "Failed to persist hasSeenOnboarding=true on onboarding completion")
                }
            }
        }
    }
