package net.kikin.nubecita.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class NubecitaTokens(
    val spacing: NubecitaSpacing = NubecitaSpacing(),
    val sizing: NubecitaSizing = NubecitaSizing(),
    val elevation: NubecitaElevation = NubecitaElevation(),
    val semanticColors: NubecitaSemanticColors,
    val motion: NubecitaMotion = NubecitaMotion.Standard,
    val motionDurations: NubecitaDurations = NubecitaDurations(),
    val extendedShape: NubecitaExtendedShape = NubecitaExtendedShape(),
    val extendedTypography: NubecitaExtendedTypography = NubecitaExtendedTypography(),
)

data class NubecitaSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    /**
     * Strong scrim (≈ 80% black) painted behind compact controls
     * floating on top of arbitrary video content — duration chips,
     * mute-icon buttons, etc. **Theme-invariant**: a video player
     * surface paints user-supplied content underneath, so the
     * contrast target is the video pixels, not the page background.
     * Light + dark schemes use the same value.
     */
    val videoOverlayScrim: Color,
    /**
     * Subtle scrim (≈ 40% black) painted across the full player
     * surface to host a centered affordance like "tap to resume" —
     * dimmer than [videoOverlayScrim] so the underlying video stays
     * legible behind the affordance. **Theme-invariant** for the
     * same reason as [videoOverlayScrim].
     */
    val videoOverlayScrimSubtle: Color,
    /**
     * Content color drawn on top of [videoOverlayScrim] /
     * [videoOverlayScrimSubtle] — icon tint, label text. White so
     * affordances stay legible against a dark scrim regardless of
     * the underlying video content. **Theme-invariant**.
     */
    val onVideoOverlay: Color,
    /**
     * Magenta/pink accent reserved for the like-family social action
     * (Like, LikeViaRepost). The M3 `colorScheme.error` token is the
     * closest neighbor in the brand scheme but reads as an error
     * affordance to users — likes deserve a distinct, joyful tint
     * that isn't conflated with error semantics. Used by
     * `NotificationReasonIcon` and `PostCard`'s like action. Over
     * video or a photo use [likeAccentOnVideo].
     */
    val likeAccent: Color,
    /**
     * Green accent reserved for the repost-family social action
     * (Repost, RepostViaRepost). `colorScheme.tertiary` is Orchid, a
     * violet, in the brand scheme, and no brand accent reads as
     * "repost" to users primed by Bluesky/Twitter conventions — which
     * is the whole point of holding this colour outside the tonal
     * palette. Used by `NotificationReasonIcon` and `PostCard`'s
     * repost action. Over video or a photo use [repostAccentOnVideo].
     */
    val repostAccent: Color,
    /**
     * Warm gold accent reserved for the Nubecita Pro "Supporter" badge
     * (the medal glyph + label shown on a Pro user's own profile hero).
     * Deliberately distinct from `colorScheme.primary` (sky — the app's
     * action color) and from `likeAccent` / `repostAccent` so the badge
     * reads as a celebratory status marker, not an action affordance.
     * Neutral, NOT an identity-verification signal. Introduced for the
     * Tier-1 self-visible badge and reused by the later Tier-2 networked
     * badge. Light + dark variants tuned for contrast against
     * `colorScheme.surface` in each scheme.
     */
    val supporterAccent: Color,
    /**
     * The red of the live mark: the burst behind a live author's avatar and
     * the LIVE label. Held outside the tonal palette because `colorScheme.error`
     * is a salmon in dark themes, which reads as a warning tint rather than as
     * "on air", and because a live mark is not an error. `Error50` in dark,
     * `Error40` in light: a shape in it reads at 3:1 or better on the surfaces
     * avatars sit on, and [onLiveAccent] text on it passes AA in both.
     */
    val liveAccent: Color,
    /** Text and icons drawn on [liveAccent]. */
    val onLiveAccent: Color,
    /**
     * [likeAccent] for controls drawn over video or a photo, on [videoOverlayScrim].
     * **Theme-invariant**, like [onVideoOverlay]: the light [likeAccent] is a dark tone
     * chosen for a light surface, and would sink into the scrim.
     */
    val likeAccentOnVideo: Color = LikeAccentDark,
    /** [repostAccent] for controls drawn over video or a photo. See [likeAccentOnVideo]. */
    val repostAccentOnVideo: Color = RepostAccentDark,
)

data class NubecitaDurations(
    val short1: Int = 50,
    val short2: Int = 100,
    val short3: Int = 150,
    val short4: Int = 200,
    val medium1: Int = 250,
    val medium2: Int = 300,
    val medium3: Int = 350,
    val medium4: Int = 400,
    val long1: Int = 450,
    val long2: Int = 500,
    val long3: Int = 550,
    val long4: Int = 600,
    val xLong1: Int = 700,
)

val LocalNubecitaTokens =
    staticCompositionLocalOf<NubecitaTokens> {
        error("NubecitaTokens not provided — wrap your UI with NubecitaTheme { ... }")
    }

val MaterialTheme.spacing: NubecitaSpacing
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.spacing

val MaterialTheme.sizing: NubecitaSizing
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.sizing

val MaterialTheme.elevation: NubecitaElevation
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.elevation

val MaterialTheme.semanticColors: NubecitaSemanticColors
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.semanticColors

val MaterialTheme.motion: NubecitaMotion
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.motion

val MaterialTheme.motionDurations: NubecitaDurations
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.motionDurations

val MaterialTheme.extendedShape: NubecitaExtendedShape
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.extendedShape

val MaterialTheme.extendedTypography: NubecitaExtendedTypography
    @Composable
    @ReadOnlyComposable
    get() = LocalNubecitaTokens.current.extendedTypography
