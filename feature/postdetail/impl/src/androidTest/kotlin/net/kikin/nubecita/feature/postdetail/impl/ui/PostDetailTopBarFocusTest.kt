package net.kikin.nubecita.feature.postdetail.impl.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.requestFocus
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.postdetail.impl.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The thread's top bar is the same node before and after the thread loads
 * (nubecita-5j0u). It used to be emitted from two call sites (one while the
 * author was unknown, one after), so loading the thread built a new
 * `TopAppBar`, detached the focused Back button and dropped keyboard focus.
 * With no keyboard focus anchors to restore it (a device that reports no
 * hardware keyboard but sends key events), focus then fell to the navigation
 * rail.
 *
 * Drives the real stateful [PostDetailTopBar] with no `KeyboardFocusAnchors`
 * provided, so nothing but the bar's own identity can keep the focus.
 */
class PostDetailTopBarFocusTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var author by mutableStateOf<AuthorUi?>(null)
    private lateinit var inputModeManager: InputModeManager

    @Test
    fun focusedBackButtonKeepsFocusWhenTheThreadLoads() {
        composeTestRule.setContent {
            inputModeManager = LocalInputModeManager.current
            NubecitaTheme(dynamicColor = false) {
                PostDetailTopBar(
                    author = author,
                    listState = remember { LazyListState() },
                    focusIndex = if (author == null) -1 else 0,
                    onBack = {},
                )
            }
        }
        val back = composeTestRule.activity.getString(R.string.postdetail_back_content_description)

        composeTestRule.runOnIdle { assertTrue(inputModeManager.requestInputMode(InputMode.Keyboard)) }
        composeTestRule.onNodeWithContentDescription(back).requestFocus()
        composeTestRule.onNodeWithContentDescription(back).assertIsFocused()

        composeTestRule.runOnIdle { author = LOADED_AUTHOR }
        composeTestRule.onNodeWithContentDescription(back).assertIsFocused()
    }

    private companion object {
        val LOADED_AUTHOR =
            AuthorUi(
                did = "did:plc:fixtureauthor",
                handle = "jane.bsky.social",
                displayName = "Jane Appleseed",
                avatarUrl = null,
            )
    }
}
