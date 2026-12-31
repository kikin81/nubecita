package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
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
 */
@Stable
internal class FocusRingIndication(
    private val shape: Shape,
    private val color: Color,
    private val width: Dp = FOCUS_RING_WIDTH,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = FocusRingNode(interactionSource, shape, color, width)

    override fun equals(other: Any?): Boolean = other is FocusRingIndication && other.shape == shape && other.color == color && other.width == width

    override fun hashCode(): Int = (shape.hashCode() * 31 + color.hashCode()) * 31 + width.hashCode()
}

private class FocusRingNode(
    private val interactionSource: InteractionSource,
    private val shape: Shape,
    private val color: Color,
    private val width: Dp,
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
        if (focusCount == 0) return
        drawFocusRing(shape, color, outset = 0.dp, width = width)
    }
}

/**
 * Draws a focus ring of [width] around this component in [shape]. With no [outset] the ring
 * is built at the inset size and drawn shifted by half the stroke, so the whole ring stays
 * inside the component: a clipped parent (the pill's CircleShape) would otherwise cut its
 * outer half off. An [outset] moves the ring's outer edge that far past the component, a
 * negative one that far in.
 */
internal fun ContentDrawScope.drawFocusRing(
    shape: Shape,
    color: Color,
    outset: Dp,
    width: Dp = FOCUS_RING_WIDTH,
) {
    val strokePx = width.toPx()
    val inset = strokePx / 2f - outset.toPx()
    val ringSize = Size((size.width - 2 * inset).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f))
    val outline = shape.createOutline(ringSize, layoutDirection, this)
    translate(left = inset, top = inset) {
        drawOutline(outline, color, style = Stroke(width = strokePx))
    }
}

/** 2dp: visible from across a room on XR without crowding a 26dp pill on a tablet. */
private val FOCUS_RING_WIDTH = 2.dp

/**
 * The same ring for a target that is clicked through a plain `clickable { }`: drawn while the
 * clickable below it holds focus, and never otherwise.
 *
 * Not an indication on purpose. A `clickable` with no interaction source creates its
 * indication (the theme's ripple) only on the first press, focus or hover, which keeps the
 * avatar, the author line and the other small targets of a post free while a feed scrolls.
 * Passing an indication that also draws this ring would need either an eager interaction
 * source — a ripple node and a collecting coroutine per target per card — or a single
 * indication node that draws both, which the theme's ripple cannot be part of (it is a
 * delegating node whose drawing node is internal to Material, and a node with two drawing
 * delegates draws the content under it twice). This node instead observes focus through
 * [FocusEventModifierNode]: no interaction source, no coroutine, no ripple; it only
 * invalidates draw when focus starts or ends. Touch never focuses a clickable, so a tap
 * never draws it.
 *
 * **Where it goes in a modifier chain:** before the click handler it rings —
 * `Modifier.keyboardFocusRing(…).clickable { … }` — so it hears that handler's focus. For a
 * Material component that owns its clickable (a `FilledIconButton`), put it in the
 * component's `modifier`, which Material applies outside its own `clickable`. Anything
 * before it in the chain (padding, size) sets the size the ring is drawn at; it adds no
 * layout of its own.
 *
 * [outset] draws the ring that far outside the target, for one whose content runs to its own
 * edges (a text row, an avatar); leave it at zero inside a clipped parent, which would cut
 * an outset ring off. [fixtureTarget] names it for [LocalFocusShownInFixture], so a screenshot
 * fixture can force the ring; a caller with no such fixture leaves it out.
 *
 * Public for the feature modules' own focusable rows and buttons (the media viewer's
 * author row and caption, the video player's play / pause button). Prefer a design-system
 * control that already draws a ring (the `NubecitaOverlay*` controls over media) to adding
 * this by hand.
 */
fun Modifier.keyboardFocusRing(
    shape: Shape,
    color: Color,
    outset: Dp = 0.dp,
    fixtureTarget: FixtureFocus? = null,
): Modifier = this then KeyboardFocusRingElement(shape, color, outset, fixtureTarget)

