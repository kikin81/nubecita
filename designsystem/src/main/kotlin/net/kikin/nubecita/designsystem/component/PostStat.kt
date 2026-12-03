package net.kikin.nubecita.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.semanticColors
import net.kikin.nubecita.designsystem.spatial.LocalSpatialMinimumTargetSize

/**
 * One interactive icon + count cell in a [PostCard]'s action row.
 *
 * `active` flips the icon and count to [activeColor] (typically
 * `MaterialTheme.colorScheme.secondary` for like, `tertiary` for repost).
 * Inactive uses `onSurfaceVariant`. The cell is an icon + count pill clipped
 * to a circle so the ripple matches the icon's affordance. Given less width
 * than it needs, the pill shows its icon only (see [PostStatPillMeasurePolicy]).
 *
 * Pass `count = null` for cells that don't show a number (e.g. the
 * share button). Non-null counts are rendered through
 * [AnimatedCompactCount] which formats locale-aware short scale
 * ("1.2K") and applies the digit-roll animation when
 * [animateUserDelta] is true.
 *
 * `toggleable` selects the a11y semantics:
 * - `false` (default) — one-shot action (reply, share). Uses
 *   `Modifier.clickable(role = Role.Button, onClickLabel = accessibilityLabel)`.
 *   TalkBack announces "Double-tap to <label>".
 * - `true` — on/off toggle (like, repost). Uses
 *   `Modifier.toggleable(value = active, role = Role.Switch)` and sets the
 *   Icon's `contentDescription = accessibilityLabel`. TalkBack announces
 *   "<label>, switch, <on|off>, double tap to toggle" so the user gets BOTH
 *   the action and the current state — the implicit-state-via-action-verb
 *   pattern (e.g. "Unlike") was insufficient because it omitted on/off.
 *
 * Optional [onLongClick] adds a long-press gesture (e.g. share → copy
 * permalink). Only honored on non-toggleable cells; passing it
 * alongside `toggleable = true` is ignored so we don't fight a
 * `Role.Switch`'s own long-press semantics. `combinedClickable` fires
 * the system's long-press haptic automatically — no manual
 * `LocalHapticFeedback` plumbing needed. Pair with [onLongClickLabel]
 * so TalkBack announces what long-press will do (e.g. "Copy link")
 * instead of a generic "press and hold."
 *
 * [enabled] `false` renders a non-interactive, dimmed cell (M3 0.38 disabled
 * alpha) carrying [accessibilityLabel] as a `disabled()` semantics node — used
 * for the reply CTA on a threadgated post where the appview reports the viewer
 * cannot reply. The [onClick] / [onLongClick] gestures are dropped, so a tap
 * can't reach a host callback that would open a doomed composer.
 *
 * Hit area vs. drawn pill: the gesture lives on an outer box and the ripple on the
 * inner pill, sharing one interaction source. Off XR the box hugs the pill, so
 * nothing changes. On Android XR, [LocalSpatialMinimumTargetSize] grows the box
 * to 56dp tall so a raycast pinch lands easily, while the hover / press highlight
 * still draws on the same pill as on a phone.
 */
