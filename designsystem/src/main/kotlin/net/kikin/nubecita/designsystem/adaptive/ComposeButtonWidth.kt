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
