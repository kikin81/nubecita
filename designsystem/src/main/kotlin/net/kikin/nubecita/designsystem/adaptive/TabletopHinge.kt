package net.kikin.nubecita.designsystem.adaptive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.separatingHorizontalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The bounds of the horizontal hinge, in this window's coordinates, while a
 * foldable is half opened in tabletop posture; null in any other posture.
 *
 * Unlike [isTabletopPosture] this reads the posture from material3-adaptive
 * rather than `mediaQuery`, so it needs no startup flag and is safe under
 * `HiltTestApplication`.
 */
@Composable
fun tabletopHingeBounds(): Rect? {
    val posture = currentWindowAdaptiveInfoV2().windowPosture
    if (!posture.isTabletop) return null
    return posture.separatingHorizontalHingeBounds.firstOrNull()
}

/**
 * What a card that fills its window must leave free in tabletop posture: the
 * part of the window from the hinge down, as insets. Apply them with
 * `Modifier.windowInsetsPadding`, which also marks them consumed, so content
 * that pads for the keyboard is not pushed up by a keyboard that lies entirely
 * on the flat half. Zero in every other posture (nubecita-96l4.2.6).
 *
 * Read it in the composable that opens the dialog, since the dialog's own
 * window knows nothing about the activity's hinge. It fits a dialog window that
 * covers the app window, as the `adaptiveDialog()` and `adaptiveSheet()` scenes'
 * do; a smaller dialog uses [dialogOffHinge].
 */
@Composable
fun insetsOffHinge(): WindowInsets = insetsOffHinge(tabletopHingeBounds(), LocalWindowInfo.current.containerSize.height)

/** [hingeBounds] and [windowHeight] are in the same window's pixels. */
internal fun insetsOffHinge(
    hingeBounds: Rect?,
    windowHeight: Int,
): WindowInsets {
    // A window that lies wholly on one side of the fold has nothing to avoid.
    if (hingeBounds == null || hingeBounds.top <= 0f || hingeBounds.top >= windowHeight) return WindowInsets(0)
    return WindowInsets(bottom = windowHeight - hingeBounds.top.toInt())
}

/**
 * Keeps this element above the hinge: in tabletop posture its height is
 * capped at the room between its top and [hingeBounds]' top, so a form or
 * text laid out inside it never crosses the fold (nubecita-96l4.2.1).
 *
 * Put it on a container whose top does not depend on its own height (a
 * full-size screen body, a top-aligned column); the cap is computed from
 * where the element was last placed. With [hingeBounds] null it does nothing.
 */
fun Modifier.aboveHinge(hingeBounds: Rect?): Modifier = this then AboveHingeElement(hingeBounds?.top)

