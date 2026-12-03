package net.kikin.nubecita.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Lets a short clickable keep its whole touch target where that target overlaps the sibling
 * laid out below it, without changing the layout.
 *
 * Compose already gives every clickable smaller than the minimum touch target (48dp) a
 * target of that size, centred on it, without moving anything: taps that land within it but
 * on no other target go to the clickable, and the accessibility tree reports the extended
 * bounds. What it does not do is win an overlap. Where two siblings' bounds meet, the
 * accessibility tree gives the shared strip to the sibling drawn later, and a short row
 * followed by text a few dp below loses the bottom of its target to that text. A post's
 * author line is the case: 19–23dp tall, then 4dp of space and the body, so the tree
 * reported 38–40dp for a target Compose had sized at 48dp.
 *
 * Applied to the short clickable, this draws it after its siblings, which moves it ahead of
 * them in the accessibility tree's overlap rule, so its reported bounds are the whole
 * target. Nothing else changes:
 * - Layout: a z-index only reorders drawing. The clickable's size and position, and so every
 *   screenshot of the card, stay the same.
 * - Taps: a tap inside the clickable's own bounds already went to it. A tap in the extended
 *   strip still goes to whatever target is directly under the finger — a link in the text
 *   below claims it before a nearby target does — and only falls back to this clickable
 *   when nothing is there, as it did before.
 * - Drawing: the clickable and its siblings do not overlap, so the order is invisible; only
 *   a focus ring drawn outside the clickable can now sit over the gap below.
 * - Cost: one layout modifier that places its child with a z-index. No layer, no state, no
 *   work during scroll.
 *
 * Do not add vertical padding or a size modifier to widen the target instead: real bounds
 * in the strip would turn those near taps into direct ones and take them from the links.
 */
internal fun Modifier.keepsMinimumTouchTargetInOverlap(): Modifier = zIndex(OVERLAP_PRIORITY)

/** Any value above the siblings' default of 0 puts the clickable first. */
private const val OVERLAP_PRIORITY = 1f

/**
 * Gives the short clickables in [content] a touch target [TallerTargetMargin] taller than
 * Compose's 48dp minimum, for a target that is not given its full height by the card it
 * sits in. Pair with [keepsMinimumTouchTargetInOverlap]; layout is unchanged.
 *
 * The case is the author line again. Its 48dp target is centred on the line, so on a 19dp
 * line (any Latin display name) it reaches 14.5dp above the line, and the card has 14dp of
 * padding there. While the card is only partly on screen — a reply under a tall image in a
 * thread nearly always is — the accessibility tree clips the card's children to the card,
 * and the target is reported half a dp short. Moving the line, or changing the card's
 * padding, would move every post on every screen; a taller target only lends the clipped
 * edge its half dp back. 2dp covers a line down to 18dp tall.
 *
 * Only the minimum target size differs from the surrounding [ViewConfiguration]: the touch
 * slop and timeouts the gestures inside rely on are passed through.
 */
@Composable
internal fun ProvideTallerTouchTarget(content: @Composable () -> Unit) {
    val base = LocalViewConfiguration.current
    val taller = remember(base) { TallerTouchTargetConfiguration(base) }
    CompositionLocalProvider(LocalViewConfiguration provides taller, content = content)
}

private class TallerTouchTargetConfiguration(
    private val base: ViewConfiguration,
) : ViewConfiguration by base {
    override val minimumTouchTargetSize: DpSize
        get() = base.minimumTouchTargetSize.let { DpSize(it.width, it.height + TallerTargetMargin) }
}

private val TallerTargetMargin = 2.dp
