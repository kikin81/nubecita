package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import net.kikin.nubecita.designsystem.spatial.SpatialRoutePhase
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The composer opens from the cinema while the cinema is still leaving: it has to get the letters. */
class CinemaPlayerFocusTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var phase by mutableStateOf(SpatialRoutePhase.Open)

    @Before
    fun leaveTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    @After
    fun restoreTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(true)

    @Test
    fun onItsWayOut_itLeavesTheFocusToTheNextScreen() {
        composeTestRule.setContent {
            Column {
                Box(Modifier.size(48.dp).testTag(NEXT_SCREEN).focusable())
                CinemaPlayer(
                    state = CinemaFixtures.state,
                    player = null,
                    phase = phase,
                    hasHardwareKeyboard = true,
                    onEvent = {},
                    onAuthorClick = {},
                    onPostClick = {},
                    isTheaterMode = false,
                    onTheaterModeToggle = null,
                    snackbarHostState = SnackbarHostState(),
                    comments = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        phase = SpatialRoutePhase.Closing
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(NEXT_SCREEN).requestFocus()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(NEXT_SCREEN).assertIsFocused()
    }

    private companion object {
        const val NEXT_SCREEN = "next screen"
    }
}
