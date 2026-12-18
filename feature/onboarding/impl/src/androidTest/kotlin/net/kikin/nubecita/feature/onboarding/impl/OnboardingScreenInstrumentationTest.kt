package net.kikin.nubecita.feature.onboarding.impl

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.onboarding.api.Onboarding
import net.kikin.nubecita.feature.onboarding.impl.testing.FakeUserPreferencesRepository
import net.kikin.nubecita.feature.onboarding.impl.testing.RecordingNavigator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import javax.inject.Inject

/**
 * Instrumentation coverage for [OnboardingScreen]. Verifies the
 * screen-driven user journey end-to-end with the production VM wired
 * to a [FakeUserPreferencesRepository] and a [RecordingNavigator]
 * exposed via [LocalAppNavigator]:
 *
 *  - First page renders the Welcome eyebrow + title; Skip is visible.
 *  - Tap Next FAB → pager advances to the last page; Skip gives way to
 *    "Browse first"; ExtendedFAB labeled "Sign in" replaces the circular
 *    FAB; the back-arrow IconButton becomes visible.
 *  - Skip and "Browse first" → flag persisted, nothing pushed (the router
 *    in `:app` moves to the shell on the flag).
 *  - "Sign in" → `Login` pushed above the intro, then the flag persisted.
 *
 * The routing itself (`SessionRouter`) is unit-tested in `:app`.
 */
@HiltAndroidTest
class OnboardingScreenInstrumentationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var preferences: UserPreferencesRepository

    private val navigator = RecordingNavigator(start = Onboarding)

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun firstPage_rendersWelcomeCopyAndSkipButton() {
        setOnboardingContent()

        composeTestRule.onNodeWithText(skipLabel()).assertIsDisplayed()
        composeTestRule.onNodeWithText(welcomeEyebrowUppercase()).assertIsDisplayed()
        // The Next FAB exists; the Sign-in ExtendedFAB is conditionally
        // composed on page 0, so the text node doesn't exist at all —
        // `assertDoesNotExist()` is the correct matcher (assertIsNotDisplayed
        // throws "no matching nodes found" on missing nodes).
        composeTestRule
            .onNodeWithContentDescription(nextContentDescription())
            .assertIsDisplayed()
        composeTestRule.onNodeWithText(signInLabel(), useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun tappingNextFab_advancesToLastPage_andSkipHides() {
        setOnboardingContent()

        composeTestRule
            .onNodeWithContentDescription(nextContentDescription())
            .performClick()

        // Wait for the pager's animateScrollToPage to settle and the
        // recomposition to flush. `waitForIdle` returns once Compose
        // reports no pending work.
        composeTestRule.waitForIdle()

        // Skip and "Browse first" share a Crossfade slot; once it settles, Skip
        // is gone from composition and "Browse first" is shown.
        composeTestRule.onNodeWithText(skipLabel()).assertDoesNotExist()
        composeTestRule.onNodeWithText(browseFirstLabel()).assertIsDisplayed()
        composeTestRule.onNodeWithText(signInLabel(), useUnmergedTree = true).assertIsDisplayed()
        // Back arrow is now part of the composition (was a Spacer on page 0).
        composeTestRule
            .onNodeWithContentDescription(backContentDescription())
            .assertIsDisplayed()
    }

    @Test
    fun tappingSignIn_pushesLoginAboveTheIntro_andPersistsFlag() {
        setOnboardingContent()
        composeTestRule
            .onNodeWithContentDescription(nextContentDescription())
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(signInLabel(), useUnmergedTree = true).performClick()

        val fake = preferences as FakeUserPreferencesRepository
        composeTestRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) { fake.markCalls > 0 }
        // Snapshot on the UI thread so the read is ordered after pending Compose work.
        val stack = composeTestRule.runOnIdle { navigator.backStack.toList() }
        assertEquals(listOf(Onboarding, Login), stack)
    }

    @Test
    fun tappingBrowseFirst_persistsFlag_andPushesNothing() {
        setOnboardingContent()
        composeTestRule
            .onNodeWithContentDescription(nextContentDescription())
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(browseFirstLabel()).performClick()

        val fake = preferences as FakeUserPreferencesRepository
        composeTestRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) { fake.markCalls > 0 }
        assertEquals(listOf(Onboarding), composeTestRule.runOnIdle { navigator.backStack.toList() })
        assertTrue(navigator.replaceToCalls.isEmpty())
    }

    @Test
    fun tappingSkip_persistsFlag_andPushesNothing() {
        setOnboardingContent()

        composeTestRule.onNodeWithText(skipLabel()).performClick()

        val fake = preferences as FakeUserPreferencesRepository
        composeTestRule.waitUntil(timeoutMillis = TIMEOUT_MILLIS) { fake.markCalls > 0 }
        assertEquals(listOf(Onboarding), composeTestRule.runOnIdle { navigator.backStack.toList() })
    }

    private fun setOnboardingContent() {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalAppNavigator provides navigator) {
                NubecitaTheme {
                    OnboardingScreen()
                }
            }
        }
    }

    private fun skipLabel(): String = string(R.string.onboarding_skip)

    private fun signInLabel(): String = string(R.string.onboarding_sign_in)

    private fun browseFirstLabel(): String = string(R.string.onboarding_browse_first)

    private fun welcomeEyebrowUppercase(): String = string(R.string.onboarding_page_welcome_eyebrow).uppercase()

    private fun nextContentDescription(): String = string(R.string.onboarding_next_content_description)

    private fun backContentDescription(): String = string(R.string.onboarding_back_content_description)

    private fun string(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
