package net.kikin.nubecita.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.lerp

/**
 * This dark scheme with every surface role moved up one step, for Full Space on Android XR.
 *
 * See-through glasses add light to the room, so black is transparent and the usual near-black
 * canvas leaves text on top of whatever is behind it. Through an XREAL Aura the darkest tone that
 * was easy to read is the dark scheme's `surfaceContainer`, and the darkest that looks solid is
 * its `surfaceContainerHighest`; here those are `surface` and `surfaceContainerHigh`. The whole
 * ladder moves together so that an inset never ends up more transparent than its panel.
 *
 * It uses the scheme's own roles, so it works for the brand, contrast and dynamic schemes alike.
 * `docs/design-system/surface-roles.md` records it as an exception.
 */
internal fun ColorScheme.raisedForSeeThroughDisplay(): ColorScheme =
    copy(
        background = surfaceContainer,
        surface = surfaceContainer,
        surfaceDim = surfaceContainer,
        surfaceContainerLowest = surfaceContainer,
        surfaceContainerLow = lerp(surfaceContainer, surfaceContainerHigh, 0.5f),
        surfaceContainer = surfaceContainerHigh,
        surfaceContainerHigh = surfaceContainerHighest,
        surfaceContainerHighest = surfaceBright,
    )
