package net.kikin.nubecita.feature.livenow.impl

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** What the live card says to a screen reader and where each of its buttons goes. */
class LiveNowContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val taps = mutableListOf<String>()
    private var state by mutableStateOf(STATE)

    private fun setCard() {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                LiveNowContent(
                    state = state,
                    onWatch = { taps += "watch" },
                    onOpenProfile = { taps += "profile" },
                    onReport = { taps += "report" },
                )
            }
        }
    }

    @Test
    fun watchNow_saysWhereItGoesAndThatItLeavesTheApp() {
        setCard()

        composeTestRule
            .onNodeWithTag(LiveNowTestTags.WATCH)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertContentDescriptionEquals("Watch now on stream.place, opens another app")
            .performClick()

        assertEquals(listOf("watch"), taps)
    }

    @Test
    fun theTitleIsTheCardsHeading() {
        setCard()

        composeTestRule.onNodeWithText("Shape morphing in Compose, from scratch").assert(isHeading())
    }

    @Test
    fun openProfileAndReport_eachCallTheirOwnAction() {
        setCard()

        composeTestRule.onNodeWithTag(LiveNowTestTags.OPEN_PROFILE).assertHasClickAction().performClick()
        composeTestRule.onNodeWithTag(LiveNowTestTags.REPORT).assertHasClickAction().performClick()

        assertEquals(listOf("profile", "report"), taps)
    }

    @Test
    fun aStatusThatCannotBeReported_hasNoReport() {
        state = STATE.copy(canReport = false)
        setCard()

        composeTestRule.onNodeWithTag(LiveNowTestTags.REPORT).assertDoesNotExist()
        composeTestRule.onNodeWithTag(LiveNowTestTags.OPEN_PROFILE).assertIsDisplayed()
    }

    @Test
    fun aFailedWatch_isAnnouncedWhenItAppears() {
        setCard()
        composeTestRule.onNodeWithTag(LiveNowTestTags.WATCH_FAILED).assertDoesNotExist()

        state = STATE.copy(watchFailed = true)

        composeTestRule
            .onNodeWithTag(LiveNowTestTags.WATCH_FAILED)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        composeTestRule.onNodeWithText("Couldn't open the stream").assertIsDisplayed()
    }

    private companion object {
        val STATE =
            LiveNowState(
                displayName = "Marisol Vega",
                handle = "marisol.dev",
                did = "did:plc:marisol",
                avatarUrl = null,
                verifiedBadge = VerifiedBadge.Verified,
                title = "Shape morphing in Compose, from scratch",
                domain = "stream.place",
                link = "https://stream.place/marisol.dev",
                thumbUrl = null,
                canReport = true,
            )
    }
}
