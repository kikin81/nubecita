package net.kikin.nubecita.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.max
import kotlin.math.min

/**
 * Contrast guarantees for the six [ColorScheme]s of every [ThemePalette].
 *
 * These assert the *property* — every reachable foreground/background pair meets
 * its WCAG 2.1 floor — rather than pinning hex literals. A hex-pinning test
 * records what the palette **is**, not whether it is **correct**: the previous
 * version of this file asserted `primary == Sky50` and passed happily for the
 * entire lifetime of a real accessibility defect, in which the light accents sat
 * at tonal stop 50 and four pairs fell under 4.5:1.
 *
 * Contract: `openspec/specs/design-system` — "Accent roles are fixed at the
 * Material 3 tonal mapping with a contrast floor".
 */
class ColorSchemeTest {
    // ---- WCAG 2.1 contrast ------------------------------------------------

    /**
     * Relative luminance comes from Compose's own [luminance], which applies the
     * color space EOTF rather than assuming a fixed gamma — the same definition
     * WCAG uses. Hand-rolling the sRGB transfer function here would risk
     * disagreeing with the values the platform actually renders.
     */
    private fun contrastRatio(
        a: Color,
        b: Color,
    ): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private data class Scheme(
        val name: String,
        val palette: ThemePalette,
        val scheme: ColorScheme,
    )

    private val allSchemes =
        ThemePalette.all.flatMap { (theme, palette) ->
            listOf(
                Scheme("$theme light", palette, nubecitaLightColorScheme(palette)),
                Scheme("$theme light-medium-contrast", palette, nubecitaLightMediumContrastColorScheme(palette)),
                Scheme("$theme light-high-contrast", palette, nubecitaLightHighContrastColorScheme(palette)),
                Scheme("$theme dark", palette, nubecitaDarkColorScheme(palette)),
                Scheme("$theme dark-medium-contrast", palette, nubecitaDarkMediumContrastColorScheme(palette)),
                Scheme("$theme dark-high-contrast", palette, nubecitaDarkHighContrastColorScheme(palette)),
            )
        }

    private data class Pairing(
        val label: String,
        val background: Color,
        val foreground: Color,
    )

    /**
     * Collects every violation across all schemes rather than failing on the
     * first, so one run reports the complete picture. A partial failure list
     * invites fixing one pair at a time and re-running.
     */
    private fun assertNoViolations(
        minimum: Double,
        pairsOf: (ColorScheme) -> List<Pairing>,
    ) {
        val violations =
            allSchemes.flatMap { (schemeName, _, scheme) ->
                pairsOf(scheme).mapNotNull { (label, background, foreground) ->
                    val ratio = contrastRatio(background, foreground)
                    if (ratio < minimum) {
                        "  %-36s %-38s %.2f:1  (needs %.1f:1)".format(schemeName, label, ratio, minimum)
                    } else {
                        null
                    }
                }
            }

        assertTrue(violations.isEmpty()) {
            buildString {
                append("${violations.size} pair(s) below the WCAG 2.1 %.1f:1 floor:\n".format(minimum))
                violations.forEach { appendLine(it) }
            }
        }
    }

    // ---- Requirement: every on/container pair meets AA ---------------------

    @Test
    fun everyOnContainerPairMeetsAa() {
        assertNoViolations(minimum = 4.5) { s ->
            listOf(
                Pairing("primary / onPrimary", s.primary, s.onPrimary),
                Pairing("primaryContainer / onPrimaryContainer", s.primaryContainer, s.onPrimaryContainer),
                Pairing("secondary / onSecondary", s.secondary, s.onSecondary),
                Pairing("secondaryContainer / onSecondaryContainer", s.secondaryContainer, s.onSecondaryContainer),
                Pairing("tertiary / onTertiary", s.tertiary, s.onTertiary),
                Pairing("tertiaryContainer / onTertiaryContainer", s.tertiaryContainer, s.onTertiaryContainer),
                Pairing("error / onError", s.error, s.onError),
                Pairing("errorContainer / onErrorContainer", s.errorContainer, s.onErrorContainer),
                Pairing("surface / onSurface", s.surface, s.onSurface),
                Pairing("surface / onSurfaceVariant", s.surface, s.onSurfaceVariant),
                Pairing("surfaceContainerLow / onSurface", s.surfaceContainerLow, s.onSurface),
                Pairing("surfaceContainer / onSurface", s.surfaceContainer, s.onSurface),
                Pairing("surfaceContainerHigh / onSurface", s.surfaceContainerHigh, s.onSurface),
                Pairing("surfaceContainerHighest / onSurface", s.surfaceContainerHighest, s.onSurface),
                Pairing("inverseSurface / inverseOnSurface", s.inverseSurface, s.inverseOnSurface),
                Pairing("inverseSurface / inversePrimary", s.inverseSurface, s.inversePrimary),
            )
        }
    }

    // ---- Requirement: accents are legible as foreground on the surface -----

