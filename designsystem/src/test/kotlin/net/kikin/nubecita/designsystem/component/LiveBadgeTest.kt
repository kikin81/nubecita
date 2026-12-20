package net.kikin.nubecita.designsystem.component

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The compact LIVE pill's size: it follows the reader's font size, but only so far. */
class LiveBadgeTest {
    private fun heightAt(fontScale: Float): Float = liveBadgeCompactDensity(density = 3f, fontScale = fontScale).liveBadgeCompactHeight().value

    @Test
    fun `the pill is 12dp at the default font size`() {
        assertEquals(12f, heightAt(1f), 0.01f)
    }

    @Test
    fun `a smaller font size makes a smaller pill`() {
        assertEquals(0.85f, liveBadgeCompactDensity(density = 3f, fontScale = 0.85f).fontScale)
        assertEquals(10.8f, heightAt(0.85f), 0.01f)
    }

    @Test
    fun `the pill grows with the font size up to the cap`() {
        assertEquals(1.3f, liveBadgeCompactDensity(density = 3f, fontScale = 1.3f).fontScale)
        assertEquals(14.4f, heightAt(1.3f), 0.01f)
    }

    @Test
    fun `past the cap the pill stops growing`() {
        assertEquals(LIVE_BADGE_COMPACT_MAX_FONT_SCALE, liveBadgeCompactDensity(density = 3f, fontScale = 2f).fontScale)
        assertEquals(heightAt(1.3f), heightAt(1.5f), 0.001f)
        assertEquals(heightAt(1.3f), heightAt(2f), 0.001f)
    }

    @Test
    fun `the screen's density is passed through`() {
        assertEquals(2.625f, liveBadgeCompactDensity(density = 2.625f, fontScale = 2f).density)
    }

    @Test
    fun `at its largest the pill covers less than a fifth of a 40dp picture's height`() {
        // The pill's bottom edge sits on the tip of the burst's bottom lobe, so
        // this much of it lies over the picture.
        val overPicture = heightAt(2f) - LiveBurstPeakOutset.value
        assertTrue(overPicture < DEFAULT_AVATAR_SIZE.value / 5f) { "covers $overPicture dp" }
    }
}
