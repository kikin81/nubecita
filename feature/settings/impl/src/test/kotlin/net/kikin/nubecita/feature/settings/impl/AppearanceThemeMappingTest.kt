package net.kikin.nubecita.feature.settings.impl

import net.kikin.nubecita.core.preferences.ThemePreference
import net.kikin.nubecita.designsystem.AppTheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AppearanceThemeMappingTest {
    @Test
    fun `each row samples the theme of the same name`() {
        ThemePreference.entries.forEach { preference ->
            val expected = preference.name.replace("_", "")
            assertEquals(expected, preference.toAppTheme().name.uppercase(), "wrong swatch for $preference")
        }
    }

    @Test
    fun `every theme has a row`() {
        assertEquals(AppTheme.entries.toSet(), ThemePreference.entries.map { it.toAppTheme() }.toSet())
    }

    @Test
    fun `every row has its own label`() {
        assertEquals(
            ThemePreference.entries.size,
            ThemePreference.entries
                .map { it.labelRes() }
                .toSet()
                .size,
        )
    }
}
