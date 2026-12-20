package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.semanticColors

/** The width of the ring [LiveBadge] draws around itself when it is given an outline colour. */
val LiveBadgeOutlineWidth: Dp = 2.5.dp

private val LiveBadgeMinHeight = 20.dp

/**
 * The localized LIVE label: a small pill in the live colour. It goes where
 * there is room for a word (the profile's large avatar, the live card's
 * preview), never on a list avatar, whose mark is [liveBurst] alone.
 *
 * Silent to a screen reader. Wherever it is shown, the thing it labels already
 * says the account is live (the avatar's description), and reading "LIVE" again
 * would repeat it.
 *
 * @param outlineColor when specified, a [LiveBadgeOutlineWidth] ring of this
 *   colour around the pill, to part it from what it overlaps. The profile passes
 *   the page colour so the pill reads against the burst behind it.
 */
@Composable
fun LiveBadge(
    modifier: Modifier = Modifier,
    outlineColor: Color = Color.Unspecified,
) {
    val outline =
        if (outlineColor.isSpecified) {
            Modifier.background(outlineColor, CircleShape).padding(LiveBadgeOutlineWidth)
        } else {
            Modifier
        }
    Box(
        modifier =
            modifier
                .then(outline)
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
