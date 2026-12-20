package net.kikin.nubecita.shell.adaptive

import android.view.KeyEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.window.core.layout.WindowSizeClass
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.adaptiveSheet
import net.kikin.nubecita.designsystem.NubecitaTheme

@Serializable
internal data object RootRoute : NavKey

@Serializable
internal data object HomeRoute : NavKey

@Serializable
internal data object CardRoute : NavKey

internal const val ROOT_TEXT = "root screen"
internal const val HOME_TEXT = "home screen"
internal const val CARD_TEXT = "card"
internal const val CARD_BODY_TAG = "card_body"
internal const val COUNT_BUTTON_TAG = "count_button"

private val CompactWindow = WindowSizeClass(widthDp = 400f, heightDp = 800f)
private val ExpandedWindow = WindowSizeClass(widthDp = 1000f, heightDp = 800f)

/**
 * A `NavDisplay` over `[Root, Home, Card]` with only [AdaptiveSheetSceneStrategy]
 * installed and `Card` tagged `adaptiveSheet()`: the shape `MainShell` gives the
 * live card, without the shell.
 *
 * [asDialog] stands in for the window width (the strategy reads it each time the
 * scene draws, as it reads the real size class in the app), so both presentations
 * run on one phone-sized emulator. [backCalls] counts what reaches `onBack`.
 */
internal class SheetHarness(
    startAsDialog: Boolean,
) {
    val backStack = mutableStateListOf<NavKey>(RootRoute, HomeRoute, CardRoute)
    var asDialog by mutableStateOf(startAsDialog)

    @Volatile
    var backCalls = 0

    @Volatile
    var homeDisposals = 0
}

/** Draws [harness]: see [SheetHarness]. */
@Composable
internal fun SheetHarnessContent(
    harness: SheetHarness,
    modifier: Modifier = Modifier,
) {
    NubecitaTheme {
        NavDisplay(
            backStack = harness.backStack,
            modifier = modifier,
            onBack = {
                harness.backCalls++
                harness.backStack.removeLastOrNull()
            },
            sceneStrategies =
                listOf(
                    AdaptiveSheetSceneStrategy { if (harness.asDialog) ExpandedWindow else CompactWindow },
                ),
            entryProvider =
                entryProvider {
                    entry<RootRoute> { Text(ROOT_TEXT) }
                    entry<HomeRoute> {
                        DisposableEffect(Unit) { onDispose { harness.homeDisposals++ } }
                        Text(HOME_TEXT)
                    }
                    entry<CardRoute>(metadata = adaptiveSheet()) { CardBody() }
                },
        )
    }
}

/** The entry's content: a short card with one piece of saveable state. */
@Composable
private fun CardBody() {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(280.dp)
                .testTag(CARD_BODY_TAG)
                .padding(24.dp),
    ) {
        Text(CARD_TEXT)
        Button(onClick = { count++ }, modifier = Modifier.testTag(COUNT_BUTTON_TAG)) {
            Text("count $count")
        }
    }
}

/** A real key press, delivered to whichever window has focus. Does not wait for Compose. */
internal fun pressKey(keyCode: Int) {
    InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(keyCode)
}

internal fun pressBackKey() = pressKey(KeyEvent.KEYCODE_BACK)

/**
 * A real touch on the scrim: a point near the top of the screen, above the sheet
 * (which hugs the bottom) and above the dialog card (which is centred and short).
 * Does not wait for Compose.
 */
internal fun tapScrim() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    device.click(device.displayWidth / 2, device.displayHeight / 6)
}
