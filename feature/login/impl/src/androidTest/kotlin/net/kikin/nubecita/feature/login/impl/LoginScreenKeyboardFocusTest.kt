package net.kikin.nubecita.feature.login.impl

import android.content.res.Configuration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * With a hardware keyboard the sign-in screen opens with focus in the handle field, so a
 * keyboard user can type at once and Tab on to the button (nubecita-hjov). Before, nothing
 * on the screen held focus and Tab left the app for the taskbar. Without a keyboard nothing
 * is focused, so a phone's soft keyboard does not pop up when the screen opens.
 *
 * The keyboard is faked through [LocalConfiguration], which is what
 * `rememberHasHardwareKeyboard` reads.
 */
@RunWith(AndroidJUnit4::class)
class LoginScreenKeyboardFocusTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun hardwareKeyboard_focusesTheHandleField() {
        setLoginScreen(hardwareKeyboard = true)
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun touchOnly_leavesTheHandleFieldUnfocused() {
        setLoginScreen(hardwareKeyboard = false)
        rule.onNode(hasSetTextAction()).assertIsNotFocused()
    }

    private fun setLoginScreen(hardwareKeyboard: Boolean) {
        rule.setContent {
            val configuration =
                Configuration(LocalConfiguration.current).apply {
                    if (hardwareKeyboard) {
                        keyboard = Configuration.KEYBOARD_QWERTY
                        hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_NO
                    } else {
                        keyboard = Configuration.KEYBOARD_NOKEYS
                        hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_YES
                    }
                }
            CompositionLocalProvider(LocalConfiguration provides configuration) {
                NubecitaTheme {
                    LoginScreen(state = LoginState(), onEvent = {})
                }
            }
        }
    }
}
