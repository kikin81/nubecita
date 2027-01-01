package net.kikin.nubecita.designsystem

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Limits on how large content may grow, as opposed to the gaps of [NubecitaSpacing].
 */
data class NubecitaSizing(
    /**
     * Widest a column of text may get, its own padding included.
     *
     * Body text then averages about 65 characters a line: inside the 45 to 75 that
     * typographers recommend and under the 80 of WCAG 1.4.8. Without it a thread ran to
     * about 86 characters on a 1280dp tablet and twice that on a desktop window.
     */
    val readableWidth: Dp = 600.dp,
)
