package net.kikin.nubecita.designsystem

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The brand tonal palette.
 *
 * The five ramps are generated from HCT (hue, chroma, tone) coordinates with
 * `@material/material-color-utilities`, so every stop is reproducible from a
 * recorded coordinate rather than hand-picked:
 *
 * | Ramp | Role | Hue | Chroma |
 * |---|---|---|---|
 * | Sky | primary | 255 | 72 |
 * | Lagoon | secondary | 215 | 40 |
 * | Orchid | tertiary | 318 | 45 |
 * | Neutral | surfaces | 255 | 5 |
 * | NeutralVariant | outlines | 250 | 9 |
 *
 * The values are committed as literals rather than derived at runtime: they never
 * change between launches, and generating them offline keeps the schemes plain
 * `lightColorScheme(...)` / `darkColorScheme(...)` calls with no extra dependency.
 *
 * Contract: `openspec/specs/design-system`.
 */
object NubecitaPalette {
    // Primary — HCT hue 255, chroma 72. Tone 40 is the light primary, tone 80 the dark one.
    val Sky0 = Color(0xFF000000)
    val Sky10 = Color(0xFF001C37)
    val Sky20 = Color(0xFF003259)
    val Sky30 = Color(0xFF00497F)
    val Sky40 = Color(0xFF0061A6)
    val Sky50 = Color(0xFF007ACF)
    val Sky60 = Color(0xFF0094FA)
    val Sky70 = Color(0xFF67AFFF)
    val Sky80 = Color(0xFFA0C9FF)
    val Sky90 = Color(0xFFD2E4FF)
    val Sky95 = Color(0xFFEAF1FF)
    val Sky98 = Color(0xFFF8F9FF)
    val Sky99 = Color(0xFFFDFCFF)
    val Sky100 = Color(0xFFFFFFFF)

    // Secondary — HCT hue 215, chroma 40. A cool cyan; replaced the warm Peach ramp,
    // which clashed with the blue primary and failed AA at tone 50.
    val Lagoon0 = Color(0xFF000000)
    val Lagoon10 = Color(0xFF001F25)
    val Lagoon20 = Color(0xFF00363F)
    val Lagoon30 = Color(0xFF004E5B)
    val Lagoon40 = Color(0xFF006878)
    val Lagoon50 = Color(0xFF098396)
    val Lagoon60 = Color(0xFF399DB1)
    val Lagoon70 = Color(0xFF59B8CD)
    val Lagoon80 = Color(0xFF76D4E9)
    val Lagoon90 = Color(0xFFA7EDFF)
    val Lagoon95 = Color(0xFFD6F6FF)
    val Lagoon98 = Color(0xFFF0FBFF)
    val Lagoon99 = Color(0xFFF8FDFF)
    val Lagoon100 = Color(0xFFFFFFFF)

    // Tertiary — HCT hue 318, chroma 45. Reserved for auxiliary, non-critical
    // surfaces (badges, mention chips): in dark mode it is the highest-chroma of
    // the three accent families, so it out-shouts primary if used for real UI.
    val Orchid0 = Color(0xFF000000)
    val Orchid10 = Color(0xFF310049)
    val Orchid20 = Color(0xFF481B60)
    val Orchid30 = Color(0xFF613379)
    val Orchid40 = Color(0xFF7A4B92)
    val Orchid50 = Color(0xFF9564AD)
    val Orchid60 = Color(0xFFB07DC9)
    val Orchid70 = Color(0xFFCC97E5)
    val Orchid80 = Color(0xFFE8B3FF)
    val Orchid90 = Color(0xFFF6D9FF)
    val Orchid95 = Color(0xFFFDEBFF)
    val Orchid98 = Color(0xFFFFF7FC)
    val Orchid99 = Color(0xFFFFFBFF)
    val Orchid100 = Color(0xFFFFFFFF)

    // Neutral — HCT hue 255, chroma 5. Tinted toward the primary hue so the
    // greys read as chosen rather than inherited.
    val Neutral0 = Color(0xFF000000)
    val Neutral1 = Color(0xFF030406)
    val Neutral3 = Color(0xFF090B0E)
    val Neutral6 = Color(0xFF111317)
    val Neutral9 = Color(0xFF171A1D)
    val Neutral10 = Color(0xFF191C1F)
    val Neutral14 = Color(0xFF222427)
    val Neutral19 = Color(0xFF2C2E32)
    val Neutral20 = Color(0xFF2E3034)
    val Neutral26 = Color(0xFF3C3E42)
    val Neutral30 = Color(0xFF45474B)
    val Neutral40 = Color(0xFF5D5E63)
    val Neutral50 = Color(0xFF75777B)
    val Neutral60 = Color(0xFF8F9095)
    val Neutral70 = Color(0xFFAAABB0)
    val Neutral80 = Color(0xFFC5C6CB)
    val Neutral87 = Color(0xFFD9DADF)
    val Neutral90 = Color(0xFFE2E2E7)
    val Neutral92 = Color(0xFFE7E8ED)
    val Neutral94 = Color(0xFFEDEDF2)
    val Neutral95 = Color(0xFFF0F0F5)
    val Neutral96 = Color(0xFFF3F3F8)
    val Neutral98 = Color(0xFFF9F9FE)
    val Neutral99 = Color(0xFFFDFCFF)
    val Neutral100 = Color(0xFFFFFFFF)

