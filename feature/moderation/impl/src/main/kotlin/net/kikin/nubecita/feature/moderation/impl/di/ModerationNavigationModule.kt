package net.kikin.nubecita.feature.moderation.impl.di

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.designsystem.adaptive.sheetInsetsOffHinge
import net.kikin.nubecita.designsystem.component.NubecitaModalBottomSheet
import net.kikin.nubecita.feature.moderation.api.Block
import net.kikin.nubecita.feature.moderation.api.BlockedAccounts
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.moderation.api.SafetyAndReporting
import net.kikin.nubecita.feature.moderation.impl.BlockDialogScreen
import net.kikin.nubecita.feature.moderation.impl.BlockDialogViewModel
import net.kikin.nubecita.feature.moderation.impl.BlockedAccountsScreen
import net.kikin.nubecita.feature.moderation.impl.BlockedAccountsViewModel
import net.kikin.nubecita.feature.moderation.impl.ReportDialogScreen
import net.kikin.nubecita.feature.moderation.impl.ReportDialogViewModel
import net.kikin.nubecita.feature.moderation.impl.SafetyAndReportingScreen

/**
 * Provides the `@MainShell`-qualified `EntryProviderInstaller` that
 * registers the `Report` NavKey inside `MainShell`'s inner `NavDisplay`.
 *
 * The entry wraps [ReportDialogScreen] in a Material 3
 * [NubecitaModalBottomSheet]. Three dismissal paths converge on
 * `LocalMainShellNavState.current.removeLast()`:
 *
 * 1. The user taps outside the sheet or drags it down — M3's
 *    `ModalBottomSheet.onDismissRequest` fires, which calls `pop()`.
 * 2. The user presses Back while `step == Subject` — the screen's
 *    `BackHandler` is disabled, so the press falls through to the
 *    sheet's predictive-back handler, which also fires
 *    `onDismissRequest`.
 * 3. The VM emits `RequestDismiss` (cancel button, post-success auto-
 *    timer, or `OnBackPressed` from the Subject step) — the screen's
 *    effect collector calls the `onDismiss` lambda we wire here, which
 *    closes the sheet first (preserving the slide-down animation)
 *    before popping the NavKey.
 *
 * The entry does NOT carry `ListDetailSceneStrategy.listPane{}` /
 * `detailPane{}` metadata per the spec — Report is a transient overlay
 * that the scene strategy resolves wherever it fits (full-screen on
 * Compact, overlaying the detail pane on Medium / Expanded).
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ModerationNavigationModule {
    @OptIn(ExperimentalMaterial3Api::class)
    @Provides
    @IntoSet
    @MainShell
    fun provideReportEntries(): EntryProviderInstaller =
        {
            entry<Report> { route ->
                val navState = LocalMainShellNavState.current
                val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
                val scope = rememberCoroutineScope()
                val viewModel =
                    hiltViewModel<ReportDialogViewModel, ReportDialogViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )

                // Single source of truth for "close the sheet and pop the
                // NavKey": animate the sheet down to give the M3 motion
                // its frames, then pop. Used by both the VM's
                // RequestDismiss path AND the sheet's outside-tap /
                // drag-dismiss path so they look identical.
                //
                // Two independent triggers can race here — a swipe-down
                // gesture firing `onDismissRequest` while a
                // `RequestDismiss` effect is in flight (the post-success
                // auto-timer is the most realistic case). Without a
                // guard, both would call `navState.removeLast()` and the
                // second pop would discard whatever sub-route Report was
                // pushed on top of. The `dismissed` flag latches on the
                // first invocation; subsequent calls fall through.
                val dismissed = remember { mutableStateOf(false) }
                val dismiss =
                    remember(scope, sheetState, navState, dismissed) {
                        {
                            if (!dismissed.value) {
                                dismissed.value = true
                                scope.launch {
                                    sheetState.hide()
                                    navState.removeLast()
                                }
                            }
                            Unit
                        }
                    }

                NubecitaModalBottomSheet(
                    onDismissRequest = dismiss,
                    sheetState = sheetState,
                    hingeInsets = sheetInsetsOffHinge(hasTextField = true),
                ) {
                    ReportDialogScreen(
                        viewModel = viewModel,
                        onDismiss = dismiss,
                    )
                }
            }
            // Block-account confirmation — same ModalBottomSheet + dismiss-latch
            // shape as Report (two dismiss triggers — swipe-down vs the VM's
            // RequestDismiss after a successful block — must not double-pop).
            entry<Block> { route ->
                val navState = LocalMainShellNavState.current
                val sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
                val scope = rememberCoroutineScope()
                val viewModel =
                    hiltViewModel<BlockDialogViewModel, BlockDialogViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                val dismissed = remember { mutableStateOf(false) }
                val dismiss =
                    remember(scope, sheetState, navState, dismissed) {
                        {
                            if (!dismissed.value) {
                                dismissed.value = true
                                scope.launch {
                                    sheetState.hide()
                                    navState.removeLast()
                                }
                            }
                            Unit
                        }
                    }
                NubecitaModalBottomSheet(
                    onDismissRequest = dismiss,
                    sheetState = sheetState,
                ) {
                    BlockDialogScreen(
                        viewModel = viewModel,
                        onDismiss = dismiss,
                    )
                }
            }
            // Blocked-accounts list (Settings → Moderation → Blocked accounts).
            // adaptiveDialog() so it coalesces into the Settings dialog on
            // tablet and pushes full-screen on phone, matching the other
            // settings sub-routes.
            entry<BlockedAccounts>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                BlockedAccountsScreen(
                    viewModel = hiltViewModel<BlockedAccountsViewModel>(),
                    onBack = { navState.removeLast() },
                )
            }
            // Safety & Reporting hub (Settings → Safety & reporting or Moderation → Safety & reporting)
            entry<SafetyAndReporting>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                SafetyAndReportingScreen(
                    onBack = { navState.removeLast() },
                    onNavigateTo = { key -> navState.add(key) },
                )
            }
        }
}
