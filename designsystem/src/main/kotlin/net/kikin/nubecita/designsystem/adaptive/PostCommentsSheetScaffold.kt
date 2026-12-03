package net.kikin.nubecita.designsystem.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack

/**
 * Default dimensions and constants for [PostCommentsSheetScaffold].
 */
object PostCommentsSheetScaffoldDefaults {
    val MinSideSheetWidth: Dp = 360.dp
    val MaxSideSheetWidth: Dp = 440.dp
    val DefaultSideSheetPreferredWidth: Dp = 400.dp
    val BottomSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

/**
 * Returns whether the sheet is settled in the [SheetValue.Hidden] state with no
 * active animation running.
 */
@OptIn(ExperimentalMaterial3Api::class)
val SheetState.isSettledHidden: Boolean
    get() = currentValue == SheetValue.Hidden && !isAnimationRunning

/**
 * Checks whether the comments sheet is settled in hidden state across form factors,
 * used to gate parent gestures (e.g., `VerticalPager.userScrollEnabled`).
 */
@OptIn(ExperimentalMaterial3Api::class)
fun isCommentsSheetSettledHidden(
    isCompact: Boolean,
    isCommentsOpen: Boolean,
    sheetState: SheetState,
): Boolean =
    if (isCompact) {
        !isCommentsOpen || sheetState.isSettledHidden
    } else {
        !isCommentsOpen
    }

/**
 * Adaptive scaffold hosting video content in the primary pane and comments
 * content in either an anchored bottom sheet (Compact < 600dp) or a zero-scrim
 * side pane using [SupportingPaneScaffold] (Medium & Expanded >= 600dp).
 *
 * Conforms to OpenSpec decisions D1 & D2:
 * - **Compact**: Anchored bottom sheet overlaying lower screen with zeroed default
 *   window insets to coordinate with docked pill insets.
 * - **Medium / Expanded**: Two-pane split via [SupportingPaneScaffold] with hinge
 *   awareness, right pane constrained between 360dp and 440dp (default 400dp),
 *   zero modal dimming scrim (video controls stay interactive), and scoped
 *   [WindowInsets.ime] padding applied strictly to the comments side sheet.
 */
@Suppress("ktlint:compose:content-slot-reused")
@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun PostCommentsSheetScaffold(
    isCommentsOpen: Boolean,
    onDismiss: () -> Unit,
    commentsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
        ),
    adaptiveInfo: WindowAdaptiveInfo = currentWindowAdaptiveInfoV2(),
    content: @Composable () -> Unit,
) {
    // Created once and reading the latest slot, because a caller's lambda can
    // change identity: keying on it would rebuild the slot and lose the state
    // inside it, such as the viewer's zoom and page.
    val currentContent by rememberUpdatedState(content)
    val currentCommentsContent by rememberUpdatedState(commentsContent)
    val movableVideo = remember { movableContentOf { currentContent() } }
    val movableComments = remember { movableContentOf { currentCommentsContent() } }

    val isCompact =
        !adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(
            WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
        )

    if (isCompact) {
        Box(modifier = modifier.fillMaxSize()) {
            movableVideo()

            if (isCommentsOpen) {
                if (LocalInspectionMode.current) {
                    // In inspection/preview mode, layoutlib does not render Dialog/ModalBottomSheet
                    // separate windows. Render an in-layout bottom sheet overlay to provide pixel-accurate
                    // screenshot baselines.
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.32f)),
                    )
                    Surface(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.5f),
                        shape = PostCommentsSheetScaffoldDefaults.BottomSheetShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                BottomSheetDefaults.DragHandle()
                            }
                            movableComments()
                        }
                    }
                } else {
                    ModalBottomSheet(
                        onDismissRequest = onDismiss,
                        sheetState = sheetState,
                        shape = PostCommentsSheetScaffoldDefaults.BottomSheetShape,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        scrimColor = BottomSheetDefaults.ScrimColor,
                        dragHandle = { BottomSheetDefaults.DragHandle() },
                        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                        // A ModalBottomSheet composes into its OWN window, and
                        // `testTagsAsResourceId` does not cross a window
                        // boundary — the flag `MainActivity` sets on the root
                        // Surface stops at the edge of this sheet. Without
                        // this, not one Compose tag inside the sheet reaches
                        // UIAutomator, so `:benchmark`'s baseline-profile
                        // journey could never find the comments list or the
                        // docked pill and skipped the whole trending-videos
                        // leg (nubecita-09n0).
                        modifier = Modifier.semantics { testTagsAsResourceId = true },
                    ) {
                        // Own window, which swallows Esc: route it to the sheet's back handler.
                        EscapeKeyGoesBack()
                        // The sheet measures this content at its FULL height and
                        // slides it down, so at any partial expansion the bottom
                        // of the content is off-screen by exactly the sheet's
                        // offset. Content anchored to that bottom — the docked
                        // comment pill — reads this and shifts itself back up.
                        //
                        // Deliberately NOT done by shrinking the content: the
                        // content's height feeds the sheet's own anchors, so
                        // sizing it from the offset is circular and collapses the
                        // sheet to a sliver (measured: offset 1832, visible 13px).
                        CompositionLocalProvider(
                            LocalSheetHiddenHeightPx provides {
                                // `requireOffset` throws IllegalStateException until the
                                // sheet has been laid out once, and that is the only
                                // failure worth absorbing here — a broad catch would also
                                // swallow cancellation and JVM errors.
                                hiddenSheetHeightPx(
                                    try {
                                        sheetState.requireOffset()
                                    } catch (_: IllegalStateException) {
                                        null
                                    },
                                )
                            },
                        ) {
                            movableComments()
                        }
                    }
                }
            }
        }
    } else {
        val directive =
            remember(adaptiveInfo) {
                calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(adaptiveInfo).copy(
                    defaultPanePreferredWidth = PostCommentsSheetScaffoldDefaults.DefaultSideSheetPreferredWidth,
                )
            }
        val scaffoldValue =
            remember(isCommentsOpen) {
                ThreePaneScaffoldValue(
                    primary = PaneAdaptedValue.Expanded,
                    secondary = if (isCommentsOpen) PaneAdaptedValue.Expanded else PaneAdaptedValue.Hidden,
                    tertiary = PaneAdaptedValue.Hidden,
                )
            }

        SupportingPaneScaffold(
            directive = directive,
            value = scaffoldValue,
            mainPane = {
                AnimatedPane(modifier = Modifier.fillMaxSize()) {
                    movableVideo()
                }
            },
            supportingPane = {
                AnimatedPane(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .widthIn(
                                min = PostCommentsSheetScaffoldDefaults.MinSideSheetWidth,
                                max = PostCommentsSheetScaffoldDefaults.MaxSideSheetWidth,
                            ).windowInsetsPadding(WindowInsets.ime),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        movableComments()
                    }
                }
            },
            modifier = modifier.fillMaxSize(),
        )
    }
}
