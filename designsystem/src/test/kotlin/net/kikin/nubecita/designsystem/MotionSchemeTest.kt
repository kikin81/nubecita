package net.kikin.nubecita.designsystem

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import net.kikin.nubecita.designsystem.component.TOGGLE_POP_VELOCITY
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Guards the speed ordering of [NubecitaMotionScheme]. The fast specs once
 * repeated the default ones, so every component asking for fast motion
 * (press feedback, toggles, shape morphs) moved at the default speed and
 * nothing failed.
 */
class MotionSchemeTest {
    private val scheme = NubecitaMotionScheme(isReduced = false)

    @Test
    fun fastSpatialSettlesSoonerThanDefaultSpatial() {
        val fast = durationMillis(scheme.fastSpatialSpec())
        val default = durationMillis(scheme.defaultSpatialSpec())
        assertTrue(fast < default * 0.8, "fast spatial $fast ms vs default $default ms")
    }

    @Test
    fun fastEffectsIsShorterThanDefaultEffects() {
        val fast = durationMillis(scheme.fastEffectsSpec())
        val default = durationMillis(scheme.defaultEffectsSpec())
        assertTrue(fast < default, "fast effects $fast ms vs default $default ms")
    }

    @Test
    fun effectsSpecsDoNotOvershoot() {
        listOf(scheme.fastEffectsSpec<Float>(), scheme.defaultEffectsSpec()).forEach { spec ->
            val peak = peak(TargetBasedAnimation(spec, Float.VectorConverter, 0f, 1f))
            assertTrue(peak <= 1f, "effects spec overshot to $peak")
        }
    }

    @Test
    fun togglePopPeaksAboutFifteenPercentOverFullSize() {
        val pop =
            TargetBasedAnimation(
                scheme.fastSpatialSpec(),
                Float.VectorConverter,
                initialValue = 1f,
                targetValue = 1f,
                initialVelocity = TOGGLE_POP_VELOCITY,
            )
        val peak = peak(pop)
        assertTrue(peak in 1.08f..1.22f, "toggle pop peaked at $peak")
        assertTrue(pop.durationNanos / 1_000_000 < 500, "toggle pop ran ${pop.durationNanos / 1_000_000} ms")
    }

    @Test
    fun reducedMotionTogglePopDoesNotMove() {
        val reduced = NubecitaMotionScheme(isReduced = true)
        val pop =
            TargetBasedAnimation(
                reduced.fastSpatialSpec(),
                Float.VectorConverter,
                initialValue = 1f,
                targetValue = 1f,
                initialVelocity = TOGGLE_POP_VELOCITY,
            )
        assertTrue(peak(pop) == 1f, "reduced-motion pop moved to ${peak(pop)}")
    }

    private fun durationMillis(spec: FiniteAnimationSpec<Float>): Long = TargetBasedAnimation(spec, Float.VectorConverter, 0f, 1f).durationNanos / 1_000_000

    private fun peak(animation: TargetBasedAnimation<Float, *>): Float {
        var max = Float.NEGATIVE_INFINITY
        var t = 0L
        while (t <= animation.durationNanos) {
            max = maxOf(max, animation.getValueFromNanos(t))
            t += 1_000_000
        }
        return max
    }
}
