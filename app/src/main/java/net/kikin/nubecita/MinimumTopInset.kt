package net.kikin.nubecita

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

/**
 * The least room, in dp, a window gives its headers above them. A window with no
 * status bar, caption bar or cutout at its top (an Android XR panel, the half of a
 * split screen away from the status bar) would otherwise start its pane headers,
 * search pill and chip rows at its very edge. Phones, foldables and desktop windows
 * all have a larger top inset already, so they never reach the floor.
 */
private const val MINIMUM_TOP_INSET_DP = 12

/**
 * The status-bar top a window should report, given the room its content already has
 * above it ([currentTop]: the top of its status bar, caption bar and display cutout,
 * plus any space the window's own views keep above the content): [floor] when that
 * is smaller, or `null` to leave the insets untouched (already at or above the
 * floor, or in Picture-in-Picture, which gets no floor).
 */
internal fun flooredStatusBarTop(
    currentTop: Int,
    floor: Int,
    isInPip: Boolean,
): Int? = if (isInPip || currentTop >= floor) null else floor

/**
 * Whether the floor is written as the status-bar inset type (API 30+), or as the top
 * of the legacy system-window insets (below 30). Below 30, androidx.core's builder
 * turns a type written with `setInsets` back into system-window insets from the
 * status bars and the navigation bars alone, whose bottom it has already clamped to
 * the stable bottom so as to leave the keyboard out; and below 30 the IME inset is
 * read as "system-window bottom above the stable bottom". Writing the type there
 * would drop the keyboard inset, so only the top is replaced.
 */
internal fun writesStatusBarType(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.R

/** [systemWindow] with only its top replaced, keeping the bottom that carries the IME below API 30. */
internal fun withSystemWindowTop(
    systemWindow: Insets,
    top: Int,
): Insets = Insets.of(systemWindow.left, top, systemWindow.right, systemWindow.bottom)

/**
 * [insets] with the status bar raised to [floorPx] when the room above the content
 * is below it ([flooredStatusBarTop]); every other type, the IME's included, is kept.
 * [reservedAbove] is the space the window's views already keep above the content.
 */
@Suppress("DEPRECATION") // systemWindowInsets: the only lossless write below API 30.
private fun withMinimumTopInset(
    insets: WindowInsetsCompat,
    reservedAbove: Int,
    floorPx: Int,
    isInPip: Boolean,
): WindowInsetsCompat {
    val types = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.captionBar() or WindowInsetsCompat.Type.displayCutout()
    val top = flooredStatusBarTop(insets.getInsets(types).top + reservedAbove, floorPx, isInPip) ?: return insets
    val builder = WindowInsetsCompat.Builder(insets)
    if (writesStatusBarType(Build.VERSION.SDK_INT)) {
        val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
        builder.setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(statusBars.left, top, statusBars.right, statusBars.bottom))
    } else {
        // Compose's status-bar, system-bar and safe-drawing tops read this top below 30.
        builder.setSystemWindowInsets(withSystemWindowTop(insets.systemWindowInsets, top))
    }
    return builder.build()
}

/**
 * Raises the window's top inset to [MINIMUM_TOP_INSET_DP] where insets enter the
 * activity's content, so every header that already respects the status bar
 * (`statusBars`, `systemBars`, `safeDrawing`) gets the room without a per-screen
 * change, and content that ignores the top inset (the profile banner, the media
 * viewer's image) still reaches the edge. Screenshot fixtures have no window and
 * are unaffected.
 *
 * Both paths insets take into Compose carry it: applied insets, and on API 30+ the
 * per-frame insets of an inset animation (the IME's), which Compose reads for every
 * type, so the top does not drop to zero while the keyboard moves. Below API 30 the
 * animation is emulated from the applied insets, which are already raised.
 *
 * A desktop window's caption bar is not an inset here: the window's own views keep
 * it above the content (a top margin on the decor's content root, set before the
 * insets reach the content), so that space counts as room the content already has.
 */
internal fun Activity.applyMinimumTopInset() {
    val content = findViewById<View>(android.R.id.content) ?: return

    fun floorPx() = (MINIMUM_TOP_INSET_DP * content.resources.displayMetrics.density).roundToInt()
    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
        withMinimumTopInset(insets, content.topSpaceReservedAbove(), floorPx(), isInPictureInPictureMode)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        ViewCompat.setWindowInsetsAnimationCallback(
            content,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat = withMinimumTopInset(insets, content.topSpaceReservedAbove(), floorPx(), isInPictureInPictureMode)
            },
        )
    }
    ViewCompat.requestApplyInsets(content)
}

/**
 * The space this view's ancestors keep above it through their top padding and top
 * margins: a desktop window's caption bar, which the decor holds off as a margin on
 * its content root and never reports as an inset.
 */
private fun View.topSpaceReservedAbove(): Int =
    generateSequence(parent as? View) { it.parent as? View }
        .sumOf { it.paddingTop + ((it.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0) }
