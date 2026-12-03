package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A high-contrast outline drawn around a component while it holds focus, for keyboard and
 * XR controller navigation, where the ripple's 10% focus state layer is too faint to find.
 *
 * Draws on top of the content, in addition to whatever ripple the component already uses:
 * `Modifier.indication(source, ripple()).indication(source, FocusRingIndication(...))`.
 * Only [FocusInteraction] is tracked — a touch press never focuses a clickable, so phones
 * never see the ring.
 *
 * Node-based on purpose: the interaction stream is collected in the node's own coroutine
 * and only invalidates draw, so a feed full of action cells costs no recomposition and no
 * per-cell `collectIsFocusedAsState()` while scrolling.
 *
 * [outset] draws the ring that far outside the component instead of inside it. Use it for
 * a target whose content runs to its own edges (a text row, an avatar), where an inset ring
 * would sit on the glyphs; leave it at zero inside a clipped parent, which would cut an
 * outset ring off.
 */
@Stable
internal class FocusRingIndication(
    private val shape: Shape,
    private val color: Color,
    private val width: Dp = FOCUS_RING_WIDTH,
    private val outset: Dp = 0.dp,
    private val alwaysShown: Boolean = false,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource, shape, color, width, outset, alwaysShown)

    override fun equals(other: Any?): Boolean =
        other is FocusRingIndication &&
            other.shape == shape &&
            other.color == color &&
            other.width == width &&
            other.outset == outset &&
            other.alwaysShown == alwaysShown

    override fun hashCode(): Int = (((shape.hashCode() * 31 + color.hashCode()) * 31 + width.hashCode()) * 31 + outset.hashCode()) * 31 + alwaysShown.hashCode()
}

/**
 * The focusable things inside a post whose keyboard focus state a screenshot fixture can
 * force, through [LocalFocusShownInFixture]. Rings for the targets drawn with
 * [rememberFocusRing]; the three link kinds for spans in post and message text. Public
 * only so feature modules' fixtures (a message bubble's links) can force it too.
 */
enum class FixtureFocus {
    Avatar,
    AuthorLine,
    TranslateChip,
    ShowOriginal,
    FocusHeader,
    Image,
    Mention,
    Link,
    Tag,
}

/**
 * Fixture-only: draws the named target as if it held keyboard focus. A screenshot host
 * renders one frame with no focus owner and no input mode, so a focus request there is not
 * deterministic; this is. Never provided outside fixtures (same contract as
 * `LocalOverlayFocusRingShown`). Allowlisted in `.editorconfig`'s
 * `compose_allowed_composition_locals`.
 */
val LocalFocusShownInFixture = staticCompositionLocalOf<FixtureFocus?> { null }

/**
 * The post card's keyboard focus ring for [shape], in the colour the card outline and its
 * action buttons already use. Remembered, so a recomposing card allocates nothing; pair it
 * with the target's own ripple on one interaction source:
 * `clickable(source, ripple()) { … }.indication(source, rememberFocusRing(shape, target))`.
 * [target] names it for [LocalFocusShownInFixture].
 */
@Composable
internal fun rememberFocusRing(
    shape: Shape,
    target: FixtureFocus,
    outset: Dp = 0.dp,
): FocusRingIndication {
    val color = MaterialTheme.colorScheme.secondary
    val shown = LocalFocusShownInFixture.current == target
    return remember(shape, color, outset, shown) { FocusRingIndication(shape, color, outset = outset, alwaysShown = shown) }
}

private class FocusRingNode(
    private val interactionSource: InteractionSource,
    private val shape: Shape,
    private val color: Color,
    private val width: Dp,
    private val outset: Dp,
    private val alwaysShown: Boolean,
) : Modifier.Node(),
    DrawModifierNode {
    private var focusCount = 0

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                val before = focusCount
                when (interaction) {
                    is FocusInteraction.Focus -> focusCount++
                    is FocusInteraction.Unfocus -> focusCount = (focusCount - 1).coerceAtLeast(0)
                }
                if ((before > 0) != (focusCount > 0)) invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        focusCount = 0
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (focusCount == 0 && !alwaysShown) return
        val strokePx = width.toPx()
        // Built at the inset size and drawn shifted by half the stroke, so the whole ring
        // stays inside the component: a clipped parent (the pill's CircleShape) would
        // otherwise cut its outer half off. An outset moves the ring's outer edge that far
        // past the component instead.
        val inset = strokePx / 2f - outset.toPx()
        val ringSize = Size((size.width - 2 * inset).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f))
        val outline = shape.createOutline(ringSize, layoutDirection, this)
        translate(left = inset, top = inset) {
            drawOutline(outline, color, style = Stroke(width = strokePx))
        }
    }
}

/** 2dp: visible from across a room on XR without crowding a 26dp pill on a tablet. */
private val FOCUS_RING_WIDTH = 2.dp

/**
 * The outset for a ring drawn outside a target whose content runs to its edges (the
 * avatar, the author line, an image): the 2dp stroke plus 2dp of clear space, so the ring
 * never touches what it surrounds.
 */
internal val OutsideFocusRingOutset = 4.dp
