package net.kikin.nubecita.feature.search.impl.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList

/**
 * A [SecondaryTabRow] of text tabs that turns into a [SecondaryScrollableTabRow]
 * when its labels do not fit one line each (nubecita-3aa1.7).
 *
 * A fixed tab row gives every tab an equal share of its width, so in a 280dp
 * window "People" wrapped mid-word ("Peopl / e"), and Spanish "Publicaciones"
 * does the same at phone widths. The row measures its own width with
 * `onSizeChanged` and each label with a [rememberTextMeasurer] in the tabs' text
 * style; while every label fits its share it renders the same [SecondaryTabRow]
 * as before, so wide rows look exactly as they did. The row's width is only
 * written when it is resized, never per frame.
 */
@Composable
internal fun FittingSecondaryTabRow(
    selectedTabIndex: Int,
    labels: ImmutableList<String>,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 0 until the first measure: treated as "fits", so the first frame is the
    // fixed row a wide window has always had.
    var rowWidthPx by remember { mutableIntStateOf(0) }
    val textMeasurer = rememberTextMeasurer()
    // The style a Tab gives its text (M3's tab label font is titleSmall).
    val labelStyle = MaterialTheme.typography.titleSmall
    val labelWidthsPx =
        remember(labels, labelStyle, textMeasurer) {
            labels.map { label -> textMeasurer.measure(label, style = labelStyle, maxLines = 1, softWrap = false).size.width }
        }
    val tabTextPaddingPx = with(LocalDensity.current) { 2 * TAB_TEXT_PADDING.roundToPx() }
    val fits = tabLabelsFitOneLine(rowWidthPx, labelWidthsPx, tabTextPaddingPx)
    val rowModifier = modifier.onSizeChanged { rowWidthPx = it.width }
    val tabs: @Composable () -> Unit = {
        labels.forEachIndexed { index, label ->
            Tab(
                selected = selectedTabIndex == index,
                onClick = { onSelectTab(index) },
                text = { Text(label) },
            )
        }
    }
    if (fits) {
        SecondaryTabRow(selectedTabIndex = selectedTabIndex, modifier = rowModifier, tabs = tabs)
    } else {
        SecondaryScrollableTabRow(
            selectedTabIndex = selectedTabIndex,
            modifier = rowModifier,
            edgePadding = 0.dp,
            tabs = tabs,
        )
    }
}

/**
 * Whether every label fits on one line in an equal share of [rowWidthPx], with
 * [tabTextPaddingPx] (both sides) around it as a Tab lays it out. An unmeasured
 * row (0) or no labels counts as fitting.
 */
internal fun tabLabelsFitOneLine(
    rowWidthPx: Int,
    labelWidthsPx: List<Int>,
    tabTextPaddingPx: Int,
): Boolean {
    if (rowWidthPx <= 0 || labelWidthsPx.isEmpty()) return true
    val tabWidth = rowWidthPx / labelWidthsPx.size
    return labelWidthsPx.all { it + tabTextPaddingPx <= tabWidth }
}

/** M3's horizontal padding on each side of a tab's text (internal `HorizontalTextPadding`). */
private val TAB_TEXT_PADDING = 16.dp
