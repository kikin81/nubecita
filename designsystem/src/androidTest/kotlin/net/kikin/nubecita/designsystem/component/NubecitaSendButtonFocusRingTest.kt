package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * The send button's keyboard focus ring: Tab onto it (as from the chat's message field)
 * draws the ring; a touch press does not.
 *
 * Measured by colour: the button is a 40dp circle centred in its 48dp touch target and the
 * ring is the target's outer 2dp, so the pixel 23dp above the button's centre (1dp inside the
 * target's top edge) is the ring's colour when focused and the row's background otherwise.
 * Measured from the centre because the node's reported bounds may be the 40dp button or the
 * 48dp target; both share a centre.
 */
class NubecitaSendButtonFocusRingTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModeManager: InputModeManager
    private var ringColor = Color.Unspecified

    @Test
    fun tabOntoTheSendButton_drawsTheRing() {
        setRow()
        assertFalse("no ring before anything is focused", ringPixelMatches())

        composeTestRule.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        composeTestRule.onNodeWithTag(BEFORE_TAG).requestFocus()
        composeTestRule.onNodeWithTag(BEFORE_TAG).performKeyInput { pressKey(Key.Tab) }
        composeTestRule.onNodeWithTag(SEND_TAG).assertIsFocused()

        assertTrue("keyboard focus must draw the ring around the send button", ringPixelMatches())
    }

    @Test
    fun touchPressOnTheSendButton_drawsNoRing() {
        setRow()
        val button = composeTestRule.onNodeWithTag(SEND_TAG).getUnclippedBoundsInRoot()
        val center = with(composeTestRule.density) { Offset(((button.left + button.right) / 2).toPx(), ((button.top + button.bottom) / 2).toPx()) }

        composeTestRule.onRoot().performTouchInput { down(center) }
        composeTestRule.waitForIdle()
        assertFalse("a press must not draw the focus ring", ringPixelMatches())
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertFalse("nor must the tap that follows", ringPixelMatches())
    }

    private fun setRow() {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                inputModeManager = LocalInputModeManager.current
                ringColor = MaterialTheme.colorScheme.secondary
                Row(modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp)) {
                    // Stands in for the message field the composer row tabs out of.
                    Box(
                        modifier = Modifier.size(48.dp).testTag(BEFORE_TAG).focusable(),
                    )
                    NubecitaSendButton(onClick = {}, modifier = Modifier.testTag(SEND_TAG))
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun ringPixelMatches(): Boolean {
        val button = composeTestRule.onNodeWithTag(SEND_TAG).getUnclippedBoundsInRoot()
        val (x, y) =
            with(composeTestRule.density) {
                ((button.left + button.right) / 2).roundToPx() to ((button.top + button.bottom) / 2 - 23.dp).roundToPx()
            }
        val pixel = composeTestRule.onRoot().captureToImage().toPixelMap()[x, y]
        return abs(pixel.red - ringColor.red) < TOLERANCE &&
            abs(pixel.green - ringColor.green) < TOLERANCE &&
            abs(pixel.blue - ringColor.blue) < TOLERANCE
    }

    private companion object {
        const val BEFORE_TAG = "before"
        const val SEND_TAG = "send"
        const val TOLERANCE = 0.08f
    }
}