@Composable
internal fun PostStat(
    name: NubecitaIconName,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    count: Long? = null,
    filled: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    active: Boolean = false,
    toggleable: Boolean = false,
    enabled: Boolean = true,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    iconAnimation: PostStatIconAnimation = PostStatIconAnimation.None,
    animateUserDelta: Boolean = false,
) {
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    // Cross-fade the tint on every cell so the active → inactive flip
    // doesn't snap. tween is short (200ms) so the gesture still feels
    // immediate. A disabled cell is dimmed to the M3 0.38 disabled alpha.
    val tint by animateColorAsState(
        targetValue =
            when {
                !enabled -> inactiveColor.copy(alpha = DISABLED_ALPHA)
                active -> activeColor
                else -> inactiveColor
            },
        animationSpec = tween(durationMillis = TINT_ANIM_MS),
        label = "PostStat-tint",
    )
    val popScale = remember { Animatable(1f) }
    val rotation = remember { Animatable(0f) }
    // `LaunchedEffect(active)` would fire on the *first* composition too,
    // which scrolls a fully-baked feed into view by popping every liked
    // post. Suppress the initial run; let real toggles drive the motion.
    val firstFrame = remember { mutableStateOf(true) }
    LaunchedEffect(active, iconAnimation) {
        if (firstFrame.value) {
            firstFrame.value = false
            return@LaunchedEffect
        }
        when (iconAnimation) {
            PostStatIconAnimation.None -> Unit
            PostStatIconAnimation.Pop -> {
                popScale.animateTo(
                    targetValue = POP_SCALE_PEAK,
                    animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow),
                )
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessLow),
                )
            }
            PostStatIconAnimation.Spin -> {
                // Twitter / Bluesky-web pattern: spin only on activate. On
                // undo we snap the rotation back to 0 so a rapid undo
                // mid-spin doesn't leave the icon stuck at some
                // intermediate angle (the previous LaunchedEffect's
                // cancellation drops the in-flight animateTo without
                // resetting the underlying Animatable value).
                if (active) {
                    rotation.snapTo(0f)
                    rotation.animateTo(
                        targetValue = 360f,
                        animationSpec = tween(durationMillis = SPIN_DURATION_MS),
                    )
                } else {
                    rotation.snapTo(0f)
                }
            }
        }
    }
    // One source for the outer gesture box and the inner pill's ripple: hover,
    // focus and press on the (possibly taller) box all draw on the pill.
    val interactionSource = remember { MutableInteractionSource() }
    val interactionModifier =
        when {
            // Disabled: no gesture at all. clearAndSetSemantics substitutes the
            // whole subtree's semantics with exactly the label + disabled flag,
            // so TalkBack announces "<label>, disabled" and does NOT leak the
            // raw count ("12") that the descendant Text would otherwise add.
            !enabled ->
                Modifier.clearAndSetSemantics {
                    contentDescription = accessibilityLabel
                    disabled()
                }
            toggleable ->
                Modifier.toggleable(
                    value = active,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Switch,
                    onValueChange = { onClick() },
                )
            onLongClick != null ->
                Modifier.combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = accessibilityLabel,
                    onLongClickLabel = onLongClickLabel,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            else ->
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = accessibilityLabel,
                    onClick = onClick,
                )
        }
    val minTargetHeight = LocalSpatialMinimumTargetSize.current
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .then(if (minTargetHeight.isSpecified) Modifier.heightIn(min = minTargetHeight) else Modifier)
                .then(interactionModifier),
    ) {
        PostStatPill(
            name = name,
            accessibilityLabel = accessibilityLabel,
            count = count,
            filled = filled,
            toggleable = toggleable,
            tint = tint,
            animateUserDelta = animateUserDelta,
            interactionSource = interactionSource,
            iconScale = { popScale.value },
            iconRotation = { rotation.value },
        )
    }
}

