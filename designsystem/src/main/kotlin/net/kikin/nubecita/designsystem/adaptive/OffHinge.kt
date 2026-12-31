package net.kikin.nubecita.designsystem.adaptive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.separatingHorizontalHingeBounds
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.abs
import kotlin.math.max

/**
 * The bounds, in this window's coordinates, of the hinge that text, fields,
 * buttons and dialogs must stay off: the horizontal one of a half-folded device
 * in tabletop posture, or the vertical one that separates the two pages of a
 * device held like a book. Null when there is none, as on a flat foldable.
 *
 * Unlike [isTabletopPosture] this reads the posture from material3-adaptive
 * rather than `mediaQuery`, so it needs no startup flag and is safe under
 * `HiltTestApplication`.
 */
@Composable
fun separatingHingeBounds(): Rect? {
    val posture = currentWindowAdaptiveInfoV2().windowPosture
    if (posture.isTabletop) return posture.separatingHorizontalHingeBounds.firstOrNull()
    return posture.separatingVerticalHingeBounds.firstOrNull()
}

/**
 * What something that fills its window must leave free on a half-folded device, as
 * insets: everything but the half above a horizontal hinge or the half to the
 * right of a vertical one. Zero in every other posture (nubecita-96l4.2.6).
 *
 * Apply them with `Modifier.windowInsetsPadding`, which also marks them consumed,
 * so content that pads for the keyboard is not pushed up by a keyboard that lies
 * entirely on the flat half. On a screen with a `Scaffold`, add them to its
 * `contentWindowInsets`.
 *
 * It fits only what covers the app window: a full screen, or a dialog window that
 * is as large, as the `adaptiveDialog()` and `adaptiveSheet()` scenes' are. A
 * smaller dialog uses [dialogOffHinge].
 */
@Composable
fun insetsOffHinge(): WindowInsets = insetsOffHinge(separatingHingeBounds(), LocalWindowInfo.current.containerSize)

/** [hingeBounds] and [windowSize] are in the same window's pixels. */
internal fun insetsOffHinge(
    hingeBounds: Rect?,
    windowSize: IntSize,
): WindowInsets {
    if (hingeBounds == null) return WindowInsets(0)
    val left = hingeBounds.left.toInt()
    val right = hingeBounds.right.toInt()
    val top = hingeBounds.top.toInt()
    val bottom = hingeBounds.bottom.toInt()
    // A window that lies wholly on one side of the fold has nothing to avoid.
    if (hingeBounds.isVerticalHinge) {
        return when {
            left <= 0 || right >= windowSize.width -> WindowInsets(0)
            isRoomEnough(windowSize.width - right, other = left) -> WindowInsets(left = right)
            else -> WindowInsets(right = windowSize.width - left)
        }
    }
    return when {
        top <= 0 || bottom >= windowSize.height -> WindowInsets(0)
        isRoomEnough(top, other = windowSize.height - bottom) -> WindowInsets(bottom = windowSize.height - top)
        else -> WindowInsets(top = bottom)
    }
}

/**
 * [insetsOffHinge] for a bottom sheet: the right page of a device held like a book, and
 * in tabletop posture the flat half, where the sheet comes up from.
 *
 * With [hasTextField] a sheet may cross the fold in tabletop posture: the keyboard lies on
 * the flat half and would leave nothing of a sheet that is kept there.
 */
@Composable
fun sheetInsetsOffHinge(hasTextField: Boolean = false): WindowInsets = sheetInsetsOffHinge(separatingHingeBounds(), LocalWindowInfo.current.containerSize, hasTextField)

internal fun sheetInsetsOffHinge(
    hingeBounds: Rect?,
    windowSize: IntSize,
    hasTextField: Boolean,
): WindowInsets {
    if (hingeBounds == null) return WindowInsets(0)
    if (hingeBounds.isVerticalHinge) return insetsOffHinge(hingeBounds, windowSize)
    val top = hingeBounds.top.toInt()
    val bottom = hingeBounds.bottom.toInt()
    val fitsBelow = top > 0 && isRoomEnough(windowSize.height - bottom, other = top)
    return if (fitsBelow && !hasTextField) WindowInsets(top = bottom) else WindowInsets(0)
}

/** A hinge runs across the whole window, so the longer side is its direction, also when it has no width. */
private val Rect.isVerticalHinge: Boolean get() = height > width

/**
 * Whether the side of the hinge we would rather use is large enough to use. The sides
 * are about equal except in a freeform window that the fold crosses near its edge.
 */
private fun isRoomEnough(
    preferred: Int,
    other: Int,
): Boolean = preferred >= other * MIN_SIDE_SHARE

private const val MIN_SIDE_SHARE = 0.6f

/**
 * The hinge a dialog must avoid, in the app window's coordinates. Read it in
 * the composable that opens the dialog, since the dialog's own window knows
 * nothing about the activity's hinge. The app window's place on screen is read
 * later, each time the dialog is moved, so a window that moves (split screen,
 * a desktop window) is followed.
 */
class DialogHingeGeometry internal constructor(
    internal val hinge: Rect,
    internal val maxSize: DpSize,
)

/**
 * The geometry [Modifier.dialogOffHinge] needs, or null when the device is not
 * half folded. Call it from the composable that shows the dialog, not from
 * inside the dialog.
 */
