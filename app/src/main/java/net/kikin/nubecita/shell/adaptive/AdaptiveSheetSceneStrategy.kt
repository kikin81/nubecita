package net.kikin.nubecita.shell.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.contains
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack
import net.kikin.nubecita.core.common.navigation.AdaptiveSheetKey
import net.kikin.nubecita.designsystem.adaptive.insetsOffHinge
import net.kikin.nubecita.designsystem.adaptive.sheetInsetsOffHinge
import net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet

/** The widest an `adaptiveSheet()` entry is drawn when it is a dialog. */
internal val AdaptiveSheetDialogMaxWidth = 560.dp

/** Room kept between the dialog card and the window's safe area. */
private val DialogMargin = 24.dp

/**
 * Room above the content in the dialog card. A sheet's drag handle gives the
 * content that room; the card has no handle, so it adds its own and an entry is
 * written once, starting flush with the top of what it is given.
 */
private val DialogContentTopPadding = 24.dp

/** Marks the card of the dialog presentation, so a test can tell it from the sheet. */
internal const val ADAPTIVE_SHEET_DIALOG_CARD_TAG = "adaptive_sheet_dialog_card"

/**
 * An [OverlayScene] that shows ONE `adaptiveSheet()` entry over the screen it was
 * opened from: in a modal bottom sheet while the window is narrower than 840dp,
 * in a centered dialog card from 840dp. Everything below the entry stays composed
 * underneath ([overlaidEntries]).
 *
 * **Sheet or dialog is read when the scene draws** ([asDialog] is a function, not
 * a value). `NavDisplay` keeps showing the scene object it first received for a
 * key and ignores later ones with the same key, so a flag fixed at construction
 * would never change on an unfold. The key is the entry's own at every width, so
 * a resize keeps the one scene and only swaps the window it draws.
 *
 * On that swap the entry's content is composed again in the other window: state
 * in `rememberSaveable` and in the entry's ViewModels survives, plain `remember`
 * state does not.
 *
 * **Closing pops the route exactly once.** Back, predictive back, a scrim tap, a
 * swipe down and Esc all end in [dismiss], which calls `onBack` the first time and
 * does nothing after. Both windows can report a dismissal more than once: a
 * Compose `Dialog` reports every Back it receives until it is recomposed away,
 * and Material's sheet, once hidden, reports again for a Back or a scrim tap that
 * arrives before it has left composition. Without the latch the second report
 * would pop the screen underneath.
 *
 * **Removed by someone else** (a button in the card navigates away): [onRemove]
 * closes the latch first, so a scrim tap while the sheet slides out cannot pop
 * the screen that was just pushed, then slides the sheet out before the scene
 * leaves composition. If the user's touch interrupts that slide-out the scene
 * leaves at once. The scene never calls `onBack` on its own account.
 *
 * Value equality (required by the [Scene] contract) is the entry plus what it
 * covers, not the width: `NavDisplay` compares the scene it is showing with the
 * newest one to decide whether the overlay is still the top one.
 */