private data class AboveHingeElement(
    val hingeTop: Float?,
) : ModifierNodeElement<AboveHingeNode>() {
    override fun create(): AboveHingeNode = AboveHingeNode(hingeTop)

    override fun update(node: AboveHingeNode) {
        if (node.hingeTop != hingeTop) {
            node.hingeTop = hingeTop
            node.invalidateMeasurement()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "aboveHinge"
        properties["hingeTop"] = hingeTop
    }
}

private class AboveHingeNode(
    var hingeTop: Float?,
) : Modifier.Node(),
    LayoutModifierNode,
    LayoutAwareModifierNode {
    private var windowTop: Float? = null

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val hinge = hingeTop
        val top = windowTop
        if (hinge == null || top == null || !constraints.hasBoundedHeight) {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        val room = (hinge - top).roundToInt().coerceAtLeast(0)
        val maxHeight = min(constraints.maxHeight, room)
        val capped =
            constraints.copy(
                minHeight = min(constraints.minHeight, maxHeight),
                maxHeight = maxHeight,
            )
        val placeable = measurable.measure(capped)
        // The element still takes the size its parent asked for; only the
        // content is confined to the part above the hinge.
        return layout(placeable.width, constraints.constrainHeight(placeable.height)) {
            placeable.place(0, 0)
        }
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        val top = coordinates.positionInWindow().y
        if (top != windowTop) {
            windowTop = top
            if (hingeTop != null) invalidateMeasurement()
        }
    }
}

/**
 * The hinge a dialog must avoid, in the app window's coordinates. Read it in
 * the composable that opens the dialog, since the dialog's own window knows
 * nothing about the activity's hinge. The app window's place on screen is read
 * later, each time the dialog is moved, so a window that moves (split screen,
 * a desktop window) is followed.
 */
class DialogHingeGeometry internal constructor(
    internal val hinge: Rect,
)

/**
 * The geometry [Modifier.dialogOffHinge] needs, or null when the device is not
 * in tabletop posture. Call it from the composable that shows the dialog, not
 * from inside the dialog.
 */
@Composable
fun dialogHingeGeometry(): DialogHingeGeometry? = tabletopHingeBounds()?.let(::DialogHingeGeometry)

/**
 * Moves the dialog window this element is drawn in so that the element lies
 * clear of the hinge: centred in the part of the app window above the hinge
 * when it fits there, otherwise in the part below it. When it fits in neither
 * it is left where the platform put it. Apply it to the dialog's content (an
 * M3 `AlertDialog`'s `modifier`, or the surface inside a `BasicAlertDialog`).
 * With [geometry] null it does nothing.
 */
fun Modifier.dialogOffHinge(geometry: DialogHingeGeometry?): Modifier = if (geometry == null) this else this then DialogOffHingeElement(geometry.hinge)

private data class DialogOffHingeElement(
    val hinge: Rect,
) : ModifierNodeElement<DialogOffHingeNode>() {
    override fun create(): DialogOffHingeNode = DialogOffHingeNode(hinge)

    override fun update(node: DialogOffHingeNode) {
        node.hinge = hinge
        node.scheduleAdjust()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dialogOffHinge"
        properties["hinge"] = hinge
    }
}

private class DialogOffHingeNode(
    var hinge: Rect,
) : Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var view: View? = null
    private var movedWindow: Window? = null
    private var appliedOffset = 0

    // The dialog window's first layout can run before the window manager has
    // placed it, so the position read then is not where it lands. Re-check a
    // few frames later; each check is a no-op once the element is in place.
    private var checksLeft = 0
    private val adjust =
        object : Runnable {
            override fun run() {
                if (!isAttached) return
                if (moveWindow() && checksLeft-- > 0) view?.post(this)
            }
        }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        scheduleAdjust()
    }

    fun scheduleAdjust() {
        if (!isAttached) return
        val view = currentValueOf(LocalView).also { view = it }
        checksLeft = MAX_CHECKS
        view.removeCallbacks(adjust)
        view.post(adjust)
    }

    override fun onDetach() {
        view?.removeCallbacks(adjust)
        // Leaving tabletop drops this modifier while the dialog stays open:
        // give the window back the position the platform chose.
        movedWindow?.let { window ->
            val attributes = window.attributes
            attributes.y -= appliedOffset
            window.attributes = attributes
        }
        movedWindow = null
        appliedOffset = 0
        view = null
        coordinates = null
    }

    /** Returns true while the window is still being moved. */
    private fun moveWindow(): Boolean {
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return false
        val view = view ?: return false
        val dialogWindow = view.findDialogWindow() ?: return false
        // The app window, where the hinge bounds are measured from. Read here
        // rather than in composition so it is where the window is now.
        val appWindow =
            view.context
                .findActivity()
                ?.window
                ?.decorView ?: return false
        val origin = IntArray(2).also(appWindow::getLocationOnScreen)
        val dy = origin[1].toFloat()
        val top = coordinates.positionOnScreen().y
        val target =
            offHingeTop(
                height = coordinates.size.height.toFloat(),
                hingeTop = dy + hinge.top,
                hingeBottom = dy + hinge.bottom,
                windowTop = dy,
                windowBottom = dy + appWindow.height,
            ) ?: return false
        val delta = (target - top).roundToInt()
        if (abs(delta) <= 1) return false
        val attributes = dialogWindow.attributes
        attributes.y += delta
        dialogWindow.attributes = attributes
        movedWindow = dialogWindow
        appliedOffset += delta
        return true
    }
}

private const val MAX_CHECKS = 3

/** The window of the dialog this view is drawn in, found up the view tree. */
private fun View.findDialogWindow(): Window? {
    var node: Any? = this
    while (node != null) {
        if (node is DialogWindowProvider) return node.window
        node = (node as? View)?.parent
    }
    return null
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

/**
 * The screen y at which an element [height] tall should start so it misses the
 * hinge: centred above the hinge when it fits there, else centred below it,
 * else null (it cannot avoid the hinge).
 */
internal fun offHingeTop(
    height: Float,
    hingeTop: Float,
    hingeBottom: Float,
    windowTop: Float,
    windowBottom: Float,
): Float? {
    val above = hingeTop - windowTop
    if (height <= above) return windowTop + (above - height) / 2f
    val below = windowBottom - hingeBottom
    if (height <= below) return hingeBottom + (below - height) / 2f
    return null
}

/**
 * A `Popup` position that centres the popup over its anchor, as
 * `Popup(alignment = Alignment.Center)` does, except that in tabletop posture
 * the popup moves clear of [hingeBounds] (centred above the hinge, or below it
 * when it is too tall), keeping its horizontal centre. [hingeBounds] is in
 * window coordinates, as [tabletopHingeBounds] returns it.
 */
class OffHingePopupPositionProvider(
    private val hingeBounds: Rect?,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
        val centredY = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        val hinge = hingeBounds ?: return IntOffset(x, centredY)
        val y =
            offHingeTop(
                height = popupContentSize.height.toFloat(),
                hingeTop = hinge.top,
                hingeBottom = hinge.bottom,
                windowTop = 0f,
                windowBottom = windowSize.height.toFloat(),
            )?.roundToInt() ?: centredY
        return IntOffset(x, y)
    }

    override fun equals(other: Any?): Boolean = other is OffHingePopupPositionProvider && other.hingeBounds == hingeBounds

    override fun hashCode(): Int = hingeBounds.hashCode()
}
