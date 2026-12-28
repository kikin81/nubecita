package net.kikin.nubecita.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.max
import kotlin.math.min

/**
 * On see-through glasses black is transparent, so in Full Space the dark surfaces are raised.
 * The two reference tones were judged through the lenses of an XREAL Aura (nubecita-l8ls.1).
 */
class SeeThroughColorSchemeTest {
    enum class Scheme(
        val colors: ColorScheme,
    ) {
        Dark(nubecitaDarkColorScheme()),
        DarkMediumContrast(nubecitaDarkMediumContrastColorScheme()),
        DarkHighContrast(nubecitaDarkHighContrastColorScheme()),

        /** Stands in for dynamic color, which takes its tones from the same Material roles. */
        MaterialBaseline(darkColorScheme()),
    }

    @ParameterizedTest
    @EnumSource
    fun `nothing is darker than the darkest tone that was easy to read`(scheme: Scheme) {
        val tooDark =
            scheme.colors
                .raisedForSeeThroughDisplay()
                .run {
                    mapOf(
                        "background" to background,
                        "surfaceDim" to surfaceDim,
                        "surfaceContainerLowest" to surfaceContainerLowest,
                    ) + ladder()
                }.filterValues { it.luminance() < DarkestReadable.luminance() }

        assertTrue(tooDark.isEmpty(), "too see-through: ${tooDark.keys}")
    }

    @ParameterizedTest
    @EnumSource
    fun `each depth role is still lighter than the one behind it`(scheme: Scheme) {
        val ladder =
            scheme.colors
                .raisedForSeeThroughDisplay()
                .ladder()
                .toList()

        ladder.zipWithNext().forEach { (behind, inFront) ->
            val (backName, back) = behind
            val (frontName, front) = inFront
            assertTrue(front.luminance() > back.luminance(), "$frontName is not lighter than $backName")
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `the tone of an Orbiter looks solid`(scheme: Scheme) {
        val orbiter = scheme.colors.raisedForSeeThroughDisplay().surfaceContainerHigh

        assertTrue(orbiter.luminance() >= DarkestSolid.luminance())
    }

    @ParameterizedTest
    @EnumSource
    fun `text keeps its contrast on every raised surface`(scheme: Scheme) {
        val raised = scheme.colors.raisedForSeeThroughDisplay()
        val failures =
            raised.ladder().flatMap { (name, surface) ->
                listOf("onSurface" to raised.onSurface, "onSurfaceVariant" to raised.onSurfaceVariant, "primary" to raised.primary)
                    .filter { (_, text) -> contrastRatio(surface, text) < 4.5 }
                    .map { (text, _) -> "$text on $name" }
            }

        assertTrue(failures.isEmpty(), "below 4.5:1: $failures")
    }

    private fun ColorScheme.ladder(): Map<String, Color> =
        linkedMapOf(
            "surface" to surface,
            "surfaceContainerLow" to surfaceContainerLow,
            "surfaceContainer" to surfaceContainer,
            "surfaceContainerHigh" to surfaceContainerHigh,
            "surfaceContainerHighest" to surfaceContainerHighest,
        )

    private fun contrastRatio(
        a: Color,
        b: Color,
    ): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private companion object {
        val DarkestReadable = Color(0xFF171A1D)
        val DarkestSolid = Color(0xFF2C2E32)
    }
}
