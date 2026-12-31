package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An `adaptiveDialog()` route fills a narrow window and is a card in a wide one, so
 * unfolding the device changes what [rememberOnePageNavEntryDecorator] does with it. What
 * the user had in it, such as how far it was scrolled, has to stay.
 */
@RunWith(AndroidJUnit4::class)
class OnePageEntryStateTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private var windowSize by mutableStateOf(IntSize(COMPACT_PX, HEIGHT_PX))

    @Test
    fun dialogRoute_keepsItsState_whenTheWindowGetsWide_andNarrowAgain() {
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(1f),
                LocalWindowInfo provides
                    object : WindowInfo {
                        override val isWindowFocused = true
                        override val containerSize get() = windowSize
                    },
            ) {
                rememberDecoratedNavEntries(
                    entries =
                        listOf(
                            NavEntry<NavKey>(CardRoute, metadata = adaptiveDialog()) {
                                var count by rememberSaveable { mutableIntStateOf(0) }
                                Text("$count", Modifier.testTag(COUNT).clickable { count++ })
                            },
                        ),
                    entryDecorators = listOf(rememberOnePageNavEntryDecorator()),
                ).single().Content()
            }
        }
        repeat(2) { composeTestRule.onNodeWithTag(COUNT).performClick() }

        composeTestRule.runOnIdle { windowSize = IntSize(EXPANDED_PX, HEIGHT_PX) }
        composeTestRule.onNodeWithTag(COUNT).assertTextEquals("2")

        composeTestRule.runOnIdle { windowSize = IntSize(COMPACT_PX, HEIGHT_PX) }
        composeTestRule.onNodeWithTag(COUNT).assertTextEquals("2")
    }

    private data object CardRoute : NavKey

    private companion object {
        const val COUNT = "count"
        const val COMPACT_PX = 400
        const val EXPANDED_PX = 900
        const val HEIGHT_PX = 900
    }
}
