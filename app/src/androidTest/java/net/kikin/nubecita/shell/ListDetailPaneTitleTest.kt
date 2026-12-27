package net.kikin.nubecita.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The list-detail scaffold names its own panes for accessibility, so the app must not set a
 * second `paneTitle` inside them: a screen reader would announce each pane twice. Fails if a
 * library update drops the titles, which is when the app would need its own.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@RunWith(AndroidJUnit4::class)
class ListDetailPaneTitleTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun theScaffoldNamesTheListAndTheDetailPane() {
        rule.setContent { TwoPanes() }

        val list = paneTitles(around = LIST)
        val detail = paneTitles(around = DETAIL)
        assertEquals("one title around the list: $list", 1, list.size)
        assertEquals("one title around the detail: $detail", 1, detail.size)
        assertNotEquals(list, detail)
    }

    private fun paneTitles(around: String): List<String> =
        rule
            .onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and hasAnyDescendant(hasText(around)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.PaneTitle] }

    @Composable
    private fun TwoPanes() {
        NavDisplay(
            backStack = remember { mutableStateListOf<Any>(LIST, DETAIL) },
            sceneStrategies =
                listOf(
                    rememberListDetailSceneStrategy(
                        directive =
                            PaneScaffoldDirective(
                                maxHorizontalPartitions = 2,
                                horizontalPartitionSpacerSize = 0.dp,
                                maxVerticalPartitions = 1,
                                verticalPartitionSpacerSize = 0.dp,
                                defaultPanePreferredWidth = 180.dp,
                                excludedBounds = emptyList(),
                            ),
                    ),
                ),
            entryProvider =
                entryProvider {
                    entry(key = LIST, metadata = ListDetailSceneStrategy.listPane()) { Pane(LIST) }
                    entry(key = DETAIL, metadata = ListDetailSceneStrategy.detailPane()) { Pane(DETAIL) }
                },
        )
    }

    @Composable
    private fun Pane(text: String) {
        Box(modifier = Modifier.fillMaxSize()) { Text(text) }
    }

    private companion object {
        const val LIST = "the list"
        const val DETAIL = "the detail"
    }
}
