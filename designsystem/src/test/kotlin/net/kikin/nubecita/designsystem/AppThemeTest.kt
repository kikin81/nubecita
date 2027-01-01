package net.kikin.nubecita.designsystem

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The [AppTheme] resolution table from `openspec/changes/add-theme-selection`.
 *
 * Both halves are pure properties precisely so they can be asserted here without
 * a Compose runtime — the only Composable part is `resolvesToDark()`, which is
 * `forcedDarkTheme ?: isSystemInDarkTheme()` and carries no branch of its own.
 */
class AppThemeTest {
    @Test
    fun dynamic_usesWallpaperColor() {
        assertTrue(AppTheme.Dynamic.usesDynamicColor)
    }

    @Test
    fun lightAndDark_optOutOfWallpaperColor() {
        // Picking an explicit brightness means picking the brand palette —
        // there is no second "use wallpaper colors" axis (design D1).
        assertFalse(AppTheme.Light.usesDynamicColor)
        assertFalse(AppTheme.Dark.usesDynamicColor)
    }

    @Test
    fun dynamic_defersDarknessToTheOs() {
        assertNull(AppTheme.Dynamic.forcedDarkTheme)
    }

    @Test
    fun light_forcesLight() {
        assertEquals(false, AppTheme.Light.forcedDarkTheme)
    }

    @Test
    fun dark_forcesDark() {
        assertEquals(true, AppTheme.Dark.forcedDarkTheme)
    }

    @Test
    fun onlyLightAndDarkPinTheBrightness() {
        // Every color theme follows the OS, so a theme never needs a light and a
        // dark entry of its own.
        val pinned = AppTheme.entries.filter { it.forcedDarkTheme != null }
        assertEquals(listOf(AppTheme.Light, AppTheme.Dark), pinned)
    }

    @Test
    fun onlyDynamicUsesTheWallpaper() {
        assertEquals(listOf(AppTheme.Dynamic), AppTheme.entries.filter { it.usesDynamicColor })
    }

    @Test
    fun everyColorThemeHasItsOwnPalette() {
        val colorThemes = listOf(AppTheme.NubecitaBlue, AppTheme.Storm, AppTheme.Sunbeam, AppTheme.Dusk)
        assertEquals(ThemePalette.all.values.toList(), colorThemes.map { it.palette })
        assertEquals(colorThemes.size, colorThemes.map { it.palette }.toSet().size)
    }

    @Test
    fun theOptionListIsExactlyTheSpecifiedThemes() {
        // Pins the rendering-side option set and its order. The Appearance
        // picker actually renders ThemePreference.entries — it edits storage —
        // so the value of this test is that the two enums cannot drift apart:
        // :app maps between them with exhaustive `when`s, and adding a theme to
        // one without the other would break that mapping. Failing here is the
        // prompt to extend both, plus the screen's baselines.
        assertEquals(
            listOf(
                AppTheme.Dynamic,
                AppTheme.Light,
                AppTheme.Dark,
                AppTheme.NubecitaBlue,
                AppTheme.Storm,
                AppTheme.Sunbeam,
                AppTheme.Dusk,
            ),
            AppTheme.entries.toList(),
        )
    }
}
