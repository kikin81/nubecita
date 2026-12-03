package net.kikin.nubecita.shell.adaptive

import android.view.View
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.Serializable
import net.kikin.nubecita.designsystem.NubecitaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for nubecita-3aa1.7: in a desktop window an `adaptiveDialog()`
 * route's top bar went under the caption bar after a resize carried it into the
 * dialog, and sat a caption's height too low after a resize carried it back out.
 *
 * An entry resolves `WindowInsets` from the window it was first composed in, and
 * Navigation 3 moves it between the activity window and [AdaptiveDialogScene]'s
 * `Dialog` window without recomposing its top bar. On a desktop the two windows
 * disagreed: the platform lays the activity's content out below the caption bar
 * (so its Compose view reports no caption inset), while the dialog window covers
 * the caption and reported it. The test sets up the same disagreement on any
 * device: both windows get a fake caption bar, and the activity window's content
 * frame consumes it the way the platform does. Then one entry opened full-screen
 * and one opened in the dialog swap places, and each top bar must land where a
 * freshly opened one sits in that window.
 *
 * The move is staged by hand, as in [AdaptiveDialogSceneMoveTest], because the
 * fault needs the entry's nodes to MOVE between the windows.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveDialogSceneInsetsTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Serializable
    private data object DialogRoute : NavKey

    @Test
    fun topBar_staysBelowCaptionBar_whenEntriesMoveBetweenFullScreenAndDialog() {
        var swapped by mutableStateOf(false)
        var hostView: View? = null
        var dialogView: View? = null
        composeTestRule.setContent {
            NubecitaTheme {
                val opensFullScreen = remember { movableContentOf { TopBarScreen(OPENS_FULL_SCREEN) } }
                val opensInDialog = remember { movableContentOf { TopBarScreen(OPENS_IN_DIALOG) } }
                val dialogScene =
                    remember {
                        AdaptiveDialogScene(
                            key = DialogRoute,
                            dialogRun =
                                listOf(
                                    NavEntry<NavKey>(DialogRoute) {
                                        CaptureView { dialogView = it }
                                        if (swapped) opensFullScreen() else opensInDialog()
                                    },
                                ),
                            previousEntries = emptyList(),
                            overlaidEntries = emptyList(),
                            onBack = {},
                        )
                    }
                // The app's SharedTransitionLayout around the full-screen scene.
                SharedTransitionLayout {
                    CaptureView { hostView = it }
                    if (swapped) opensInDialog() else opensFullScreen()
                }
                dialogScene.content()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle {
            val host = checkNotNull(hostView).rootView
            val dialog = checkNotNull(dialogView).rootView
            host.giveFakeCaptionBar()
            // The platform lays an activity's content out below an opaque caption bar.
            host.findViewById<View>(android.R.id.content).consumeCaptionBarLikeThePlatform()
            dialog.giveFakeCaptionBar()
            ViewCompat.requestApplyInsets(host)
            ViewCompat.requestApplyInsets(dialog)
        }
        composeTestRule.waitForIdle()

        val freshFullScreen = titleTopInWindow(OPENS_FULL_SCREEN)
        val freshDialog = titleTopInWindow(OPENS_IN_DIALOG)
        // The fake caption bar took effect in both windows.
        assertTrue("full-screen title at $freshFullScreen", freshFullScreen >= CAPTION_BAR_PX)
        assertTrue("dialog title at $freshDialog", freshDialog >= CAPTION_BAR_PX)

        swapped = true
        composeTestRule.waitForIdle()

        assertEquals("moved into the dialog", freshDialog, titleTopInWindow(OPENS_FULL_SCREEN), 0.5f)
        assertEquals("moved to full screen", freshFullScreen, titleTopInWindow(OPENS_IN_DIALOG), 0.5f)
    }

    private fun titleTopInWindow(tag: String): Float =
        composeTestRule
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .positionInWindow.y
}

/** Taller than any real status bar, so the caption bar decides the top inset. */
private const val CAPTION_BAR_PX = 200
private const val OPENS_FULL_SCREEN = "opens-full-screen"
private const val OPENS_IN_DIALOG = "opens-in-dialog"

/** Adds a [CAPTION_BAR_PX] caption bar to the insets this window's views receive. */
private fun View.giveFakeCaptionBar() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        WindowInsetsCompat
            .Builder(insets)
            .setInsets(WindowInsetsCompat.Type.captionBar(), Insets.of(0, CAPTION_BAR_PX, 0, 0))
            .build()
    }
}

private fun View.consumeCaptionBarLikeThePlatform() {
    ViewCompat.setOnApplyWindowInsetsListener(this) { frame, insets ->
        val caption = insets.getInsets(WindowInsetsCompat.Type.captionBar())
        frame.setPadding(caption.left, caption.top, caption.right, caption.bottom)
        insets.inset(caption)
    }
}

@Composable
private fun CaptureView(onView: (View) -> Unit) {
    val view = LocalView.current
    SideEffect { onView(view) }
}

/** A route with the default top bar, which pads itself by the system bars. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBarScreen(tag: String) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = { TopAppBar(title = { Text(text = tag, modifier = Modifier.testTag(tag)) }) },
    ) { innerPadding -> Box(Modifier.padding(innerPadding)) }
}
