package net.kikin.nubecita.feature.composer.impl

import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.spatial.LocalSpatialWorkspace
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.rememberSpatialWorkspaceState
import net.kikin.nubecita.feature.composer.impl.state.ComposerState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** In the main panel of the Full Space workspace the toolbar floats below the panel, in the navigation bar's place. */
class ComposerWorkspaceToolbarTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var workspace: SpatialWorkspaceState

    @Test
    fun inTheWorkspace_theToolbarFloatsBelowThePanel() {
        setComposer(isInWorkspace = true)

        assertTrue(workspace.isToolbarShown)
        assertOneOfEach()
    }

    // Also the dialog above the workspace, where an Orbiter crashes: nothing offers it a workspace.
    @Test
    fun anywhereElse_theToolbarStaysInTheComposer() {
        setComposer(isInWorkspace = false)

        assertFalse(workspace.isToolbarShown)
        assertOneOfEach()
    }

    // It opens where the toolbar floats, and would cover Post.
    @Test
    fun whileTheOnScreenKeyboardIsUp_theToolbarIsInTheComposer() {
        setComposer(isInWorkspace = true, isKeyboardOnScreen = true)

        assertOneOfEach()
        val screen = composeTestRule.onNodeWithTag(COMPOSER).getBoundsInRoot()
        val post = composeTestRule.onNodeWithContentDescription("Post").getBoundsInRoot()
        // An Orbiter without a spatial session draws at the top of its parent.
        assertTrue(screen.bottom - post.bottom < 64.dp)
    }

    private fun assertOneOfEach() {
        composeTestRule.onNodeWithContentDescription("Post").assertIsDisplayed()
        composeTestRule.onAllNodesWithContentDescription("300 characters remaining").assertCountEquals(1)
    }

    private fun setComposer(
        isInWorkspace: Boolean,
        isKeyboardOnScreen: Boolean = false,
    ) {
        val field = TextFieldState()
        val snackbar = SnackbarHostState()
        composeTestRule.setContent {
            workspace = rememberSpatialWorkspaceState { false }
            NubecitaTheme {
                CompositionLocalProvider(LocalSpatialWorkspace provides if (isInWorkspace) workspace else null) {
                    ComposerScreenContent(
                        state = ComposerState(),
                        textFieldStateOf = { field },
                        snackbarHostState = snackbar,
                        deviceLocaleTag = "en-US",
                        onSubmit = {},
                        onCloseClick = {},
                        onAddImageClick = {},
                        onSuggestionClick = {},
                        onRetryParentLoad = {},
                        onLanguageChipClick = {},
                        onAudienceChipClick = {},
                        modifier = Modifier.testTag(COMPOSER),
                        isKeyboardOnScreen = isKeyboardOnScreen,
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        const val COMPOSER = "composer"
    }
}
