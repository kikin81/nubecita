package net.kikin.nubecita.window

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import net.kikin.nubecita.core.common.navigation.AppWindowOpener
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment

/**
 * Whether "Open in new window" is offered: where two windows of the app fit side by side.
 * Not on an ordinary phone, not even in split screen, where each would be half a phone.
 *
 * [displaySmallestWidthDp] is the display's, not the window's: a narrow window on a desktop counts.
 */
internal fun offersNewWindows(
    displaySmallestWidthDp: Int,
    hasHinge: Boolean,
    isXr: Boolean,
    isFullSpace: Boolean,
): Boolean = !isFullSpace && (isXr || hasHinge || displaySmallestWidthDp >= MIN_DISPLAY_WIDTH_DP)

/** Where Material's medium width starts: two of the narrowest windows side by side. */
private const val MIN_DISPLAY_WIDTH_DP = 600

/** Opens [WindowActivity] windows, or null where they aren't offered; see [offersNewWindows]. */
@Composable
internal fun rememberAppWindowOpener(): AppWindowOpener? {
    val context = LocalContext.current
    // Changes with the display the window is on, and as a foldable opens.
    val configuration = LocalConfiguration.current
    val spatial = rememberSpatialSessionEnvironment()
    val isOffered =
        remember(context, configuration, spatial.isXr, spatial.isSpatialUiEnabled) {
            offersNewWindows(
                displaySmallestWidthDp = context.displaySmallestWidthDp(configuration),
                hasHinge = context.packageManager.hasSystemFeature(FEATURE_HINGE),
                isXr = spatial.isXr,
                isFullSpace = spatial.isSpatialUiEnabled,
            )
        }
    return remember(context, isOffered) {
        if (isOffered) AppWindowOpener { route -> context.startActivity(WindowActivity.intent(context, route)) } else null
    }
}

private fun Context.displaySmallestWidthDp(configuration: Configuration): Int {
    // Before Android 11 the window's own width: a split tablet is not offered another window.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return configuration.smallestScreenWidthDp
    val bounds = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    return (minOf(bounds.width(), bounds.height()) / resources.displayMetrics.density).toInt()
}

/** `PackageManager.FEATURE_SENSOR_HINGE_ANGLE`, by name: the constant is from Android 11. */
private const val FEATURE_HINGE = "android.hardware.sensor.hinge_angle"
