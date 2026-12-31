package net.kikin.nubecita.designsystem.component

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The focus ring of a control over a picture has to stand out from what is next to it on both
 * sides, whatever the picture: a ring along the control's edge can't be told from a white one.
 *
 * Measured on the pixels from outside each control's top edge towards its middle.
 */
class OverlayFocusRingContrastTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun ringStandsOut_overAWhitePicture() = assertRingsStandOut(Color.White)

    @Test
    fun ringStandsOut_overABlackPicture() = assertRingsStandOut(Color.Black)

    @Test
    fun ringStandsOut_overAMidGreyPicture() = assertRingsStandOut(Color(0xFF7F7F7F))

    private fun assertRingsStandOut(picture: Color) {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalOverlayFocusRingShown provides true) {
                    Column {
                        Cell(ICON, picture) { NubecitaOverlayIconButton(NubecitaIconName.Close, "Close", onClick = {}) }
                        Cell(STAT, picture) { NubecitaOverlayStatButton(NubecitaIconName.IosShare, "Share", onClick = {}) }
                        Cell(COUNT, picture) { NubecitaOverlayStatButton(NubecitaIconName.Favorite, "Like", onClick = {}, count = 4_600) }
                        Cell(PILL, picture) { NubecitaOverlayPill("ALT", onClick = {}) }
                    }
                }
            }
        }
        listOf(ICON to 22, STAT to 22, COUNT to COUNT_HALF_HEIGHT, PILL to 18).forEach { (tag, halfHeight) -> assertRingStandsOut(tag, halfHeight) }
    }

    private fun assertRingStandsOut(
        tag: String,
        halfHeight: Int,
    ) {
        val pixels = composeTestRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        val luminances = pixels.towardsTheMiddle(from = halfHeight + 6, to = halfHeight - 8)
        val end = luminances.indexOfLast { it > LIGHT }
        val start = (end downTo 0).firstOrNull { luminances[it] <= LIGHT }
        assertTrue("$tag: no ring next to a darker line on its outside: $luminances", start != null)
        // One pixel of antialiasing on either side of the ring.
        val outside = luminances[(start!! - 1).coerceAtLeast(0)]
        assertTrue("$tag: nothing was measured inside the ring: $luminances", end + 2 <= luminances.lastIndex)
        val inside = luminances[end + 2]
        assertTrue("$tag: contrast outside the ring is ${contrastWithWhite(outside)}: $luminances", contrastWithWhite(outside) >= 3f)
        assertTrue("$tag: contrast inside the ring is ${contrastWithWhite(inside)}: $luminances", contrastWithWhite(inside) >= 3f)
    }

    private fun PixelMap.towardsTheMiddle(
        from: Int,
        to: Int,
    ): List<Float> {
        val middle = height / 2
        val dp = composeTestRule.density.density
        return ((middle - from * dp).toInt()..(middle - to * dp).toInt()).map { this[width / 2, it].luminance() }
    }

    private fun contrastWithWhite(luminance: Float) = 1.05f / (luminance + 0.05f)

    private companion object {
        const val ICON = "icon"
        const val STAT = "stat"
        const val COUNT = "count"
        const val PILL = "pill"

        /** The icon, the label under it and what is around them. */
        const val COUNT_HALF_HEIGHT = 32

        /** Lighter than mid-grey, so only the ring and a white picture are. */
        const val LIGHT = 0.8f
    }
}

@Composable
private fun Cell(
    tag: String,
    picture: Color,
    content: @Composable () -> Unit,
) {
    Box(Modifier.testTag(tag).size(80.dp).background(picture), contentAlignment = Alignment.Center) { content() }
}
