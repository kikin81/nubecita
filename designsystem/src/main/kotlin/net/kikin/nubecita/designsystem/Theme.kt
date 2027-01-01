package net.kikin.nubecita.designsystem

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.UiModeManager
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment

/**
 * Applies the brand theme for a user-selected [AppTheme].
 *
 * This is the overload the composition root uses; it resolves [appTheme] to its
 * brightness, color source and palette and delegates, so the contrast and
 * reduce-motion handling below has exactly one implementation.
 *
 * The two-argument overload is deliberately left intact for `@Preview` and
 * screenshot fixtures, which pass `dynamicColor = false` to pin deterministic
 * brand colors.
 */
@Composable
fun NubecitaTheme(
    appTheme: AppTheme,
    content: @Composable () -> Unit,
) {
    NubecitaTheme(
        darkTheme = appTheme.resolvesToDark(),
        dynamicColor = appTheme.usesDynamicColor,
        palette = appTheme.palette,
        content = content,
    )
}

@Composable
fun NubecitaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    NubecitaTheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor,
        palette = ThemePalette.NubecitaBlue,
        content = content,
    )
}

// SuppressLint: the Build.VERSION.SDK_INT >= S guard directly wraps the dynamic*
// calls, but AGP 9.2.0 lint's NewApi detector doesn't trace the guard through the
// nested-if structure. The runtime check is provably correct; the baseline
// fallback (paletteScheme) renders on pre-12 and when dynamicColor is off.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@SuppressLint("NewApi")
@Composable
private fun NubecitaTheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    palette: ThemePalette,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val contrastLevel = currentContrastLevel(context)
    val reduceMotion by reduceMotionState(context)

    val baseColorScheme =
        if (dynamicColor) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                paletteScheme(palette, darkTheme, contrastLevel)
            }
        } else {
            paletteScheme(palette, darkTheme, contrastLevel)
        }

    // Full Space may be drawn over the room, where near-black is transparent.
    val isFullSpace = rememberSpatialSessionEnvironment().isSpatialUiEnabled
    val colorScheme = if (darkTheme && isFullSpace) baseColorScheme.raisedForSeeThroughDisplay() else baseColorScheme

    val motionScheme =
        remember(reduceMotion) {
            NubecitaMotionScheme(isReduced = reduceMotion)
        }

    val tokens =
        NubecitaTokens(
            semanticColors = nubecitaSemanticColors(darkTheme),
            motion = if (reduceMotion) NubecitaMotion.Reduced else NubecitaMotion.Standard,
        )

    CompositionLocalProvider(
        LocalNubecitaTokens provides tokens,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            typography = nubecitaTypography,
            shapes = nubecitaShapes,
            motionScheme = motionScheme,
            content = content,
        )
    }
}

private fun paletteScheme(
    palette: ThemePalette,
    darkTheme: Boolean,
    contrastLevel: ContrastLevel,
): ColorScheme =
    when {
        darkTheme && contrastLevel == ContrastLevel.High -> nubecitaDarkHighContrastColorScheme(palette)
        darkTheme && contrastLevel == ContrastLevel.Medium -> nubecitaDarkMediumContrastColorScheme(palette)
        darkTheme -> nubecitaDarkColorScheme(palette)
        contrastLevel == ContrastLevel.High -> nubecitaLightHighContrastColorScheme(palette)
        contrastLevel == ContrastLevel.Medium -> nubecitaLightMediumContrastColorScheme(palette)
        else -> nubecitaLightColorScheme(palette)
    }

internal fun nubecitaSemanticColors(darkTheme: Boolean): NubecitaSemanticColors =
    if (darkTheme) {
        NubecitaSemanticColors(
            success = NubecitaPalette.Success80,
            onSuccess = NubecitaPalette.Neutral10,
            successContainer = NubecitaPalette.Success40,
            onSuccessContainer = NubecitaPalette.Success90,
            warning = NubecitaPalette.Warning80,
            onWarning = NubecitaPalette.Neutral10,
            videoOverlayScrim = VideoOverlayScrim,
            videoOverlayScrimSubtle = VideoOverlayScrimSubtle,
            onVideoOverlay = OnVideoOverlay,
            likeAccent = LikeAccentDark,
            repostAccent = RepostAccentDark,
            supporterAccent = SupporterAccentDark,
            liveAccent = LiveAccentDark,
            onLiveAccent = OnLiveAccent,
        )
    } else {
        NubecitaSemanticColors(
            success = NubecitaPalette.Success40,
            onSuccess = NubecitaPalette.Neutral100,
            successContainer = NubecitaPalette.Success90,
            onSuccessContainer = NubecitaPalette.Success40,
            warning = NubecitaPalette.Warning40,
            onWarning = NubecitaPalette.Neutral100,
            videoOverlayScrim = VideoOverlayScrim,
            videoOverlayScrimSubtle = VideoOverlayScrimSubtle,
            onVideoOverlay = OnVideoOverlay,
            likeAccent = LikeAccentLight,
            repostAccent = RepostAccentLight,
            supporterAccent = SupporterAccentLight,
            liveAccent = LiveAccentLight,
            onLiveAccent = OnLiveAccent,
        )
    }