    // Neutral variant — HCT hue 250, chroma 9. Outlines and dividers.
    val NeutralVariant30 = Color(0xFF41474F)
    val NeutralVariant50 = Color(0xFF727880)
    val NeutralVariant60 = Color(0xFF8B919A)
    val NeutralVariant80 = Color(0xFFC1C7D0)
    val NeutralVariant90 = Color(0xFFDDE3EC)

    // Error family. Deliberately NOT generated from the brand hues — these are the
    // Material 3 static error colors. Error semantics must stay recognisable across
    // themes, and harmonising them toward the brand hue would weaken the signal.
    val Error10 = Color(0xFF410002)
    val Error20 = Color(0xFF690005)
    val Error30 = Color(0xFF93000A)
    val Error40 = Color(0xFFBA1A1A)
    val Error50 = Color(0xFFDC362E)
    val Error80 = Color(0xFFFFB4AB)
    val Error90 = Color(0xFFFFDAD6)

    val Success40 = Color(0xFF006D3F)
    val Success50 = Color(0xFF1F8B5C)
    val Success80 = Color(0xFF7BD8A9)
    val Success90 = Color(0xFFB7F2D0)

    val Warning40 = Color(0xFF8A5300)
    val Warning80 = Color(0xFFFFCC80)

    /**
     * The brand identity blue — the launcher icon, the system splash background,
     * the in-app splash placeholder, and the logomark's stroke accents.
     *
     * Deliberately a fixed constant and NOT a tonal-ramp stop. It held the same
     * value as [Sky50] before the palette was regenerated, but only by
     * coincidence: tone 50 of the Sky ramp is now a different blue, while the
     * identity blue must stay put so the home-screen icon, the Play listing, and
     * the splash→app handoff do not shift.
     *
     * Its resource twin is `app/src/main/res/values/colors.xml` → `brand_sky_blue`,
     * used by `windowSplashScreenBackground` and `ic_launcher_background`. Keep the
     * two in step.
     *
     * Same rationale as [VerifiedBlue]: a constant platform signal, not theme chrome.
     */
    val LauncherBlue = Color(0xFF0A7AFF)

    /**
     * Fixed verified-blue for account-verification badges. Deliberately a constant
     * platform signal — NOT tied to the theme accent and NOT light/dark-adaptive —
     * so a verified check reads consistently everywhere, like a brand mark. Bright
     * enough for adequate contrast on both surface tones.
     */
    val VerifiedBlue = Color(0xFF208BFE)
}

/**
 * The M3 `surface*` tokens in these color schemes are assigned to depth
 * roles — pick the role first, then the token follows from the table.
 * Full contract: `docs/design-system/surface-roles.md`.
 *
 * Role → token at a glance:
 *
 * - **Screen canvas** → `surface` (Scaffold/modal root)
 * - **Item card** → `surfaceContainer` (post card, settings section, convo row)
 * - **Recessed inset** → `surfaceContainerLow` (anything nested inside an item card)
 * - **Raised affordance** → `surfaceContainerHigh` (message bubble, day chip)
 * - **Strong fill** → `surfaceContainerHighest` (thumbnails, shimmer, placeholders)
 *
 * `surfaceDim`, `surfaceBright`, and `surfaceContainerLowest` are reserved
 * and should not be used outside design-system internals — code review
 * enforces (per the nubecita-zw4k decision; a custom lint rule was
 * considered and deferred indefinitely).
 *
 * `background` is set equal to `surface` and treated as a synonym; new code
 * should reference `colorScheme.surface` rather than `colorScheme.background`
 * outside design-system internals. Code review enforces this convention.
 *
 * **Accent adjacency.** Two accent affordances rendered next to each other MUST
 * take their fills from different tiers — exactly one filled role (`primary` /
 * `secondary` / `tertiary`) and exactly one container role. M3 puts all three
 * families on the same tonal stop per tier, so any same-tier pairing differs only
 * in hue and measures ~1:1.
 */
