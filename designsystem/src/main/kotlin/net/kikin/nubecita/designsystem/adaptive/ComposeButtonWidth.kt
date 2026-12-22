package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Narrowest pane that shows the labelled ("Compose") button rather than the
 * icon-only one: a phone's width. Below it the label covers post text across
 * most of the pane.
 */
val ExtendedComposeButtonMinPaneWidth: Dp = 360.dp

/**
 * Whether a screen's Compose button is the labelled, extended one.
 *
 * Shared by the Home feed and the You tab. Two inputs, because neither alone
 * keeps today's layouts:
 *
 * - [windowIsAtLeastMedium]: phones (a Compact window, 360–450dp panes) always
 *   get the icon-only button, as before — a pure pane-width rule would turn a
 *   412dp phone's button into the labelled one.
 * - [paneWidth]: the width of the screen's own pane, measured with
 *   `onSizeChanged`. Two panes start at a 600dp window, so a Medium window can
 *   hold a 250–310dp list pane; there the button is icon-only too. A tablet's
 *   412–440dp list pane keeps the labelled button.
 *
 * [Dp.Unspecified] means "not measured yet" and keeps the window's answer, so
 * the first frame never flips a wide pane's button.
 */
fun showsExtendedComposeButton(
    windowIsAtLeastMedium: Boolean,
    paneWidth: Dp,
): Boolean = windowIsAtLeastMedium && (paneWidth == Dp.Unspecified || paneWidth >= ExtendedComposeButtonMinPaneWidth)

/**
 * Bottom content padding for a list that a floating button (the Compose button, the
 * thread's reply button) sits over, so the last item can be scrolled fully above it:
 * 56dp button + 16dp Material edge spacing + 16dp of air. Without it the last post's
 * action buttons end the list under the button and cannot be tapped.
 *
 * Add it to the list's `contentPadding` (it scrolls with the content, so nothing moves at
 * rest or at the top of the list), and only while the button is shown.
 */
val FloatingButtonBottomClearance: Dp = 88.dp

/**
 * Whether a row of a list sits under the floating button at the list's bottom end, in
 * pixels of the list: [rowTop] / [rowBottom] are the row's edges, [containerHeight] the
 * list's height, [bottomPadding] what the Scaffold reserves below the button (the
 * system bars), [edgeSpacing] Material's 16dp FAB spacing and [buttonHeight] the button's.
 *
 * A screen hides the button while this holds for a row of controls the button would
 * otherwise cover at rest, such as the You tab's Edit profile and tabs row on a tablet
 * (Play's T-Touch_Targets, nubecita-96l4.1.5). Only the vertical extent is compared:
 * such rows span the list's width.
 */
fun floatingButtonCovers(
    rowTop: Int,
    rowBottom: Int,
    containerHeight: Int,
    bottomPadding: Int,
    edgeSpacing: Int,
    buttonHeight: Int,
): Boolean {
    val buttonBottom = containerHeight - bottomPadding - edgeSpacing
    val buttonTop = buttonBottom - buttonHeight
    return rowTop < buttonBottom && rowBottom > buttonTop
}
