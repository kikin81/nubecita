package net.kikin.nubecita.designsystem

import androidx.compose.ui.graphics.Color

/** The stops of one accent ramp (primary, secondary or tertiary) that the color schemes read. */
internal data class AccentRamp(
    val t10: Color,
    val t20: Color,
    val t30: Color,
    val t40: Color,
    val t70: Color,
    val t80: Color,
    val t90: Color,
    val t95: Color,
    val t98: Color,
    val t99: Color,
)

/** The stops of a neutral ramp that the surface and text roles read. */
internal data class NeutralRamp(
    val t1: Color,
    val t3: Color,
    val t6: Color,
    val t9: Color,
    val t10: Color,
    val t14: Color,
    val t19: Color,
    val t20: Color,
    val t26: Color,
    val t87: Color,
    val t90: Color,
    val t92: Color,
    val t94: Color,
    val t95: Color,
    val t96: Color,
    val t99: Color,
)

/** The stops of a neutral variant ramp that the outline and secondary text roles read. */
internal data class NeutralVariantRamp(
    val t30: Color,
    val t50: Color,
    val t60: Color,
    val t80: Color,
    val t90: Color,
)

/**
 * The five tonal ramps a color theme is made of.
 *
 * The role mapping (`nubecitaLightColorScheme()` and its five siblings) is the same for every
 * theme, so a theme is only its ramps: tones carry the contrast, hue and chroma carry the
 * character. Error, success, warning, like, repost and live colors are not part of a theme.
 *
 * Every ramp comes from HCT (hue, chroma) coordinates through
 * `@material/material-color-utilities`, like [NubecitaPalette]; the coordinates are written on
 * each palette as hue/chroma. `ColorSchemeTest` checks the contrast of every scheme of every
 * palette in [all], so a new palette belongs in that list.
 *
 * Contract: `openspec/specs/design-system`.
 */