@Composable
private fun PostStatPill(
    name: NubecitaIconName,
    accessibilityLabel: String,
    count: Long?,
    filled: Boolean,
    toggleable: Boolean,
    tint: Color,
    animateUserDelta: Boolean,
    interactionSource: MutableInteractionSource,
    iconScale: () -> Float,
    iconRotation: () -> Float,
) {
    // Laid out by [PostStatPillMeasurePolicy]: an icon then the count, like a
    // padded Row, except that a cell squeezed below its natural width drops
    // the count and then its side padding instead of clipping the icon.
    Layout(
        content = {
            // For toggleable cells, the Icon carries the contentDescription so
            // TalkBack has a noun to attach to the "switch, on/off" announcement.
            // For non-toggleable cells, the action verb comes via clickable's
            // onClickLabel above and the Icon stays decorative — avoids double-
            // announcement.
            NubecitaIcon(
                name = name,
                contentDescription = if (toggleable) accessibilityLabel else null,
                filled = filled,
                tint = tint,
                opticalSize = STAT_ICON_SIZE,
                modifier =
                    Modifier.graphicsLayer {
                        val scale = iconScale()
                        scaleX = scale
                        scaleY = scale
                        rotationZ = iconRotation()
                    },
            )
            if (count != null) {
                AnimatedCompactCount(
                    count = count,
                    animateUserDelta = animateUserDelta,
                    color = tint,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
        modifier =
            Modifier
                .clip(CircleShape)
                .indication(interactionSource, ripple())
                .indication(interactionSource, FocusRingIndication(CircleShape, MaterialTheme.colorScheme.secondary)),
        measurePolicy = PostStatPillMeasurePolicy,
    )
}

/**
 * The pill's layout: `[pad] icon [gap] count [pad]`, vertically centred, as the
 * `Row(spacedBy(PILL_GAP), CenterVertically)` + `padding(PILL_PADDING_*)` it
 * replaces. When the full pill fits the width it is given, every child lands on
 * exactly the pixel that Row put it on, so the action row looks the same at
 * phone widths. When it does not (a post card in a ~250dp pane):
 *
 * 1. the count is left unplaced, so the cell shows its icon only;
 * 2. if even `[pad] icon [pad]` does not fit, the side padding shrinks and the
 *    icon stays centred in what is left.
 *
 * The pill keeps the count's height in both cases, so a row whose counts give
 * way does not change height. Measuring is the same work as the Row (one
 * measure per child, no intrinsics, no subcomposition).
 */
private object PostStatPillMeasurePolicy : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val padH = PILL_PADDING_HORIZONTAL.roundToPx()
        val padV = PILL_PADDING_VERTICAL.roundToPx()
        val gap = PILL_GAP.roundToPx()
        val innerMaxHeight =
            if (constraints.hasBoundedHeight) (constraints.maxHeight - 2 * padV).coerceAtLeast(0) else Constraints.Infinity
        val childConstraints = Constraints(maxHeight = innerMaxHeight)
        val icon = measurables[0].measure(childConstraints)
        val count = measurables.getOrNull(1)?.measure(childConstraints)
        val fullWidth = 2 * padH + icon.width + if (count != null) gap + count.width else 0
        val showCount = count != null && fullWidth <= constraints.maxWidth
        val contentWidth = if (showCount && count != null) icon.width + gap + count.width else icon.width
        val width = (2 * padH + contentWidth).coerceIn(constraints.minWidth, constraints.maxWidth)
        val innerHeight = maxOf(icon.height, count?.height ?: 0)
        val height = (innerHeight + 2 * padV).coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(width, height) {
            val iconX = if (showCount) padH else (width - icon.width) / 2
            icon.placeRelative(iconX, padV + Alignment.CenterVertically.align(icon.height, innerHeight))
            if (showCount && count != null) {
                count.placeRelative(
                    x = padH + icon.width + gap,
                    y = padV + Alignment.CenterVertically.align(count.height, innerHeight),
                )
            }
        }
    }
}

/**
 * Natural width of a cell with no count (`[pad] icon [pad]`), in pixels: the
 * least space the action row keeps back for each cell it has not measured yet.
 * Computed the way [PostStatPillMeasurePolicy] adds it up, so it never exceeds
 * a real cell's width by a rounding pixel.
 */
internal fun Density.postStatIconOnlyWidthPx(): Int = STAT_ICON_SIZE.roundToPx() + 2 * PILL_PADDING_HORIZONTAL.roundToPx()

private val STAT_ICON_SIZE = 18.dp
private val PILL_PADDING_HORIZONTAL = 6.dp
private val PILL_PADDING_VERTICAL = 4.dp
private val PILL_GAP = 6.dp

/** Tint cross-fade duration in ms. */
private const val TINT_ANIM_MS = 200

/** M3 disabled-content alpha applied to a non-interactive [PostStat] cell. */
private const val DISABLED_ALPHA = 0.38f

/** Peak scale during the heart-pop overshoot. 1.18 ≈ +18%. */
private const val POP_SCALE_PEAK = 1.18f

/** Total spin time for the repost activate gesture. */
private const val SPIN_DURATION_MS = 500

/**
 * Per-cell icon motion. Reply / share are static. Like uses [Pop] on
 * both activate and undo. Repost uses [Spin] on activate only — undo
 * relies on the tint cross-fade alone (matches Twitter / Bluesky web).
 */
internal enum class PostStatIconAnimation {
    None,
    Pop,
    Spin,
}

@Preview(name = "PostStat — inactive", showBackground = true)
@Composable
private fun PostStatInactivePreview() {
    NubecitaTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            PostStat(name = NubecitaIconName.ChatBubble, count = 12L, accessibilityLabel = "Reply")
            PostStat(name = NubecitaIconName.Repeat, count = 4L, accessibilityLabel = "Repost")
            PostStat(name = NubecitaIconName.Favorite, count = 86L, accessibilityLabel = "Like")
            PostStat(name = NubecitaIconName.IosShare, count = null, accessibilityLabel = "Share post")
        }
    }
}

@Preview(name = "PostStat — active like + repost", showBackground = true)
@Composable
private fun PostStatActivePreview() {
    NubecitaTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            PostStat(name = NubecitaIconName.ChatBubble, count = 12L, accessibilityLabel = "Reply")
            PostStat(
                name = NubecitaIconName.Repeat,
                count = 5L,
                accessibilityLabel = "Undo repost",
                active = true,
                activeColor = MaterialTheme.semanticColors.repostAccent,
            )
            PostStat(
                name = NubecitaIconName.Favorite,
                filled = true,
                count = 87L,
                accessibilityLabel = "Unlike",
                active = true,
                activeColor = MaterialTheme.semanticColors.likeAccent,
            )
            PostStat(name = NubecitaIconName.IosShare, count = null, accessibilityLabel = "Share post")
        }
    }
}
