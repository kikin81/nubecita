package net.kikin.nubecita.designsystem.spatial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.adaptive.SpatialScaffold
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** One bar floats below the main panel at a time. Without an XR session an Orbiter draws its content in place. */
class WorkspaceToolbarTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var toolbars by mutableIntStateOf(0)
    private var isCovered by mutableStateOf(false)

    @Before
    fun setUp() {
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalSpatialSessionEnvironment provides DefaultSpatialSessionEnvironment(isXr = true, isSpatialUiEnabled = true),
            ) {
                val workspace = rememberSpatialWorkspaceState { false }
                SpatialScaffold(
                    navigationSuiteType = NavigationSuiteType.NavigationRail,
                    navigationItems = { Box(Modifier.size(48.dp).testTag(NAVIGATION)) },
                    onToggleFullSpace = {},
                    workspace = workspace,
                ) {
                    repeat(toolbars) {
                        WorkspaceToolbar(workspace, cornerRadius = 28.dp, visible = !isCovered) { Box(Modifier.size(48.dp).testTag("$TOOLBAR$it")) }
                    }
                }
            }
        }
    }

    @Test
    fun aToolbar_takesThePlaceOfTheNavigationBar_whileItIsShown() {
        composeTestRule.onNodeWithTag(NAVIGATION).assertIsDisplayed()

        toolbars = 1

        composeTestRule.onNodeWithTag("${TOOLBAR}0").assertIsDisplayed()
        composeTestRule.onNodeWithTag(NAVIGATION).assertDoesNotExist()

        toolbars = 0

        composeTestRule.onNodeWithTag(NAVIGATION).assertIsDisplayed()
    }

    // One composer replacing another: the new one arrives before the old one is gone.
    @Test
    fun theNavigationBar_staysAwayUntilTheLastToolbarIsGone() {
        toolbars = 2
        composeTestRule.waitForIdle()

        toolbars = 1

        composeTestRule.onNodeWithTag(NAVIGATION).assertDoesNotExist()
    }

    // While the on-screen keyboard covers the place, the screen has the toolbar. The bar would only flash by.
    @Test
    fun aHiddenToolbar_keepsTheNavigationBarAway() {
        toolbars = 1
        composeTestRule.waitForIdle()

        isCovered = true

        composeTestRule.onNodeWithTag("${TOOLBAR}0").assertDoesNotExist()
        composeTestRule.onNodeWithTag(NAVIGATION).assertDoesNotExist()
    }

    private companion object {
        const val NAVIGATION = "navigation"
        const val TOOLBAR = "toolbar"
    }
}