    /**
     * Separate from the pairing test above because these are the pairs an audit
     * most easily omits: an accent used as body text or an icon on the screen
     * canvas, rather than as a fill behind its own `on*` role. Two of the four
     * defects that motivated this contract lived here.
     */
    @Test
    fun accentsAreLegibleAsForegroundOnSurface() {
        assertNoViolations(minimum = 4.5) { s ->
            listOf(
                Pairing("surface / primary", s.surface, s.primary),
                Pairing("surface / secondary", s.surface, s.secondary),
                Pairing("surface / tertiary", s.surface, s.tertiary),
            )
        }
    }

    // ---- Requirement: outline meets the non-text threshold -----------------

    @Test
    fun outlineMeetsNonTextThreshold() {
        assertNoViolations(minimum = 3.0) { s ->
            listOf(Pairing("surface / outline", s.surface, s.outline))
        }
    }

    // ---- Requirement: fixed accent roles are brand-derived -----------------

    /**
     * `lightColorScheme()` / `darkColorScheme()` default the twelve fixed accent
     * roles to `ColorLightTokens` / `ColorDarkTokens` — the stock Material
     * baseline palette. They were previously left unassigned, so
     * `colorScheme.primaryFixed` resolved to a baseline purple despite the
     * requirement that no Material default remain reachable.
     *
     * No Material 3 component reads a fixed role today, so nothing rendered
     * wrongly; this guards the latent trap.
     */
    @Test
    fun fixedAccentRolesAreBrandDerived() {
        val mismatches =
            allSchemes.flatMap { (schemeName, palette, s) ->
                val expected =
                    listOf(
                        "primaryFixed" to palette.primary.t90,
                        "primaryFixedDim" to palette.primary.t80,
                        "onPrimaryFixed" to palette.primary.t10,
                        "onPrimaryFixedVariant" to palette.primary.t30,
                        "secondaryFixed" to palette.secondary.t90,
                        "secondaryFixedDim" to palette.secondary.t80,
                        "onSecondaryFixed" to palette.secondary.t10,
                        "onSecondaryFixedVariant" to palette.secondary.t30,
                        "tertiaryFixed" to palette.tertiary.t90,
                        "tertiaryFixedDim" to palette.tertiary.t80,
                        "onTertiaryFixed" to palette.tertiary.t10,
                        "onTertiaryFixedVariant" to palette.tertiary.t30,
                    )

                val actual =
                    mapOf(
                        "primaryFixed" to s.primaryFixed,
                        "primaryFixedDim" to s.primaryFixedDim,
                        "onPrimaryFixed" to s.onPrimaryFixed,
                        "onPrimaryFixedVariant" to s.onPrimaryFixedVariant,
                        "secondaryFixed" to s.secondaryFixed,
                        "secondaryFixedDim" to s.secondaryFixedDim,
                        "onSecondaryFixed" to s.onSecondaryFixed,
                        "onSecondaryFixedVariant" to s.onSecondaryFixedVariant,
                        "tertiaryFixed" to s.tertiaryFixed,
                        "tertiaryFixedDim" to s.tertiaryFixedDim,
                        "onTertiaryFixed" to s.onTertiaryFixed,
                        "onTertiaryFixedVariant" to s.onTertiaryFixedVariant,
                    )
                expected.mapNotNull { (role, want) ->
                    if (actual.getValue(role) != want) "  $schemeName $role = ${actual.getValue(role)}, expected $want" else null
                }
            }

        assertTrue(mismatches.isEmpty()) {
            "Fixed accent role(s) not sourced from the theme's ramps:\n" + mismatches.joinToString("\n")
        }
    }

    // ---- Requirement: semantic accents survive the deeper dark surface -----

    /**
     * The dark surface moved from HCT tone 6 to tone 3. The semantic accents are
     * independent app constants rather than brand-ramp stops, so a deeper canvas
     * could in principle strand them — this pins that it does not.
     */
    @Test
    fun semanticAccentsMeetContrastOnDarkSurface() {
        val semantic = nubecitaSemanticColors(darkTheme = true)
        val pairs =
            listOf(
                "likeAccent" to semantic.likeAccent,
                "repostAccent" to semantic.repostAccent,
                "supporterAccent" to semantic.supporterAccent,
                "success" to semantic.success,
                "warning" to semantic.warning,
            )

        val violations =
            ThemePalette.all.flatMap { (theme, palette) ->
                val surface = nubecitaDarkColorScheme(palette).surface
                pairs.mapNotNull { (name, color) ->
                    val ratio = contrastRatio(surface, color)
                    if (ratio < 4.5) "  %-16s %.2f:1 on the %s dark surface (needs 4.5:1)".format(name, ratio, theme) else null
                }
            }

        assertTrue(violations.isEmpty()) {
            "Semantic accent(s) below AA on the deepened dark surface:\n" + violations.joinToString("\n")
        }
    }