internal fun nubecitaLightColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    lightColorScheme(
        primary = palette.primary.t40,
        onPrimary = NubecitaPalette.Neutral100,
        primaryContainer = palette.primary.t90,
        onPrimaryContainer = palette.primary.t10,
        secondary = palette.secondary.t40,
        onSecondary = NubecitaPalette.Neutral100,
        secondaryContainer = palette.secondary.t90,
        onSecondaryContainer = palette.secondary.t10,
        tertiary = palette.tertiary.t40,
        onTertiary = NubecitaPalette.Neutral100,
        tertiaryContainer = palette.tertiary.t90,
        onTertiaryContainer = palette.tertiary.t10,
        error = NubecitaPalette.Error40,
        onError = NubecitaPalette.Neutral100,
        errorContainer = NubecitaPalette.Error90,
        onErrorContainer = NubecitaPalette.Error10,
        background = palette.neutral.t99,
        onBackground = palette.neutral.t10,
        surface = palette.neutral.t99,
        onSurface = palette.neutral.t10,
        surfaceVariant = palette.neutralVariant.t90,
        onSurfaceVariant = palette.neutralVariant.t30,
        outline = palette.neutralVariant.t50,
        outlineVariant = palette.neutralVariant.t80,
        scrim = NubecitaPalette.Neutral0.copy(alpha = 0.5f),
        inverseSurface = palette.neutral.t20,
        inverseOnSurface = palette.neutral.t95,
        inversePrimary = palette.primary.t80,
        surfaceDim = palette.neutral.t87,
        surfaceBright = palette.neutral.t99,
        surfaceContainerLowest = NubecitaPalette.Neutral100,
        surfaceContainerLow = palette.neutral.t96,
        surfaceContainer = palette.neutral.t94,
        surfaceContainerHigh = palette.neutral.t92,
        surfaceContainerHighest = palette.neutral.t90,
        // Fixed accent roles hold the same value in light and dark. Assigned
        // explicitly because lightColorScheme()/darkColorScheme() default them to
        // ColorLightTokens/ColorDarkTokens — the stock Material baseline palette —
        // which would leave a Material default reachable through colorScheme.
        primaryFixed = palette.primary.t90,
        primaryFixedDim = palette.primary.t80,
        onPrimaryFixed = palette.primary.t10,
        onPrimaryFixedVariant = palette.primary.t30,
        secondaryFixed = palette.secondary.t90,
        secondaryFixedDim = palette.secondary.t80,
        onSecondaryFixed = palette.secondary.t10,
        onSecondaryFixedVariant = palette.secondary.t30,
        tertiaryFixed = palette.tertiary.t90,
        tertiaryFixedDim = palette.tertiary.t80,
        onTertiaryFixed = palette.tertiary.t10,
        onTertiaryFixedVariant = palette.tertiary.t30,
    )

/**
 * The dark scheme places `surface` at HCT tone 3 — below Material 3's canonical
 * tone 6 — for OLED power draw, with the container steps widened (1 / 3 / 6 / 9 /
 * 14 / 19 / 26) so each depth tier stays separable near black.
 *
 * This is a deliberate departure, NOT a spec-compliance fix: the palette this
 * replaced already sat at tone 5.9, i.e. it was already canonical. Do not
 * "correct" it back to tone 6.
 */
internal fun nubecitaDarkColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    darkColorScheme(
        primary = palette.primary.t80,
        onPrimary = palette.primary.t20,
        primaryContainer = palette.primary.t30,
        onPrimaryContainer = palette.primary.t90,
        secondary = palette.secondary.t80,
        onSecondary = palette.secondary.t20,
        secondaryContainer = palette.secondary.t30,
        onSecondaryContainer = palette.secondary.t90,
        tertiary = palette.tertiary.t80,
        onTertiary = palette.tertiary.t20,
        tertiaryContainer = palette.tertiary.t30,
        onTertiaryContainer = palette.tertiary.t90,
        error = NubecitaPalette.Error80,
        onError = NubecitaPalette.Error20,
        errorContainer = NubecitaPalette.Error30,
        onErrorContainer = NubecitaPalette.Error90,
        background = palette.neutral.t3,
        onBackground = palette.neutral.t90,
        surface = palette.neutral.t3,
        onSurface = palette.neutral.t90,
        surfaceVariant = palette.neutralVariant.t30,
        onSurfaceVariant = palette.neutralVariant.t80,
        outline = palette.neutralVariant.t60,
        outlineVariant = palette.neutralVariant.t30,
        scrim = NubecitaPalette.Neutral0.copy(alpha = 0.6f),
        inverseSurface = palette.neutral.t90,
        inverseOnSurface = palette.neutral.t20,
        inversePrimary = palette.primary.t40,
        surfaceDim = palette.neutral.t3,
        surfaceBright = palette.neutral.t26,
        surfaceContainerLowest = palette.neutral.t1,
        surfaceContainerLow = palette.neutral.t6,
        surfaceContainer = palette.neutral.t9,
        surfaceContainerHigh = palette.neutral.t14,
        surfaceContainerHighest = palette.neutral.t19,
        // Same values as the light scheme — fixed roles do not flip with theme.
        primaryFixed = palette.primary.t90,
        primaryFixedDim = palette.primary.t80,
        onPrimaryFixed = palette.primary.t10,
        onPrimaryFixedVariant = palette.primary.t30,
        secondaryFixed = palette.secondary.t90,
        secondaryFixedDim = palette.secondary.t80,
        onSecondaryFixed = palette.secondary.t10,
        onSecondaryFixedVariant = palette.secondary.t30,
        tertiaryFixed = palette.tertiary.t90,
        tertiaryFixedDim = palette.tertiary.t80,
        onTertiaryFixed = palette.tertiary.t10,
        onTertiaryFixedVariant = palette.tertiary.t30,
    )

