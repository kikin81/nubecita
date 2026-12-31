package net.kikin.nubecita.feature.composer.impl.internal

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The composer's pickers on a half-folded device (nubecita-96l4.2.6): the card stays
 * above the fold, and a picker taller than that half keeps its buttons on screen.
 * The posture is faked through `hingeInsets`, since a phone emulator has no hinge.
 */
class ComposerPickerPopupTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var windowHeight by mutableIntStateOf(0)

    @Test
    fun card_staysAboveTheFold() {
        setPopup { Box(Modifier.width(200.dp).height(300.dp).testTag("card")) }
        assertAboveTheFold("card")
    }

    @Test
    fun audiencePicker_keepsItsButtonsAboveTheFold() {
        setPopup {
            AudiencePickerContent(
                audience = PostAudience.DEFAULT,
                saveAsDefault = false,
                onAudienceChange = {},
                onSaveAsDefaultChange = {},
                onReset = {},
                onConfirm = {},
                onDismiss = {},
            )
        }
        assertAboveTheFold(AUDIENCE_CONFIRM_TEST_TAG)
    }

    private fun setPopup(content: @Composable () -> Unit) {
        composeTestRule.setContent {
            NubecitaTheme {
                windowHeight = LocalWindowInfo.current.containerSize.height
                ComposerPickerPopup(
                    onDismiss = {},
                    properties = PopupProperties(focusable = true),
                    hingeInsets = WindowInsets(bottom = windowHeight / 2),
                    content = content,
                )
            }
        }
    }

    private fun assertAboveTheFold(tag: String) {
        composeTestRule.waitForIdle()
        val node = composeTestRule.onNodeWithTag(tag).fetchSemanticsNode()
        // `size` is the unclipped layout size, so a button cut off by the card fails too.
        val bottom = node.positionOnScreen.y + node.size.height
        assertTrue("$tag has no height", node.boundsInWindow.height > 0f)
        assertTrue("$tag ends at $bottom, fold at ${windowHeight / 2}", bottom <= windowHeight / 2 + 1)
    }
}
