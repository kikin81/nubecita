package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.semanticColors

/** The width of the ring a [LiveBadgeSize.Regular] badge draws around itself when it is given an outline colour. */
val LiveBadgeOutlineWidth: Dp = 2.5.dp

/** The same ring on a [LiveBadgeSize.Compact] badge. */
val LiveBadgeCompactOutlineWidth: Dp = 1.5.dp

private val LiveBadgeMinHeight = 20.dp

private val LiveBadgeCompactTextSize = 8.sp

private val LiveBadgeCompactVerticalPadding = 2.dp

/**
 * The most a [LiveBadgeSize.Compact] badge grows with the reader's font size.
 * It sits on a 40dp picture that does not grow at all: at 1.3 the pill is
 * about 14dp tall, and beyond that it would hide the face it labels and reach
 * the text beside it.
 */
internal const val LIVE_BADGE_COMPACT_MAX_FONT_SCALE: Float = 1.3f

/** How large a [LiveBadge] is drawn. */
enum class LiveBadgeSize {
    /** 11sp in a 20dp pill: the profile's large avatar and the live card's preview. */
    Regular,

    /**
     * 8sp in a 12dp pill, for a 40dp list avatar. The smallest size at which
     * the bold capitals stay open, and the largest at which "EN VIVO" stays
     * inside the live mark. It follows the reader's font size only up to
     * [LIVE_BADGE_COMPACT_MAX_FONT_SCALE].
     */
    Compact,
}

/**
 * The localized LIVE label: a small pill in the live colour, on the profile's
 * large avatar and the live card's preview ([LiveBadgeSize.Regular]) and on
 * every live list avatar ([LiveBadgeSize.Compact], placed by [NubecitaAvatar]).
 *
 * Silent to a screen reader. Wherever it is shown, the thing it labels already
 * says the account is live (the avatar's description), and reading "LIVE" again
 * would repeat it.
 *
 * @param outlineColor when specified, a ring of this colour around the pill
 *   ([LiveBadgeOutlineWidth], or [LiveBadgeCompactOutlineWidth] when compact),
 *   to part it from what it overlaps. Pass the colour of the surface underneath
 *   so the pill reads against the burst behind it.
 */
@Composable
fun LiveBadge(
    modifier: Modifier = Modifier,
    outlineColor: Color = Color.Unspecified,
    size: LiveBadgeSize = LiveBadgeSize.Regular,
) {
    when (size) {
        LiveBadgeSize.Regular -> RegularLiveBadge(outlineColor, modifier)
        LiveBadgeSize.Compact -> CompactLiveBadge(outlineColor, modifier)
    }
}

@Composable
private fun RegularLiveBadge(
    outlineColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .liveBadgeOutline(outlineColor, LiveBadgeOutlineWidth)
                .background(MaterialTheme.semanticColors.liveAccent, CircleShape)
                .heightIn(min = LiveBadgeMinHeight)
                .padding(horizontal = 9.dp)
                .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.live_badge),
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                ),
            color = MaterialTheme.semanticColors.onLiveAccent,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompactLiveBadge(
    outlineColor: Color,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val capped = remember(density.density, density.fontScale) { liveBadgeCompactDensity(density.density, density.fontScale) }
    val height = capped.liveBadgeCompactHeight()
    CompositionLocalProvider(LocalDensity provides capped) {
        Box(
            modifier =
                modifier
                    .liveBadgeOutline(outlineColor, LiveBadgeCompactOutlineWidth)
                    .background(MaterialTheme.semanticColors.liveAccent, CircleShape)
                    .height(height)
                    .padding(horizontal = 4.dp)
                    .clearAndSetSemantics { },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.live_badge),
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontSize = LiveBadgeCompactTextSize,
                        lineHeight = LiveBadgeCompactTextSize,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle =
                            LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.None,
                            ),
                    ),
                color = MaterialTheme.semanticColors.onLiveAccent,
                maxLines = 1,
            )
        }
    }
}

/** The density a compact badge lays its text out with: the screen's, its font scale held at [LIVE_BADGE_COMPACT_MAX_FONT_SCALE]. */
internal fun liveBadgeCompactDensity(
    density: Float,
    fontScale: Float,
): Density = Density(density, fontScale.coerceAtMost(LIVE_BADGE_COMPACT_MAX_FONT_SCALE))

/**
 * The compact pill's height: its text size plus 2dp above and below, 12dp at
 * the default font size and 14.4dp at the cap. It is set from the font size,
 * not left to the text, because once the font is scaled the text's line box
 * comes out taller than the line height asked for.
 */
internal fun Density.liveBadgeCompactHeight(): Dp = LiveBadgeCompactTextSize.toDp() + LiveBadgeCompactVerticalPadding * 2

private fun Modifier.liveBadgeOutline(
    color: Color,
    width: Dp,
): Modifier = if (color.isSpecified) background(color, CircleShape).padding(width) else this
