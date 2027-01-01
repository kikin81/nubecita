package net.kikin.nubecita.designsystem.component

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.AppTheme
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.forcedDarkTheme
import net.kikin.nubecita.designsystem.nubecitaDarkColorScheme
import net.kikin.nubecita.designsystem.nubecitaLightColorScheme
import net.kikin.nubecita.designsystem.palette
import net.kikin.nubecita.designsystem.usesDynamicColor

/**
 * A small round sample of [theme]'s accent: its light color on the left and its dark color on
 * the right, or one color when the theme is pinned to a brightness.
 *
 * It shows the theme itself, whatever theme the app renders in. Decorative: it has no
 * semantics, because the label beside it names the theme.
 */
@Composable
fun ThemeSwatch(
    theme: AppTheme,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val startColor = remember(theme, context) { theme.schemeFor(context, darkTheme = theme.forcedDarkTheme ?: false).primary }
    val endColor = remember(theme, context) { theme.schemeFor(context, darkTheme = theme.forcedDarkTheme ?: true).primary }
    val ringColor = MaterialTheme.colorScheme.outline
    Canvas(modifier = modifier.size(SwatchSize)) {
        drawArc(color = startColor, startAngle = 90f, sweepAngle = 180f, useCenter = true)
        drawArc(color = endColor, startAngle = 270f, sweepAngle = 180f, useCenter = true)
        // The ring keeps a pale sample visible on a pale row.
        val stroke = 1.dp.toPx()
        drawArc(
            color = ringColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(size.width - stroke, size.height - stroke),
            style = Stroke(stroke),
        )
    }
}

// SuppressLint: the SDK_INT check guards both dynamic* calls, but lint's NewApi detector
// doesn't trace it through the combined condition (same as NubecitaTheme).
@SuppressLint("NewApi")
private fun AppTheme.schemeFor(
    context: Context,
    darkTheme: Boolean,
): ColorScheme =
    when {
        usesDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> nubecitaDarkColorScheme(palette)
        else -> nubecitaLightColorScheme(palette)
    }

private val SwatchSize = 32.dp

@Preview(name = "Every theme", showBackground = true)
@Composable
private fun ThemeSwatchPreview() {
    NubecitaTheme(dynamicColor = false) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTheme.entries.forEach { ThemeSwatch(theme = it) }
        }
    }
}