    // ---- Requirement: like and repost are legible in light mode ------------

    /**
     * Both colors fill small text (the action counts), and the repost icon changes
     * only its color when active, so they need the text floor on every surface a
     * post is drawn on.
     */
    @Test
    fun likeAndRepostMeetContrastOnLightSurfaces() {
        val scheme = nubecitaLightColorScheme()
        val semantic = nubecitaSemanticColors(darkTheme = false)
        val surfaces =
            listOf(
                "surface" to scheme.surface,
                "surfaceContainerLow" to scheme.surfaceContainerLow,
                "surfaceContainer" to scheme.surfaceContainer,
                "surfaceContainerHigh" to scheme.surfaceContainerHigh,
            )
        val violations =
            listOf("likeAccent" to semantic.likeAccent, "repostAccent" to semantic.repostAccent).flatMap { (name, color) ->
                surfaces.mapNotNull { (surfaceName, surface) ->
                    val ratio = contrastRatio(surface, color)
                    if (ratio < 4.5) "  %-14s on %-22s %.2f:1 (needs 4.5:1)".format(name, surfaceName, ratio) else null
                }
            }

        assertTrue(violations.isEmpty()) {
            "Action accent(s) below AA in light mode:\n" + violations.joinToString("\n")
        }
    }

    /** The worst case over media is a white frame under the scrim. Counts are text, so 4.5:1. */
    @Test
    fun likeAndRepostMeetContrastOverVideoInBothThemes() {
        listOf(true, false).forEach { darkTheme ->
            val semantic = nubecitaSemanticColors(darkTheme)
            val scrimOnWhite = semantic.videoOverlayScrim.compositeOver(Color.White)
            listOf("like" to semantic.likeAccentOnVideo, "repost" to semantic.repostAccentOnVideo).forEach { (name, color) ->
                val ratio = contrastRatio(scrimOnWhite, color)
                assertTrue(ratio >= 4.5) { "$name over video, darkTheme=$darkTheme: %.2f:1 (needs 4.5:1)".format(ratio) }
            }
        }
    }

    // ---- Requirement: the live mark reads, and its label is legible ---------

    /**
     * The live mark is a filled shape (WCAG 1.4.11, 3:1 against what it sits on)
     * that also carries the LIVE label (1.4.3, 4.5:1 for the text on it). White
     * on the dark theme's red is 4.56:1, so this is the pair a palette tweak
     * would break first.
     */
    @Test
    fun liveAccentReadsOnAvatarSurfacesAndCarriesItsLabel() {
        val violations =
            ThemePalette.all
                .flatMap { (theme, palette) ->
                    listOf(
                        "$theme dark" to (nubecitaDarkColorScheme(palette) to nubecitaSemanticColors(darkTheme = true)),
                        "$theme light" to (nubecitaLightColorScheme(palette) to nubecitaSemanticColors(darkTheme = false)),
                    )
                }.flatMap { (theme, pair) ->
                    val (scheme, semantic) = pair
                    val label = contrastRatio(semantic.liveAccent, semantic.onLiveAccent)
                    val surfaces =
                        listOf(
                            "surface" to scheme.surface,
                            "surfaceContainer" to scheme.surfaceContainer,
                            "surfaceContainerLow" to scheme.surfaceContainerLow,
                        )
                    listOfNotNull(
                        if (label < 4.5) "  $theme label %.2f:1 (needs 4.5:1)".format(label) else null,
                    ) +
                        surfaces.mapNotNull { (name, surface) ->
                            val ratio = contrastRatio(surface, semantic.liveAccent)
                            if (ratio < 3.0) "  $theme liveAccent on $name %.2f:1 (needs 3:1)".format(ratio) else null
                        }
                }

        assertTrue(violations.isEmpty()) {
            "Live mark contrast below its floor:\n" + violations.joinToString("\n")
        }
    }

    /** The dark `error` role is a salmon; the live mark must not fall back to it. */
    @Test
    fun liveAccentIsNotTheErrorRole() {
        assertTrue(nubecitaSemanticColors(darkTheme = true).liveAccent != nubecitaDarkColorScheme().error)
        assertEquals(NubecitaPalette.Error50, nubecitaSemanticColors(darkTheme = true).liveAccent)
        assertEquals(NubecitaPalette.Error40, nubecitaSemanticColors(darkTheme = false).liveAccent)
    }

    // ---- Spec-pinned values ------------------------------------------------

    /**
     * The two values the spec names explicitly. Everything else is asserted as a
     * property; these are pinned because the requirement states the exact hex.
     */
    @Test
    fun lightPrimaryIsSkyTone40() {
        assertEquals(NubecitaPalette.Sky40, nubecitaLightColorScheme().primary)
    }

    @Test
    fun darkPrimaryIsSkyTone80() {
        assertEquals(NubecitaPalette.Sky80, nubecitaDarkColorScheme().primary)
    }
}