@Composable
fun dialogHingeGeometry(): DialogHingeGeometry? {
    val hinge = separatingHingeBounds() ?: return null
    val density = LocalDensity.current
    val side = largestSideOfHinge(hinge, LocalWindowInfo.current.containerSize)
    // The dialog is centred in its side, so what it must leave for the status bar counts twice.
    val statusBar = WindowInsets.safeDrawing.getTop(density)
    val maxSize =
        with(density) {
            DpSize(
                width = side.width.toDp() - DialogMargin * 2,
                height = side.height.toDp() - maxOf(DialogMargin, statusBar.toDp()) * 2,
            )
        }
    return DialogHingeGeometry(hinge, maxSize)
}

/** The size of the larger of the two parts that [hinge] cuts a window of [windowSize] into. */
internal fun largestSideOfHinge(
    hinge: Rect,
    windowSize: IntSize,
): Size =
    if (hinge.isVerticalHinge) {
        Size(width = max(hinge.left, windowSize.width - hinge.right), height = windowSize.height.toFloat())
    } else {
        Size(width = windowSize.width.toFloat(), height = max(hinge.top, windowSize.height - hinge.bottom))
    }

/**
 * Moves the dialog window this element is drawn in so that the element lies
 * clear of the hinge: centred in the part of the app window above a horizontal
 * hinge when it fits there, otherwise in the part below it. Off a vertical hinge
 * it goes to the right, otherwise to the left, and is kept narrow enough to fit.
 *
 * Pass [contentScrolls] when the content can get shorter, such as a list: the
 * element is then kept low enough for tabletop posture too. Without it, a dialog
 * that is too tall for either side is left where the platform put it.
 *
 * Apply it to the dialog's content (an M3 `AlertDialog`'s `modifier`, or the
 * surface inside a `BasicAlertDialog` or `Dialog`). With [geometry] null it does
 * nothing.
 */
fun Modifier.dialogOffHinge(
    geometry: DialogHingeGeometry?,
    contentScrolls: Boolean = false,
): Modifier =
    if (geometry == null) {
        this
    } else {
        this
            .widthIn(max = geometry.maxSize.width)
            .heightIn(max = if (contentScrolls) geometry.maxSize.height else Dp.Unspecified)
            .then(DialogOffHingeElement(geometry.hinge))
    }

private val DialogMargin = 24.dp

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
    private var appliedX = 0
    private var appliedY = 0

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
        // Unfolding drops this modifier while the dialog stays open:
        // give the window back the position the platform chose.
        movedWindow?.let { window ->
            val attributes = window.attributes
            attributes.x -= appliedX
            attributes.y -= appliedY
            window.attributes = attributes
        }
        movedWindow = null
        appliedX = 0
        appliedY = 0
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
        val target =
            offHingePosition(
                size = coordinates.size.toSize(),
                centred = coordinates.positionOnScreen(),
                hinge = hinge.translate(origin[0].toFloat(), origin[1].toFloat()),
                window =
                    Rect(
                        offset = Offset(origin[0].toFloat(), origin[1].toFloat()),
                        size = Size(appWindow.width.toFloat(), appWindow.height.toFloat()),
                    ),
            ) ?: return false
        val delta = (target - coordinates.positionOnScreen()).round()
        if (abs(delta.x) <= 1 && abs(delta.y) <= 1) return false
        val attributes = dialogWindow.attributes
        attributes.x += delta.x
        attributes.y += delta.y
        dialogWindow.attributes = attributes
        movedWindow = dialogWindow
        appliedX += delta.x
        appliedY += delta.y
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
 * [offHingeTop] for a hinge between a left and a right side: centred to the right
 * of the hinge when [width] fits there, else to the left of it, else null.
 */
internal fun offHingeLeft(
    width: Float,
    hingeLeft: Float,
    hingeRight: Float,
    windowLeft: Float,
    windowRight: Float,
): Float? {
    val right = windowRight - hingeRight
    if (width <= right) return hingeRight + (right - width) / 2f
    val left = hingeLeft - windowLeft
    if (width <= left) return windowLeft + (left - width) / 2f
    return null
}

/**
 * Where something of [size] that would otherwise be at [centred] goes so that it misses
 * [hinge], or null when it fits on neither side. Only the axis the hinge cuts changes.
 * All in the same coordinates.
 */
private fun offHingePosition(
    size: Size,
    centred: Offset,
    hinge: Rect,
    window: Rect,
): Offset? =
    if (hinge.isVerticalHinge) {
        offHingeLeft(size.width, hinge.left, hinge.right, window.left, window.right)?.let { centred.copy(x = it) }
    } else {
        offHingeTop(size.height, hinge.top, hinge.bottom, window.top, window.bottom)?.let { centred.copy(y = it) }
    }

/**
 * A `Popup` position that centres the popup over its anchor, as
 * `Popup(alignment = Alignment.Center)` does, except that on a half-folded device
 * the popup moves clear of [hingeBounds]: above a horizontal hinge, or below it
 * when it is too tall, and to the right of a vertical one, or to the left when it
 * is too wide. [hingeBounds] is in window coordinates, as [separatingHingeBounds]
 * returns it.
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
        val centred =
            IntOffset(
                x = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2,
                y = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2,
            )
        val hinge = hingeBounds ?: return centred
        return offHingePosition(
            size = popupContentSize.toSize(),
            centred = centred.toOffset(),
            hinge = hinge,
            window = Rect(Offset.Zero, windowSize.toSize()),
        )?.round() ?: centred
    }

    override fun equals(other: Any?): Boolean = other is OffHingePopupPositionProvider && other.hingeBounds == hingeBounds

    override fun hashCode(): Int = hingeBounds.hashCode()
}
