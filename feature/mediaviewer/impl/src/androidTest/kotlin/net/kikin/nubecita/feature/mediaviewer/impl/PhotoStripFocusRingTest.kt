package net.kikin.nubecita.feature.mediaviewer.impl

import android.graphics.Bitmap
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.data.models.ImageUi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The keyboard focus ring lies on the photo itself, which can be as white as the ring. */
@RunWith(AndroidJUnit4::class)
class PhotoStripFocusRingTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var inputModeManager: InputModeManager

    @Test
    fun ringStandsOut_onAWhitePhoto() = assertRingStandsOut(photo = 1, photoCount = 2)

    /** Next to the border of the open photo. */
    @Test
    fun ringStandsOut_onTheOpenWhitePhoto() = assertRingStandsOut(photo = 0, photoCount = 2)

    @Test
    fun ringStandsOut_onAWhitePhotoInTheCarousel() = assertRingStandsOut(photo = 1, photoCount = 4)

    private fun assertRingStandsOut(
        photo: Int,
        photoCount: Int,
    ) {
        val white = whitePicture()
        composeTestRule.setContent {
            inputModeManager = LocalInputModeManager.current
            PhotoStrip(
                List(photoCount) { ImageUi(fullsizeUrl = white, thumbUrl = white, altText = "photo $it", aspectRatio = 1f) }.toImmutableList(),
                rememberPagerState { photoCount },
            )
        }
        composeTestRule.waitUntil(TIMEOUT_MS) { pixels(photo).middle().luminance() > LIGHT }
        composeTestRule.runOnIdle { inputModeManager.requestInputMode(InputMode.Keyboard) }
        composeTestRule.onNodeWithContentDescription("photo $photo").requestFocus()
        composeTestRule.onNodeWithContentDescription("photo $photo").assertIsFocused()

        val fromTheEdge = pixels(photo).let { pixels -> (0..(EDGE_DP * composeTestRule.density.density).toInt()).map { pixels[pixels.width / 2, it].luminance() } }
        val lines =
            fromTheEdge.joinToString("") {
                if (it > LIGHT) {
                    "w"
                } else if (contrastWithWhite(it) >= 3f) {
                    "d"
                } else {
                    "-"
                }
            }
        assertTrue("a white line next to a dark one, from the edge: $lines", Regex("ww+-?dd+").containsMatchIn(lines))
    }

    private fun pixels(photo: Int): PixelMap = composeTestRule.onNodeWithContentDescription("photo $photo").captureToImage().toPixelMap()

    private fun PixelMap.middle(): Color = this[width / 2, height / 2]

    private fun contrastWithWhite(luminance: Float) = 1.05f / (luminance + 0.05f)

    private fun whitePicture(): String {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "white.png")
        val bitmap = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "file://${file.path}"
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L

        /** How far in from the photo's edge the ring and its lines are looked for. */
        const val EDGE_DP = 12
        const val LIGHT = 0.8f
    }
}
