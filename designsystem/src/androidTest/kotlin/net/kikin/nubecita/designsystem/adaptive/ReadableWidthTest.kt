package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** [readableWidth] caps and centres the content, while the row keeps the width of its pane. */
class ReadableWidthTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun widePane_centresAColumnOfTheMaximumWidth() {
        setPane(900.dp)

        composeTestRule.onNodeWithTag(ROW).assertWidthIsEqualTo(900.dp)
        composeTestRule.onNodeWithTag(COLUMN).assertWidthIsEqualTo(600.dp)
        val row = composeTestRule.onNodeWithTag(ROW).getUnclippedBoundsInRoot()
        val column = composeTestRule.onNodeWithTag(COLUMN).getUnclippedBoundsInRoot()
        assertEquals(150f, (column.left - row.left).value, 1f)
        assertEquals(150f, (row.right - column.right).value, 1f)
    }

    @Test
    fun narrowPane_fillsThePane() {
        setPane(360.dp)

        composeTestRule.onNodeWithTag(ROW).assertWidthIsEqualTo(360.dp)
        composeTestRule.onNodeWithTag(COLUMN).assertWidthIsEqualTo(360.dp)
    }

    private fun setPane(width: Dp) {
        composeTestRule.setContent {
            // requiredWidth: the pane may be wider than the test device's screen.
            Box(modifier = Modifier.requiredWidth(width)) {
                Box(modifier = Modifier.testTag(ROW).readableWidth(600.dp)) {
                    Box(modifier = Modifier.testTag(COLUMN).fillMaxWidth().height(10.dp))
                }
            }
        }
    }

    private companion object {
        const val ROW = "row"
        const val COLUMN = "column"
    }
}
