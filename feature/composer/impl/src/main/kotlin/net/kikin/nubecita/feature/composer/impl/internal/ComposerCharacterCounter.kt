package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.feature.composer.impl.ComposerViewModel
import net.kikin.nubecita.feature.composer.impl.R
import kotlin.math.max

/**
 * Circular character counter rendered as an M3 [CircularProgressIndicator]
 * with three tonal bands per the spec:
 *
 * - **0..239 graphemes** — progress fills in the M3 primary tone.
 * - **240..289 graphemes** — progress shifts to the tertiary/warn tone.
 * - **290..300+ graphemes** — progress shifts to the error tone, and
 *   when over-limit the inner numeric label switches to the
 *   "remaining characters" form (negative number) so the user sees
 *   exactly how much over they are.
 *
 * The numeric label inside the arc shows characters remaining (300
 * minus current count) when within the limit. When over 300 graphemes it
 * shows the negative offset (e.g. `-12`). When the text is within 300
 * graphemes but over the 3,000-byte limit ([isOverLimit] is true, no
 * grapheme overshoot) there is no meaningful negative number: the label
 * keeps the remaining grapheme count, the arc is full and the colour is
 * the error tone, and TalkBack says the text is too long
 * ([CounterAnnouncement.TextTooLong]).
 *
 * Compose-perf notes:
 * - Color is animated via [animateColorAsState] so band transitions
 *   don't pop discontinuously. The animation is cheap (one
 *   ColorAnimatable per band change, not per recomposition).
 * - The progress fraction is computed inline as a primitive Float;
 *   no [androidx.compose.runtime.derivedStateOf] is needed — the
 *   composable already only recomposes when [graphemeCount] changes
 *   (the parent reads it from `state.activePost.graphemeCount` which is a
 *   primitive Int field).
 * - Accessibility: the `clearAndSetSemantics { contentDescription = … }`
 *   block exposes the counter as a single TalkBack announcement
 *   ("12 characters remaining" / "Over the limit by 5") and DROPS the
 *   inner numeric Text from the semantic tree entirely. With a plain
 *   `semantics { … }` block the descendant Text would still
 *   contribute its own node and TalkBack would read the localized
 *   phrase plus the bare number ("12 characters remaining, 12") —
 *   reported in PR #115 review and tracked as `nubecita-5fs`.
 */
@Composable
internal fun ComposerCharacterCounter(
    graphemeCount: Int,
    isOverLimit: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val limit = ComposerViewModel.MAX_GRAPHEMES
    // Cap progress at 1.0 so the arc visually fills at the limit; the
    // overflow state is communicated via color + the negative numeric
    // label inside the arc, not by a > 1.0 progress fraction (which
    // CircularProgressIndicator would render as a double-loop).
    // Over the byte limit alone the arc is full too, so it never reads as having room.
    val progress = if (isOverLimit) 1f else (graphemeCount.toFloat() / limit.toFloat()).coerceAtMost(1f)

    val targetColor =
        when {
            isOverLimit -> MaterialTheme.colorScheme.error
            graphemeCount >= 290 -> MaterialTheme.colorScheme.error
            graphemeCount >= 240 -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        }
    val arcColor: Color by animateColorAsState(targetValue = targetColor, label = "composer-counter-color")

    Box(
        modifier =
            modifier
                .size(40.dp)
                .clearAndSetSemantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        // nubecita-allow-raw-progress: determinate — the grapheme-count arc
        // drives a `progress` fraction; the brand spinner is indeterminate only.
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(40.dp),
            color = arcColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Text(
            text = labelFor(graphemeCount, limit, isOverLimit),
            color = arcColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

internal fun labelFor(
    graphemeCount: Int,
    limit: Int,
    isOverLimit: Boolean,
): String =
    if (isOverLimit && graphemeCount > limit) {
        // Negative — "you're over the limit by N". Glance affords
        // immediate-fix understanding.
        "-${graphemeCount - limit}"
    } else {
        // Show remaining — same convention as Twitter / X, easier to
        // glance at than the running count when approaching the limit.
        max(0, limit - graphemeCount).toString()
    }

/** Which phrase TalkBack announces for the counter. */
internal enum class CounterAnnouncement {
    /** Within both limits: "N characters remaining". */
    Remaining,

    /** Over 300 graphemes: "Over the 300 character limit by N". */
    OverGraphemes,

    /** Within 300 graphemes but over the 3,000-byte limit: no number is meaningful. */
    TextTooLong,
}

/** Picks the [CounterAnnouncement] for the counter's current state. */
internal fun counterAnnouncement(
    graphemeCount: Int,
    limit: Int,
    isOverLimit: Boolean,
): CounterAnnouncement =
    when {
        !isOverLimit -> CounterAnnouncement.Remaining
        graphemeCount > limit -> CounterAnnouncement.OverGraphemes
        else -> CounterAnnouncement.TextTooLong
    }

/** What TalkBack says for a post's count: the counter's description, and an inactive post's own count. */
@Composable
@ReadOnlyComposable
internal fun counterContentDescription(
    graphemeCount: Int,
    isOverLimit: Boolean,
): String {
    val limit = ComposerViewModel.MAX_GRAPHEMES
    return when (counterAnnouncement(graphemeCount, limit, isOverLimit)) {
        CounterAnnouncement.OverGraphemes -> stringResource(R.string.composer_chars_over_limit, graphemeCount - limit)
        CounterAnnouncement.TextTooLong -> stringResource(R.string.composer_text_too_long)
        CounterAnnouncement.Remaining -> {
            val remaining = max(0, limit - graphemeCount)
            // `pluralStringResource` selects the right grammatical form per
            // locale's CLDR rules ("1 character remaining" vs "N characters
            // remaining"). The first int is the quantity used for selection;
            // the second is the formatted argument substituted into `%1$d`.
            pluralStringResource(R.plurals.composer_chars_remaining, remaining, remaining)
        }
    }
}