internal data class ThemePalette(
    val primary: AccentRamp,
    val secondary: AccentRamp,
    val tertiary: AccentRamp,
    val neutral: NeutralRamp,
    val neutralVariant: NeutralVariantRamp,
) {
    companion object {
        /** The brand palette: the [NubecitaPalette] ramps. */
        val NubecitaBlue =
            ThemePalette(
                primary =
                    AccentRamp(
                        t10 = NubecitaPalette.Sky10,
                        t20 = NubecitaPalette.Sky20,
                        t30 = NubecitaPalette.Sky30,
                        t40 = NubecitaPalette.Sky40,
                        t70 = NubecitaPalette.Sky70,
                        t80 = NubecitaPalette.Sky80,
                        t90 = NubecitaPalette.Sky90,
                        t95 = NubecitaPalette.Sky95,
                        t98 = NubecitaPalette.Sky98,
                        t99 = NubecitaPalette.Sky99,
                    ),
                secondary =
                    AccentRamp(
                        t10 = NubecitaPalette.Lagoon10,
                        t20 = NubecitaPalette.Lagoon20,
                        t30 = NubecitaPalette.Lagoon30,
                        t40 = NubecitaPalette.Lagoon40,
                        t70 = NubecitaPalette.Lagoon70,
                        t80 = NubecitaPalette.Lagoon80,
                        t90 = NubecitaPalette.Lagoon90,
                        t95 = NubecitaPalette.Lagoon95,
                        t98 = NubecitaPalette.Lagoon98,
                        t99 = NubecitaPalette.Lagoon99,
                    ),
                tertiary =
                    AccentRamp(
                        t10 = NubecitaPalette.Orchid10,
                        t20 = NubecitaPalette.Orchid20,
                        t30 = NubecitaPalette.Orchid30,
                        t40 = NubecitaPalette.Orchid40,
                        t70 = NubecitaPalette.Orchid70,
                        t80 = NubecitaPalette.Orchid80,
                        t90 = NubecitaPalette.Orchid90,
                        t95 = NubecitaPalette.Orchid95,
                        t98 = NubecitaPalette.Orchid98,
                        t99 = NubecitaPalette.Orchid99,
                    ),
                neutral =
                    NeutralRamp(
                        t1 = NubecitaPalette.Neutral1,
                        t3 = NubecitaPalette.Neutral3,
                        t6 = NubecitaPalette.Neutral6,
                        t9 = NubecitaPalette.Neutral9,
                        t10 = NubecitaPalette.Neutral10,
                        t14 = NubecitaPalette.Neutral14,
                        t19 = NubecitaPalette.Neutral19,
                        t20 = NubecitaPalette.Neutral20,
                        t26 = NubecitaPalette.Neutral26,
                        t87 = NubecitaPalette.Neutral87,
                        t90 = NubecitaPalette.Neutral90,
                        t92 = NubecitaPalette.Neutral92,
                        t94 = NubecitaPalette.Neutral94,
                        t95 = NubecitaPalette.Neutral95,
                        t96 = NubecitaPalette.Neutral96,
                        t99 = NubecitaPalette.Neutral99,
                    ),
                neutralVariant =
                    NeutralVariantRamp(
                        t30 = NubecitaPalette.NeutralVariant30,
                        t50 = NubecitaPalette.NeutralVariant50,
                        t60 = NubecitaPalette.NeutralVariant60,
                        t80 = NubecitaPalette.NeutralVariant80,
                        t90 = NubecitaPalette.NeutralVariant90,
                    ),
            )

        /** A muted slate blue. Primary 250/18, secondary 225/16, tertiary 285/26, neutral 250/4, neutral variant 250/8. */
        val Storm =
            ThemePalette(
                primary =
                    AccentRamp(
                        t10 = Color(0xFF0B1D2D),
                        t20 = Color(0xFF213242),
                        t30 = Color(0xFF38485A),
                        t40 = Color(0xFF506072),
                        t70 = Color(0xFF9CADC1),
                        t80 = Color(0xFFB7C8DD),
                        t90 = Color(0xFFD3E4FA),
                        t95 = Color(0xFFE8F1FF),
                        t98 = Color(0xFFF7F9FF),
                        t99 = Color(0xFFFCFCFF),
                    ),
                secondary =
                    AccentRamp(
                        t10 = Color(0xFF071E26),
                        t20 = Color(0xFF1E333C),
                        t30 = Color(0xFF354A53),
                        t40 = Color(0xFF4C626B),
                        t70 = Color(0xFF98AFB9),
                        t80 = Color(0xFFB3CAD5),
                        t90 = Color(0xFFCFE6F1),
                        t95 = Color(0xFFDEF4FF),
                        t98 = Color(0xFFF3FAFF),
                        t99 = Color(0xFFFAFDFF),
                    ),
                tertiary =
                    AccentRamp(
                        t10 = Color(0xFF17183A),
                        t20 = Color(0xFF2C2D50),
                        t30 = Color(0xFF434368),
                        t40 = Color(0xFF5A5B81),
                        t70 = Color(0xFFA8A7D2),
                        t80 = Color(0xFFC3C3EE),
                        t90 = Color(0xFFE1DFFF),
                        t95 = Color(0xFFF2EFFF),
                        t98 = Color(0xFFFCF8FF),
                        t99 = Color(0xFFFFFBFF),
                    ),
                neutral =
                    NeutralRamp(
                        t1 = Color(0xFF030405),
                        t3 = Color(0xFF090B0E),
                        t6 = Color(0xFF121316),
                        t9 = Color(0xFF181A1C),
                        t10 = Color(0xFF1A1C1E),
                        t14 = Color(0xFF222426),
                        t19 = Color(0xFF2D2E31),
                        t20 = Color(0xFF2F3033),
                        t26 = Color(0xFF3C3E41),
                        t87 = Color(0xFFDADADD),
                        t90 = Color(0xFFE2E2E5),
                        t92 = Color(0xFFE8E8EB),
                        t94 = Color(0xFFEEEDF1),
                        t95 = Color(0xFFF1F0F4),
                        t96 = Color(0xFFF3F3F7),
                        t99 = Color(0xFFFCFCFF),
                    ),
                neutralVariant =
                    NeutralVariantRamp(
                        t30 = Color(0xFF42474E),
                        t50 = Color(0xFF72777F),
                        t60 = Color(0xFF8C9199),
                        t80 = Color(0xFFC2C7CF),
                        t90 = Color(0xFFDEE3EB),
                    ),
            )

        /** A warm gold. Primary 85/60, secondary 105/32, tertiary 205/34, neutral 85/5, neutral variant 85/10. */
        val Sunbeam =
            ThemePalette(
                primary =
                    AccentRamp(
                        t10 = Color(0xFF261900),
                        t20 = Color(0xFF402D00),
                        t30 = Color(0xFF5C4300),
                        t40 = Color(0xFF795900),
                        t70 = Color(0xFFDAA200),
                        t80 = Color(0xFFFCBC03),
                        t90 = Color(0xFFFFDEA0),
                        t95 = Color(0xFFFFEFD5),
                        t98 = Color(0xFFFFF8F2),
                        t99 = Color(0xFFFFFBFF),
                    ),
                secondary =
                    AccentRamp(
                        t10 = Color(0xFF1F1C00),
                        t20 = Color(0xFF363100),
                        t30 = Color(0xFF4E4807),
                        t40 = Color(0xFF66601F),
                        t70 = Color(0xFFB6AD64),
                        t80 = Color(0xFFD2C87C),
                        t90 = Color(0xFFEFE595),
                        t95 = Color(0xFFFDF3A2),
                        t98 = Color(0xFFFFF9E6),
                        t99 = Color(0xFFFFFCF3),
                    ),
                tertiary =
                    AccentRamp(
                        t10 = Color(0xFF002022),
                        t20 = Color(0xFF00363B),
                        t30 = Color(0xFF004F55),
                        t40 = Color(0xFF086970),
                        t70 = Color(0xFF6BB7BF),
                        t80 = Color(0xFF87D3DB),
                        t90 = Color(0xFFA3EFF7),
                        t95 = Color(0xFFC8FAFF),
                        t98 = Color(0xFFEAFDFF),
                        t99 = Color(0xFFF4FEFF),
                    ),
                neutral =
                    NeutralRamp(
                        t1 = Color(0xFF050301),
                        t3 = Color(0xFF0E0B05),
                        t6 = Color(0xFF16130D),
                        t9 = Color(0xFF1D1913),
                        t10 = Color(0xFF1F1B14),
                        t14 = Color(0xFF27231C),
                        t19 = Color(0xFF322E26),
                        t20 = Color(0xFF343028),
                        t26 = Color(0xFF423D35),
                        t87 = Color(0xFFE1D9CE),
                        t90 = Color(0xFFEAE1D6),
                        t92 = Color(0xFFF0E7DC),
                        t94 = Color(0xFFF6EDE1),
                        t95 = Color(0xFFF9EFE4),
                        t96 = Color(0xFFFCF2E7),
                        t99 = Color(0xFFFFFBFF),
                    ),
                neutralVariant =
                    NeutralVariantRamp(
                        t30 = Color(0xFF4F4635),
                        t50 = Color(0xFF817663),
                        t60 = Color(0xFF9B8F7B),
                        t80 = Color(0xFFD2C5AF),
                        t90 = Color(0xFFEFE1CA),
                    ),
            )

        /** An evening magenta. Primary 328/52, secondary 300/30, tertiary 70/44, neutral 328/5, neutral variant 325/9. */
        val Dusk =
            ThemePalette(
                primary =
                    AccentRamp(
                        t10 = Color(0xFF35003F),
                        t20 = Color(0xFF530E5F),
                        t30 = Color(0xFF6D2977),
                        t40 = Color(0xFF884291),
                        t70 = Color(0xFFDE8FE4),
                        t80 = Color(0xFFFAABFF),
                        t90 = Color(0xFFFFD6FD),
                        t95 = Color(0xFFFFEBFB),
                        t98 = Color(0xFFFFF7FA),
                        t99 = Color(0xFFFFFBFF),
                    ),
                secondary =
                    AccentRamp(
                        t10 = Color(0xFF20133D),
                        t20 = Color(0xFF352954),
                        t30 = Color(0xFF4C406C),
                        t40 = Color(0xFF655785),
                        t70 = Color(0xFFB3A3D6),
                        t80 = Color(0xFFCFBEF3),
                        t90 = Color(0xFFE9DDFF),
                        t95 = Color(0xFFF6EDFF),
                        t98 = Color(0xFFFEF7FF),
                        t99 = Color(0xFFFFFBFF),
                    ),
                tertiary =
                    AccentRamp(
                        t10 = Color(0xFF2B1700),
                        t20 = Color(0xFF472A00),
                        t30 = Color(0xFF653E00),
                        t40 = Color(0xFF865300),
                        t70 = Color(0xFFE29D44),
                        t80 = Color(0xFFFFB960),
                        t90 = Color(0xFFFFDDB8),
                        t95 = Color(0xFFFFEEDE),
                        t98 = Color(0xFFFFF8F4),
                        t99 = Color(0xFFFFFBFF),
                    ),
                neutral =
                    NeutralRamp(
                        t1 = Color(0xFF050305),
                        t3 = Color(0xFF0E0A0D),
                        t6 = Color(0xFF161216),
                        t9 = Color(0xFF1D181C),
                        t10 = Color(0xFF1F1A1E),
                        t14 = Color(0xFF272226),
                        t19 = Color(0xFF322D31),
                        t20 = Color(0xFF342F33),
                        t26 = Color(0xFF423C40),
                        t87 = Color(0xFFE1D7DD),
                        t90 = Color(0xFFEAE0E5),
                        t92 = Color(0xFFEFE5EB),
                        t94 = Color(0xFFF5EBF1),
                        t95 = Color(0xFFF8EEF4),
                        t96 = Color(0xFFFBF1F6),
                        t99 = Color(0xFFFFFBFF),
                    ),
                neutralVariant =
                    NeutralVariantRamp(
                        t30 = Color(0xFF4D444D),
                        t50 = Color(0xFF7F747E),
                        t60 = Color(0xFF998D98),
                        t80 = Color(0xFFD0C3CE),
                        t90 = Color(0xFFEDDEEA),
                    ),
            )

        val all: Map<String, ThemePalette> =
            mapOf(
                "nubecita blue" to NubecitaBlue,
                "storm" to Storm,
                "sunbeam" to Sunbeam,
                "dusk" to Dusk,
            )
    }
}