internal class AdaptiveSheetScene<T : Any>(
    override val key: Any,
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    internal val asDialog: () -> Boolean,
    private val onBack: () -> Unit,
    private val hingeInsets: @Composable () -> WindowInsets = { insetsOffHinge() },
) : OverlayScene<T> {
    override val entries: List<NavEntry<T>> = listOf(entry)

    private val overlaidKeys: List<Any> = overlaidEntries.map { it.contentKey }

    private var dismissed = false

    /** Set while the sheet presentation is composed: slides the sheet out. */
    private var hideSheet: (suspend () -> Unit)? = null

    /** The one way out for every user dismissal. Pops the route the first time only. */
    internal fun dismiss() {
        if (dismissed) return
        dismissed = true
        onBack()
    }

    override suspend fun onRemove() {
        // The route is already off the back stack. Nothing this scene reports from
        // here on may pop anything.
        dismissed = true
        val hide = hideSheet ?: return
        try {
            hide()
        } catch (interrupted: CancellationException) {
            // A sheet runs one animation at a time, so a scrim tap or a drag during
            // the slide-out cancels this one. That must not escape: NavDisplay
            // removes the scene only when this function returns, and a scene left
            // behind is an invisible window over the app. Rethrow only when it is
            // this coroutine that was cancelled.
            currentCoroutineContext().ensureActive()
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AdaptiveSheetScene<*>) return false
        return key == other.key && overlaidKeys == other.overlaidKeys
    }

    override fun hashCode(): Int = 31 * key.hashCode() + overlaidKeys.hashCode()

    override val content: @Composable () -> Unit = {
        if (asDialog()) {
            DialogPresentation(onDismissRequest = ::dismiss, hingeInsets = hingeInsets()) { entry.Content() }
        } else {
            SheetPresentation(
                onDismissRequest = ::dismiss,
                onHideAvailable = { hideSheet = it },
            ) { entry.Content() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetPresentation(
    onDismissRequest: () -> Unit,
    onHideAvailable: ((suspend () -> Unit)?) -> Unit,
    content: @Composable () -> Unit,
) {
    // No half-open state: the card is short, and a half-open sheet would need a
    // second swipe to close.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentOnHideAvailable by rememberUpdatedState(onHideAvailable)
    DisposableEffect(sheetState) {
        currentOnHideAvailable { sheetState.hide() }
        onDispose { currentOnHideAvailable(null) }
    }
    // The sheet is its own window, which takes its lifecycle from the activity.
    // Hand the entry the scene's lifecycle instead, as the dialog does.
    val lifecycleOwner = rememberLifecycleOwner()
    NubecitaModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        // The route may hold a text field, as the live status does.
        hingeInsets = sheetInsetsOffHinge(hasTextField = true),
    ) {
        CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                LookaheadScope { content() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DialogPresentation(
    onDismissRequest: () -> Unit,
    hingeInsets: WindowInsets,
    content: @Composable () -> Unit,
) {
    val lifecycleOwner = rememberLifecycleOwner()
    Dialog(
        onDismissRequest = onDismissRequest,
        // Own the width (the platform default is narrower than the card) and the
        // insets, as AdaptiveDialogScene does.
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        // Esc goes through the window's back dispatcher, so a back handler inside
        // the entry sees it before the dialog closes.
        EscapeKeyGoesBack()
        KeepDialogContentBelowCaptionBar()
        CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        // The window is MATCH_PARENT, which suppresses the platform
                        // dim, so the scrim and its tap-to-close are drawn here.
                        .background(BottomSheetDefaults.ScrimColor)
                        .pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } }
                        // Before the safe area, so a keyboard on the flat half of a
                        // foldable in tabletop posture does not shrink the card too.
                        .windowInsetsPadding(hingeInsets)
                        .safeDrawingPadding()
                        .padding(DialogMargin),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    // The same container as the sheet, so the card looks the same
                    // on both sides of an unfold.
                    color = BottomSheetDefaults.ContainerColor,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier =
                        Modifier
                            .widthIn(max = AdaptiveSheetDialogMaxWidth)
                            .fillMaxWidth()
                            .testTag(ADAPTIVE_SHEET_DIALOG_CARD_TAG)
                            // A tap on the card's own padding must not reach the scrim.
                            .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(top = DialogContentTopPadding),
                    ) {
                        // Its own lookahead root, for the reason AdaptiveDialogScene
                        // gives (nubecita-3aa1.5): an entry moved into this window
                        // must not leave lookahead.
                        LookaheadScope { content() }
                    }
                }
            }
        }
    }
}

/**
 * A [SceneStrategy] that presents the top entry, when it is tagged with
 * [net.kikin.nubecita.core.common.navigation.adaptiveSheet], as an
 * [AdaptiveSheetScene] over the rest of the back stack. It claims the entry at
 * every width (unlike [AdaptiveDialogSceneStrategy], which declines below 840dp);
 * the scene picks the sheet or the dialog.
 *
 * One entry per scene: a tagged entry opened from another one is a second sheet
 * over the first. An entry with nothing under it is declined and falls through to
 * the full-screen scene.
 *
 * Takes the window size class as a function so the scene can read the current one
 * each time it draws. Register it BEFORE any non-overlay strategy in `NavDisplay`'s
 * `sceneStrategies`.
 */
internal class AdaptiveSheetSceneStrategy<T : Any>(
    private val windowSizeClass: () -> WindowSizeClass,
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val top = entries.lastOrNull() ?: return null
        if (AdaptiveSheetKey !in top.metadata) return null
        val below = entries.dropLast(1)
        if (below.isEmpty()) return null
        return AdaptiveSheetScene(
            key = top.contentKey,
            entry = top,
            previousEntries = below,
            overlaidEntries = below,
            asDialog = { windowSizeClass().presentsAdaptiveOverlayAsDialog() },
            onBack = onBack,
        )
    }
}

/**
 * Remembers ONE [AdaptiveSheetSceneStrategy] for the life of the caller and feeds
 * it the current window size class, so an open scene follows a fold, an unfold or
 * a window resize. Add the result to `NavDisplay(sceneStrategies = …)` BEFORE any
 * non-overlay strategy.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun <T : Any> rememberAdaptiveSheetSceneStrategy(): SceneStrategy<T> {
    val windowSizeClass = rememberUpdatedState(currentWindowAdaptiveInfoV2().windowSizeClass)
    return remember { AdaptiveSheetSceneStrategy { windowSizeClass.value } }
}