// Contrast variants derive mechanically from the theme's tonal ramps. Light
// variants push primary/secondary/tertiary to lower (darker) tones; dark variants
// push them to higher (lighter) tones. Every color MUST come from the
// ThemePalette or NubecitaPalette — no ad-hoc hex literals — per the design-system spec.

internal fun nubecitaLightMediumContrastColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    nubecitaLightColorScheme(palette).copy(
        primary = palette.primary.t30,
        onPrimary = NubecitaPalette.Neutral100,
        primaryContainer = palette.primary.t40,
        onPrimaryContainer = NubecitaPalette.Neutral100,
        secondary = palette.secondary.t30,
        onSecondary = palette.secondary.t98,
        secondaryContainer = palette.secondary.t40,
        onSecondaryContainer = palette.secondary.t98,
        tertiary = palette.tertiary.t30,
        onTertiary = palette.tertiary.t95,
        tertiaryContainer = palette.tertiary.t40,
        onTertiaryContainer = palette.tertiary.t95,
        outline = palette.neutralVariant.t30,
    )

internal fun nubecitaLightHighContrastColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    nubecitaLightColorScheme(palette).copy(
        primary = palette.primary.t20,
        onPrimary = NubecitaPalette.Neutral100,
        primaryContainer = palette.primary.t30,
        onPrimaryContainer = NubecitaPalette.Neutral100,
        secondary = palette.secondary.t20,
        onSecondary = palette.secondary.t98,
        secondaryContainer = palette.secondary.t30,
        onSecondaryContainer = palette.secondary.t98,
        tertiary = palette.tertiary.t20,
        onTertiary = palette.tertiary.t95,
        tertiaryContainer = palette.tertiary.t30,
        onTertiaryContainer = palette.tertiary.t95,
        outline = palette.neutral.t20,
    )

internal fun nubecitaDarkMediumContrastColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    nubecitaDarkColorScheme(palette).copy(
        primary = palette.primary.t90,
        onPrimary = palette.primary.t10,
        primaryContainer = palette.primary.t40,
        onPrimaryContainer = palette.primary.t99,
        secondary = palette.secondary.t90,
        onSecondary = palette.secondary.t10,
        secondaryContainer = palette.secondary.t40,
        onSecondaryContainer = palette.secondary.t98,
        tertiary = palette.tertiary.t90,
        onTertiary = palette.tertiary.t10,
        tertiaryContainer = palette.tertiary.t40,
        onTertiaryContainer = palette.tertiary.t95,
        outline = palette.neutralVariant.t80,
    )

internal fun nubecitaDarkHighContrastColorScheme(palette: ThemePalette = ThemePalette.NubecitaBlue) =
    nubecitaDarkColorScheme(palette).copy(
        primary = palette.primary.t95,
        onPrimary = palette.primary.t10,
        primaryContainer = palette.primary.t80,
        onPrimaryContainer = palette.primary.t10,
        secondary = palette.secondary.t95,
        onSecondary = palette.secondary.t10,
        secondaryContainer = palette.secondary.t80,
        onSecondaryContainer = palette.secondary.t10,
        tertiary = palette.tertiary.t95,
        onTertiary = palette.tertiary.t10,
        tertiaryContainer = palette.tertiary.t70,
        onTertiaryContainer = palette.tertiary.t10,
        outline = palette.neutralVariant.t90,
    )