// Video overlay tokens are theme-invariant — they sit on top of
// arbitrary user-supplied video content, so the contrast target is
// the video pixels rather than the page background. Held as named
// constants here (vs inlining `Color(0xCC...).copy(...)` at every
// call site) so the values stay consistent and the intent is named.
private val VideoOverlayScrim = NubecitaPalette.Neutral0.copy(alpha = 0.8f)
private val VideoOverlayScrimSubtle = NubecitaPalette.Neutral0.copy(alpha = 0.4f)
private val OnVideoOverlay = NubecitaPalette.Neutral100

// Social-action accent constants. Held here (vs the NubecitaPalette object)
// because they aren't part of the brand tonal palette — they're independent
// per-action colors chosen to match Bluesky's like/repost convention so the
// UI reads as expected by users primed by Bluesky/Twitter. Light + dark
// variants tuned for contrast against `colorScheme.surface` in each scheme.
// The light ones sit at HCT tone 44: they also color the small count text and
// the repost icon's active state, so they need 4.5:1 up to surfaceContainerHigh.
//
// Like: magenta/pink, distinct from `colorScheme.error` (which carries error
// semantics). Repost: green, distinct from `colorScheme.tertiary` (Orchid, a
// violet, in the brand scheme) and from `primary` (Sky). Hue distances from the
// brand ramps were a constraint on palette selection, not an afterthought:
// Sky sits 130 degrees off error, 98 off repost and 79 off like.
internal val LikeAccentLight = Color(0xFFC12277)
internal val LikeAccentDark = Color(0xFFF472B6)
internal val RepostAccentLight = Color(0xFF007844)
internal val RepostAccentDark = Color(0xFF4ADE80)

// Supporter (Nubecita Pro) accent: warm gold. Held here alongside the
// social-action accents (vs the brand tonal palette) because it's an
// independent status color, not part of the brand's tonal ramp. The
// dark variant is lifted toward a brighter gold for contrast against
// the dark `colorScheme.surface`.
private val SupporterAccentLight = Color(0xFFD9A521)
private val SupporterAccentDark = Color(0xFFF5C842)

// The live mark. Error50 / Error40 rather than the `error` role, which is a
// salmon (Error80) in dark. White on Error50 is 4.56:1, the tighter of the two;
// ColorSchemeTest pins both.
private val LiveAccentLight = NubecitaPalette.Error40
private val LiveAccentDark = NubecitaPalette.Error50
private val OnLiveAccent = NubecitaPalette.Neutral100

private enum class ContrastLevel { Standard, Medium, High }

@Composable
private fun currentContrastLevel(context: Context): ContrastLevel {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return ContrastLevel.Standard
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager ?: return ContrastLevel.Standard
    return contrastLevelFromValue(uiModeManager.contrast)
}

private fun contrastLevelFromValue(value: Float): ContrastLevel =
    when {
        value >= 0.66f -> ContrastLevel.High
        value >= 0.33f -> ContrastLevel.Medium
        else -> ContrastLevel.Standard
    }

@Composable
private fun reduceMotionState(context: Context): State<Boolean> =
    produceState(initialValue = isReduceMotionEnabled(), context) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val handler = Handler(Looper.getMainLooper())
        val observer =
            object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    value = isReduceMotionEnabled()
                }
            }
        context.contentResolver.registerContentObserver(uri, false, observer)
        awaitDispose { context.contentResolver.unregisterContentObserver(observer) }
    }

private fun isReduceMotionEnabled(): Boolean = !ValueAnimator.areAnimatorsEnabled()