/** A data class, so an unchanged ring compares equal and recomposition never updates the node. */
private data class KeyboardFocusRingElement(
    val shape: Shape,
    val color: Color,
    val outset: Dp,
    val fixtureTarget: FixtureFocus?,
) : ModifierNodeElement<KeyboardFocusRingNode>() {
    override fun create() = KeyboardFocusRingNode(shape, color, outset, fixtureTarget)

    override fun update(node: KeyboardFocusRingNode) {
        node.shape = shape
        node.color = color
        node.outset = outset
        node.fixtureTarget = fixtureTarget
        // No invalidateDraw() here: the node auto-invalidates (draw included) after update.
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "keyboardFocusRing"
    }
}

private class KeyboardFocusRingNode(
    var shape: Shape,
    var color: Color,
    var outset: Dp,
    var fixtureTarget: FixtureFocus?,
) : Modifier.Node(),
    FocusEventModifierNode,
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private var isFocused = false

    override fun onFocusEvent(focusState: FocusState) {
        setFocused(focusState.isFocused)
    }

    // A lazy list reuses this node for another item, or drops it, without always delivering
    // the final unfocus event; a stale flag would ring the item that takes the slot.
    override fun onReset() {
        setFocused(false)
    }

    // Nothing to redraw on the way out; just forget, so a later attach starts clean.
    override fun onDetach() {
        isFocused = false
    }

    private fun setFocused(focused: Boolean) {
        if (focused == isFocused) return
        isFocused = focused
        if (isAttached) invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (isFocused || (fixtureTarget != null && currentValueOf(LocalFocusShownInFixture) == fixtureTarget)) {
            drawFocusRing(shape, color, outset)
        }
    }
}

/**
 * The focusable things whose keyboard focus state a screenshot fixture can force, through
 * [LocalFocusShownInFixture]: the targets drawn with [keyboardFocusRing], and the three link
 * kinds for spans in post and message text. Public so feature modules' fixtures (a message
 * bubble's links, the media viewer's rows, the video player's play / pause) can force it too.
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

    /** [NubecitaSendButton]. */
    SendButton,

    /** The media viewer's author row (avatar, name and handle). */
    MediaViewerAuthor,

    /** The media viewer's caption, which opens the post. */
    MediaViewerCaption,

    /** The fullscreen video player's centre play / pause button. */
    PlayPause,

    /** The fullscreen video player's seek bar. */
    SeekBar,

    /** The like button in the fullscreen video player's like / repost / comments pill. */
    VideoPlayerLike,

    /** The Live card's Watch now button. */
    LiveNowWatch,

    /** The Live card's Open profile button. */
    LiveNowOpenProfile,

    /** [NubecitaPrimaryButton]. */
    PrimaryButton,
}

/**
 * Fixture-only: draws the named target as if it held keyboard focus. A screenshot host
 * renders one frame with no focus owner and no input mode, so a focus request there is not
 * deterministic; this is. Read in the ring's draw pass, so it costs nothing to create. Never
 * provided outside fixtures (same contract as `LocalOverlayFocusRingShown`). Allowlisted in
 * `.editorconfig`'s `compose_allowed_composition_locals`.
 */
val LocalFocusShownInFixture = staticCompositionLocalOf<FixtureFocus?> { null }

/**
 * The outset for a ring drawn outside a target whose content runs to its edges (the
 * avatar, the author line, an image, a filled button): the 2dp stroke plus 2dp of clear
 * space, so the ring never touches what it surrounds. Public for feature modules' own
 * buttons on a surface.
 */
val OutsideFocusRingOutset = 4.dp

/**
 * The outset for a ring inside a control that has a dark backing over a photo or a video: in
 * by the ring's own width, so the backing is on both sides of it. Along the control's edge a
 * white ring touches the picture, and can't be told from a white one.
 */
val OverMediaFocusRingOutset = (-2).dp
