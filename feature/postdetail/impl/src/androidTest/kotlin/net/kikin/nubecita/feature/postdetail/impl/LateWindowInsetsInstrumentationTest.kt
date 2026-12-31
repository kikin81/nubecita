package net.kikin.nubecita.feature.postdetail.impl

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.PostCallbacks
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * A new window can draw its first frame before the system tells it about the status bar
 * (nubecita-96l4.2.4). The top bar grows then, and the thread has to move down with it.
 */
class LateWindowInsetsInstrumentationTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun threadMovesDownWhenTheStatusBarInsetArrivesLate() {
        val listState = LazyListState()
        var insets by mutableStateOf(statusBar(0))
        composeTestRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                NubecitaTheme(dynamicColor = false) {
                    PostDetailScreenContent(
                        state = PostDetailState(items = persistentListOf(), loadStatus = PostDetailLoadStatus.Idle),
                        snackbarHostState = remember { SnackbarHostState() },
                        callbacks = PostCallbacks.None,
                        onBack = {},
                        onRetry = {},
                        onRefresh = {},
                        listState = listState,
                    )
                }
            }
        }
        val before = composeTestRule.runOnIdle { listState.layoutInfo.beforeContentPadding }

        composeTestRule.runOnIdle { insets = statusBar(STATUS_BAR_PX) }

        val after = composeTestRule.runOnIdle { listState.layoutInfo.beforeContentPadding }
        assertEquals(before + STATUS_BAR_PX, after)
    }

    private fun statusBar(top: Int): WindowInsetsCompat =
        WindowInsetsCompat
            .Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, top, 0, 0))
            .build()

    private companion object {
        const val STATUS_BAR_PX = 100
    }
}
