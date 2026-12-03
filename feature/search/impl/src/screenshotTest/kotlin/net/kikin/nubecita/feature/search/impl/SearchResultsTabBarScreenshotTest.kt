package net.kikin.nubecita.feature.search.impl

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.search.impl.ui.FittingSecondaryTabRow

/**
 * Screenshot coverage for the tab strip extracted from
 * [SearchScreenContent]. Captures tab order/labels and the selected
 * indicator across both tabs × light/dark. Addresses the Copilot
 * review concern on PR #201 that the orchestration branch was
 * otherwise uncovered by automated tests — the integrated
 * `non-blank query + TabRow + tab content` shape can't be screenshot-
 * tested because the per-tab Screens hoist `hiltViewModel()`, which
 * doesn't resolve under the layoutlib-based screenshot harness.
 */
@PreviewTest
@Preview(name = "search-results-tabbar-posts-active-light", showBackground = true)
@Preview(
    name = "search-results-tabbar-posts-active-dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SearchResultsTabBarPostsActiveScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 0, onSelectTab = {})
        }
    }
}

@PreviewTest
@Preview(name = "search-results-tabbar-people-active-light", showBackground = true)
@Preview(
    name = "search-results-tabbar-people-active-dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SearchResultsTabBarPeopleActiveScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 1, onSelectTab = {})
        }
    }
}

@PreviewTest
@Preview(name = "search-results-tabbar-feeds-active-light", showBackground = true)
@Preview(
    name = "search-results-tabbar-feeds-active-dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SearchResultsTabBarFeedsActiveScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 2, onSelectTab = {})
        }
    }
}

@PreviewTest
@Preview(name = "search-results-tabbar-packs-active-light", showBackground = true)
@Preview(
    name = "search-results-tabbar-packs-active-dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SearchResultsTabBarPacksActiveScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 3, onSelectTab = {})
        }
    }
}

// ─── Narrow windows (nubecita-3aa1.7) ────────────────────────────────────────
//
// At 280dp the four equal tabs left "People" too little room and it wrapped
// mid-word. The row now scrolls whenever a label would not fit its share on one
// line; the Spanish and Portuguese labels are longer ("Publicaciones",
// "Personas", "Paquetes"), so they are checked at the same width and at a phone's.

@PreviewTest
@Preview(name = "search-results-tabbar-narrow-280dp", showBackground = true, widthDp = 280)
@Preview(name = "search-results-tabbar-narrow-280dp-es419", showBackground = true, widthDp = 280, locale = "b+es+419")
@Preview(name = "search-results-tabbar-narrow-280dp-ptBR", showBackground = true, widthDp = 280, locale = "pt-rBR")
@Composable
private fun SearchResultsTabBarNarrowScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 1, onSelectTab = {})
        }
    }
}

@PreviewTest
@Preview(name = "search-results-tabbar-phone-360dp-es419", showBackground = true, widthDp = 360, locale = "b+es+419")
@Preview(name = "search-results-tabbar-phone-360dp-ptBR", showBackground = true, widthDp = 360, locale = "pt-rBR")
@Composable
private fun SearchResultsTabBarPhoneTranslatedScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            SearchResultsTabBar(selectedTabIndex = 0, onSelectTab = {})
        }
    }
}

/** The hashtag screen's Top / Latest tabs use the same row; two short labels fit 280dp. */
@PreviewTest
@Preview(name = "hashtag-sort-tabbar-narrow-280dp-es419", showBackground = true, widthDp = 280, locale = "b+es+419")
@Composable
private fun HashtagSortTabBarNarrowScreenshot() {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            FittingSecondaryTabRow(
                selectedTabIndex = 0,
                labels =
                    persistentListOf(
                        stringResource(R.string.search_posts_sort_top),
                        stringResource(R.string.search_posts_sort_latest),
                    ),
                onSelectTab = {},
            )
        }
    }
}
