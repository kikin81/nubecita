package net.kikin.nubecita.core.common.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent

/**
 * Makes this intent open beside the app when its window shares the screen: in split screen, in a
 * desktop window or in XR Home Space. Anywhere else the intent stays as it is, and what it opens
 * covers the app until Back. In XR Full Space the system counts the app as multi-window, but a
 * window of its own there takes the wearer out of Full Space, so the link stays with the app.
 *
 * For what leads out of the app, such as a link. Not for the browser of a sign-in, which has to
 * come back to the window it was opened from.
 */
fun Intent.openBesideApp(context: Context): Intent {
    val activity = context.findActivity() ?: return this
    return addFlags(
        besideAppFlags(
            isInMultiWindowMode = activity.isInMultiWindowMode,
            isInPictureInPictureMode = activity.isInPictureInPictureMode,
            isFullSpace = (activity as? FullSpaceWindow)?.isFullSpace == true,
        ),
    )
}

/**
 * An activity that knows whether it has the wearer's space to itself (Android XR's Full Space).
 * This module can't ask: XR libraries would reach the watch through it.
 */
interface FullSpaceWindow {
    val isFullSpace: Boolean
}

/** A floating video window counts as multi-window too, but nothing opens beside that. */
internal fun besideAppFlags(
    isInMultiWindowMode: Boolean,
    isInPictureInPictureMode: Boolean,
    isFullSpace: Boolean,
): Int =
    if (isInMultiWindowMode && !isInPictureInPictureMode && !isFullSpace) {
        // LAUNCH_ADJACENT only works for a task of its own.
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
    } else {
        0
    }

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
