package net.kikin.nubecita.shell

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.PaneExpansionState
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldScope
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.kikin.nubecita.R
import net.kikin.nubecita.analytics.TrackScreenViews
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.LocalTabReTapSignal
import net.kikin.nubecita.core.common.navigation.PushGuard
import net.kikin.nubecita.core.common.navigation.rememberIsInPipMode
import net.kikin.nubecita.core.common.navigation.rememberMainShellNavState
import net.kikin.nubecita.core.posting.failedThreadIds
import net.kikin.nubecita.designsystem.LocalGifAutoplayEnabled
import net.kikin.nubecita.designsystem.adaptive.SpatialScaffold
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.KeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.isCtrlPress
import net.kikin.nubecita.designsystem.input.isPlainPress
import net.kikin.nubecita.designsystem.input.keyboardFocusAnchor
import net.kikin.nubecita.designsystem.input.rememberHasHardwareKeyboard
import net.kikin.nubecita.designsystem.spatial.LocalSpatialMinimumTargetSize
import net.kikin.nubecita.designsystem.spatial.SpatialMinimumTargetSize
import net.kikin.nubecita.designsystem.spatial.SpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.WorkspacePanel
import net.kikin.nubecita.designsystem.spatial.canShowCompanionPanel
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.designsystem.spatial.rememberSpatialWorkspaceState
import net.kikin.nubecita.designsystem.spatial.rememberWorkspacePanelWindowInfo
import net.kikin.nubecita.designsystem.spatial.workspacePanelKeys
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.search.api.Search
import net.kikin.nubecita.navigation.NavigationEntryPoint
import net.kikin.nubecita.navigation.rememberWindowEntryPoint
import net.kikin.nubecita.shell.adaptive.ActiveTabScopedSceneStrategy
import net.kikin.nubecita.shell.adaptive.NavHostWidthProvider
import net.kikin.nubecita.shell.adaptive.SpatialWorkspaceSceneStrategy
import net.kikin.nubecita.shell.adaptive.rememberAdaptiveDialogSceneStrategy
import net.kikin.nubecita.shell.adaptive.rememberAdaptiveSheetSceneStrategy
import net.kikin.nubecita.shell.adaptive.rememberDetailPaneFocusNavEntryDecorator
import net.kikin.nubecita.shell.adaptive.rememberOnePageNavEntryDecorator
import net.kikin.nubecita.window.AppWindow

/**
 * Top-level adaptive navigation shell hosted by the `Main` `NavEntry`.
 *
 * Wraps an inner `NavDisplay` in `NavigationSuiteScaffold`, which auto-
 * swaps `NavigationBar` (compact widths) → `NavigationRail` (medium and
 * expanded widths). Drawer mode is suppressed: with only five
 * destinations, a permanent drawer wastes screen real estate.
 *
 * The five top-level destinations — Feed, Search, Notifications, Chats,
 * You — are registered via the `@MainShell`-qualified
 * `EntryProviderInstaller` set bound from `:feature:*:impl` modules.
 * The Notifications tab passes a non-null lambda to `NavigationSuiteItem`'s
 * built-in `badge` slot when the `NotificationsUnreadCountStore`
 * (`:feature:notifications:impl`) reports a non-zero count, so the
 * unread count from the foregrounded polling observer surfaces on the
 * navigation chrome (bottom bar at compact widths, rail at medium /
 * expanded) without any per-screen wiring.
 *
 * Per-tab back-stack state lives in `MainShellNavState`, created via
 * `rememberMainShellNavState(...)` in this composable's body. The state
 * is exposed to descendant Composables via [LocalMainShellNavState] so
 * tab-internal navigation can flow through the MVI `UiEffect.Navigate`
 * pattern without VMs ever touching the navigator (see the change
 * `add-adaptive-navigation-shell` design doc decision D2).
 *
 * The inner `NavDisplay` is supplied a `ListDetailSceneStrategy`. On
 * compact widths the strategy passes through to the existing single-pane
 * scene; on medium/expanded widths, entries marked with
 * `ListDetailSceneStrategy.listPane{}` metadata render in the left pane
 * with their `detailPlaceholder` (or the next `detailPane()` entry on the
 * stack) in the right pane. Entries with no metadata render full-screen
 * regardless of width — the strategy is opt-in per entry. See the
 * `adopt-list-detail-scene-strategy` change for the full requirement set.
 * In Android XR Full Space, `SpatialWorkspaceSceneStrategy` comes first and
 * puts the list and the detail in two panels instead.
 *
 * Lifecycle: when a session ends, `SessionRouter` replaces the outer
 * `Main` entry with a new one (`Main(session + 1)`), so this composable
 * leaves composition, the `remember`'d `MainShellNavState` is GC'd, and
 * any per-tab residue is discarded. A guest signing in keeps the entry,
 * and the shell with it.
 *
 * @param isCurrent false for a shell that is not on top of the outer stack
 *   but is still composed: one whose `Main` entry has left the stack during
 *   the outer transition, or one under the login overlay. Such a shell gives
 *   up its keyboard shortcuts and focus anchor: two anchored shells each pull
 *   focus back when they lose it, and hand it to each other without end, and
 *   a shell under the overlay would pull focus out of the login screen.
 * @param window which app window this shell is in. The new-account welcome and
 *   the outcome of a finished sign-in action are shown in the main one only.
 * @param pushGuard asked before every push onto a tab's stack; the sign-in
 *   gate turns a guest's push of a private route into sign-in.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun MainShell(
    modifier: Modifier = Modifier,
    isCurrent: Boolean = true,
    window: AppWindow = AppWindow.Main,
    pushGuard: PushGuard = PushGuard.AllowAll,
) {
    val context = LocalContext.current
    val entryPoint =
        remember(context) {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                NavigationEntryPoint::class.java,
            )
        }
    val installers = remember(entryPoint) { entryPoint.mainShellEntryProviderInstallers() }
    // Remembered so the per-tab `rememberDecoratedNavEntries` calls below see a stable
    // provider instead of a fresh lambda on every recomposition.
    val mainShellEntryProvider =
        remember(installers) {
            entryProvider<NavKey> { installers.forEach { installer -> installer() } }
        }
    val windowEntryPoint = rememberWindowEntryPoint()
    val deepLinkRouter = remember(windowEntryPoint) { windowEntryPoint.deepLinkRouter() }
    val analytics = remember(entryPoint) { entryPoint.analyticsClient() }
    val notificationsUnreadCountStore =
        remember(entryPoint) { entryPoint.notificationsUnreadCountStore() }
    val autoplayPolicy = remember(entryPoint) { entryPoint.autoplayPolicy() }

    // The shell is composed for guests too. A guest sees the same five
    // destinations; private entries show the sign-in prompt in place (see
    // GuestEntryGate), and the session-only work below (badges, the new-account
    // welcome) waits for a session.
    val sessionStateProvider = remember(entryPoint) { entryPoint.sessionStateProvider() }
    val sessionState by sessionStateProvider.state.collectAsStateWithLifecycle()
    val isSignedIn = sessionState is SessionState.SignedIn
    // A shell that has had a session never turns back into a guest's. Signing
    // out, or a session expiring, gives the reader a fresh shell (see
    // SessionRouter); this one stays composed while it fades out, and must
    // keep showing what it showed rather than flash the sign-in prompt and
    // log it as shown.
    var hadSession by remember { mutableStateOf(false) }
    LaunchedEffect(isSignedIn) { if (isSignedIn) hadSession = true }
    val isGuest = !hadSession && sessionState is SessionState.SignedOut
    val guestEntryGate = remember(isGuest) { GuestEntryGate(isGuest) }

    // Provided as an ambient below. `true` until the first emission, matching
    // the policy's own default and the behaviour before the setting existed, so
    // no cold start flashes a frozen feed at anyone who never changed it.
    val gifAutoplayEnabled by
        autoplayPolicy.gifAutoplayEnabled.collectAsStateWithLifecycle(initialValue = true)

    // Unread-count badge source. The store is populated by
    // `NotificationsPollingObserver` (a `ProcessLifecycleOwner`-scoped
    // observer wired in `NubecitaApplication.onCreate`) while the app is
    // foregrounded. `collectAsStateWithLifecycle` releases the collector
    // when MainShell leaves composition (e.g. on logout's outer
    // Navigator transition to Login) so the badge doesn't keep an
    // extra reference to the store across the auth-state boundary.
    val notificationsUnreadCount by
        notificationsUnreadCountStore.unreadCount.collectAsStateWithLifecycle()

    // Chats unread-DM badge source — same pattern as the notifications store,
    // populated by `ChatsUnreadPollingObserver` (foreground-only).
    val chatsUnreadCountStore =
        remember(entryPoint) { entryPoint.chatsUnreadCountStore() }
    val chatsUnreadCount by
        chatsUnreadCountStore.unreadCount.collectAsStateWithLifecycle()

    val mainShellNavState =
        rememberMainShellNavState(
            startRoute = Feed,
            topLevelRoutes = TopLevelDestinations.map { it.key },
            pushGuard = pushGuard,
        )

    // Drain deep-link targets resolved by `MainActivity.handleIntent` onto
    // the inner back stack. The router is this window's own, with a buffered
    // Channel, so a cold-start intent published before MainShell entered
    // composition is held until this collector subscribes — same shape as
    // `OAuthRedirectBroker` for the login path. ViewModels cannot reach
    // the nav state holder (per the MVI conventions in CLAUDE.md), so the
    // Activity-to-shell handoff goes through this router rather than a
    // direct `add(...)` call from `MainActivity`. See nubecita-kf6k.4 for
    // the design decision.
    val appNavigator = LocalAppNavigator.current
    LaunchedEffect(deepLinkRouter, mainShellNavState, appNavigator) {
        deepLinkRouter.pendingDeepLinks.collect { target ->
            // A window opened on a photo: the viewer goes over the shell, not into it.
            if (target is MediaViewerRoute) appNavigator.goTo(target) else mainShellNavState.add(target)
        }
    }

    // The one-time welcome for an account that follows nobody. The gate decides;
    // the shell pushes, skipping when the route is already on the stack so a
    // re-collected signal can never stack a second copy.
    val newAccountOnboardingGate = remember(entryPoint) { entryPoint.newAccountOnboardingGate() }
    LaunchedEffect(newAccountOnboardingGate, mainShellNavState, isSignedIn, window) {
        // A guest has no account to welcome.
        if (!isSignedIn || window != AppWindow.Main) return@LaunchedEffect
        newAccountOnboardingGate.pushRequests.collect { route ->
            if (route !in mainShellNavState.backStack) mainShellNavState.add(route)
        }
    }

    // Hot SharedFlow that fires `Unit` on bottom-nav tab RE-TAP. Each
    // active tab's screen interprets the re-tap differently (Feed →
    // scroll to top, Search → focus + IME, Profile → scroll to top —
    // see `TabReTapSignal.kt` KDoc for the full consumer list).
    //
    // `extraBufferCapacity = 1` + `BufferOverflow.DROP_OLDEST` means
    // `tryEmit` always succeeds (no rendezvous semantics): if a tap fires
    // while the collector's lambda is mid-suspend (e.g. running an
    // animateScrollToItem from a previous emission), the new emission
    // buffers; rapid double-taps collapse into a single action
    // (DROP_OLDEST keeps the most recent). With pure replay=0+buffer=0
    // (rendezvous), `tryEmit` returns false during the brief
    // LaunchedEffect-restart window and the user's tap is silently
    // dropped.
    //
    // The asSharedFlow() wrapper is `remember`-d so the CompositionLocal
    // value is stable across recompositions and feature LaunchedEffects
    // keyed on the SharedFlow don't restart unnecessarily.
    val tabReTapSignal =
        remember {
            MutableSharedFlow<Unit>(
                replay = 0,
                extraBufferCapacity = 1,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        }
    val readOnlyTabReTapSignal = remember(tabReTapSignal) { tabReTapSignal.asSharedFlow() }

    // Posts the composer handed off send from `OutgoingPostStore` after the
    // composer has closed. The feed and profile show a failed post's card with
    // Retry / Discard, but a reply sent from elsewhere (post detail, the video
    // comments) may not be on screen, so every failure also gets a shell
    // snackbar with Retry. A failed thread is one failure, however many posts it
    // has. Each failure is reported once; a retried thread that fails again is
    // reported again.
    val outgoingPostStore = remember(entryPoint) { entryPoint.outgoingPostStore() }
    val shellSnackbarHostState = remember { SnackbarHostState() }
    // rememberUpdatedState: the effect below outlives a locale change, so it
    // reads the current copy at show time instead of the copy at launch.
    val sendFailedMessage by rememberUpdatedState(stringResource(R.string.main_shell_send_failed))
    val retryLabel by rememberUpdatedState(stringResource(R.string.main_shell_send_retry))
    LaunchedEffect(outgoingPostStore, shellSnackbarHostState) {
        val reported =
            outgoingPostStore.posts.value
                .failedThreadIds()
                .toMutableSet()
        outgoingPostStore.posts.collect { posts ->
            val failed = posts.failedThreadIds()
            reported.retainAll(failed)
            (failed - reported).forEach { threadId ->
                reported += threadId
                // Retrying any entry retries the whole thread.
                val localId = posts.first { it.threadId == threadId }.localId
                launch {
                    val result =
                        shellSnackbarHostState.showSnackbar(
                            message = sendFailedMessage,
                            actionLabel = retryLabel,
                            duration = SnackbarDuration.Long,
                        )
                    if (result == SnackbarResult.ActionPerformed) outgoingPostStore.retry(localId)
                }
            }
        }
    }

    // A like, repost, bookmark or follow a guest tapped is written once they
    // sign in. If that write fails, the change is already rolled back, so say
    // so: nothing on screen would show it.
    val resumedActionRunner = remember(entryPoint) { entryPoint.resumedActionRunner() }
    val resumeFailedMessage by rememberUpdatedState(stringResource(R.string.main_shell_resume_failed))
    LaunchedEffect(resumedActionRunner, shellSnackbarHostState, window) {
        // The window that signed the reader in; each failure reaches one collector.
        if (window != AppWindow.Main) return@LaunchedEffect
        resumedActionRunner.failures.collect {
            launch { shellSnackbarHostState.showSnackbar(message = resumeFailedMessage) }
        }
    }

    // Shared between the scene strategy below and the bar/rail selector
    // further down — both need the same window-class signal.
    val adaptiveInfo = currentWindowAdaptiveInfoV2()

    // The default `calculatePaneScaffoldDirective` only enables two-pane
    // layout at Expanded widths (≥840dp). Bluesky/X/Threads convention —
    // and what design.md predicts — is two-pane at Medium widths (≥600dp,
    // i.e. tablet portrait) too, so use the explicit
    // `…WithTwoPanesOnMediumWidth` directive variant.
    //
    // Override `defaultPanePreferredWidth`: the M3 default of 360dp is too
    // narrow on tablets — the Profile screen's pill-tabs row wraps
    // "Replies" to two lines. 412dp at Medium and 440dp at Expanded gives
    // the list-pane chrome room to breathe while leaving sensible room
    // for the detail pane.
    //
    // An Android XR panel is just another window here: its size class tracks the
    // panel's live dp size, so a wide spatial panel gets two panes and a narrow one
    // gets one, with no XR-specific override.
    val listDetailDirective = calculateListDetailDirective(adaptiveInfo)
    // Where the list/detail divider may rest, and where it starts. Without
    // anchors the divider stops anywhere, so either pane could be dragged down
    // to nothing; with them it snaps to a minimum list width, an even split, or
    // a minimum detail width. The state is saveable, and a folded foldable
    // keeps its unfolded anchors, so the chosen anchor survives a tab switch,
    // a fold and process death (nubecita-e895).
    val windowWidth =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    // A device held like a book has its divider: the fold.
    val splitsAtHinge = panesSplitAtHinge(adaptiveInfo.windowPosture, windowWidth, LocalDensity.current)
    val paneExpansionState = rememberListDetailPaneExpansionState(windowWidth, splitsAtHinge)
    // Adaptive dialog overlay: any entry tagged with `adaptiveDialog()` metadata
    // (e.g. EditProfile) renders as a centered Dialog at Medium / Expanded and
    // full-screen at Compact. Listed BEFORE the list-detail strategy below —
    // overlay scene strategies must come first (they decline on Compact and
    // fall through to the single-pane scene).
    val dialogStrategy = rememberAdaptiveDialogSceneStrategy<NavKey>()
    // Adaptive sheet overlay: an entry tagged with `adaptiveSheet()` (the live
    // card) is drawn over the screen it was opened from, as a bottom sheet below
    // 840dp and a dialog from 840dp. Also an overlay strategy, so it is listed
    // before the list-detail one too.
    val sheetStrategy = rememberAdaptiveSheetSceneStrategy<NavKey>()
    val sceneStrategy =
        rememberListDetailSceneStrategy<NavKey>(
            directive = listDetailDirective,
            // SPIKE (nubecita-wye2): override the default
            // PopUntilScaffoldValueChange. With the default, a pushed sub-route
            // that does not change the scaffold's pane configuration makes the
            // scene's calculateOnBackResult() fall to (previousScaffoldValue =
            // null, previousEntries = emptyList()), which DISABLES both the
            // scene's internal NavigationBackHandler and NavDisplay's outer one
            // — so system back exited the app (nubecita-y61s). PopLatest treats
            // every back as "pop one entry", keeping previousScaffoldValue
            // non-null so the scene's own handler fires onBack() exactly once.
            backNavigationBehavior = BackNavigationBehavior.PopLatest,
            // User-draggable divider between list and detail panes, snapping
            // to the anchors above. Visual handle follows the M3 sample: a
            // `VerticalDragHandle` with `paneExpansionDraggable` wiring the
            // touch target to the expansion state.
            paneExpansionState = paneExpansionState,
            paneExpansionDragHandle = if (splitsAtHinge) null else ListDetailDragHandle,
        )

    // Default `calculateFromAdaptiveInfo` returns:
    //  - `NavigationBar` at compact widths — the legacy 80dp Material 3
    //    navigation bar. We swap to the M3 Expressive `ShortNavigationBarCompact`
    //    (~64dp, what Play Store and most modern M3 apps use). The
    //    expressive theme is already wired in `:designsystem/Theme.kt`,
    //    so this is the consistent default for our phone-first social
    //    client.
    //  - `NavigationDrawer` at expanded widths on some form factors.
    //    With only five destinations, a permanent drawer is overkill —
    //    collapse to rail in that case.
    //  - `NavigationBar` also for a short window at least 600dp wide (a phone
    //    in landscape); there the rail replaces it, except in tabletop
    //    posture. All of it is decided in `navigationSuiteLayoutType`.
    val activeKey = mainShellNavState.backStack.lastOrNull()

    // Manual screen_view for the inner NavDisplay. The flattened back
    // stack's top is the visible destination (tab home or pushed sub-route);
    // TrackScreenViews maps it to a stable AnalyticsScreen and de-dupes.
    TrackScreenViews(topRoute = activeKey, analytics = analytics)
    val visibleScreen = remember(windowEntryPoint) { windowEntryPoint.visibleScreen() }
    // Applied with the composition, before any effect below it launches, so a
    // prompt that reports itself this frame already sees the new visit.
    SideEffect { visibleScreen.onShellTop(activeKey) }

    val isTopLevel =
        remember(activeKey) {
            activeKey in TopLevelDestinations.map { it.key }
        }
    val defaultLayoutType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(adaptiveInfo)
    // In Picture-in-Picture the window is a tiny floating video — the navigation
    // suite must collapse entirely (design D5/q5ge.6), regardless of width class.
    val isInPip by rememberIsInPipMode()
    // On XR the items always render in SpatialScaffold's vertical capsule, so a
    // narrow panel must still get rail-style items, never bar-style ones.
    val spatialEnvironment = rememberSpatialSessionEnvironment()
    val isXr = spatialEnvironment.isXr
    val isSpatialUiEnabled = spatialEnvironment.isSpatialUiEnabled
    // Whether a sub-route sits in the detail pane with its list still on screen, read
    // from what the list-detail scene is built from: the active tab's segment of the
    // stack (the slice `ActiveTabScopedSceneStrategy` hands it), each entry's pane
    // metadata, and the same directive. In Full Space the list has its own panel beside
    // every route of the tab, so the other tabs always stay reachable there.
    val backStackKeys = mainShellNavState.backStack.toList()
    val activeTabKey = mainShellNavState.topLevelKey
    val isListPaneBeside =
        remember(backStackKeys, activeTabKey, mainShellEntryProvider, listDetailDirective, isSpatialUiEnabled) {
            val root = backStackKeys.lastIndexOf(activeTabKey)
            val segment = if (root >= 0) backStackKeys.subList(root, backStackKeys.size) else backStackKeys
            val paneRoles = segment.map { listDetailPaneRole(mainShellEntryProvider(it).metadata) }
            if (isSpatialUiEnabled) {
                workspaceListIndex(paneRoles) != null
            } else {
                isListPaneBesideDetail(
                    paneRoles = paneRoles,
                    maxHorizontalPartitions = listDetailDirective.maxHorizontalPartitions,
                    maxVerticalPartitions = listDetailDirective.maxVerticalPartitions,
                )
            }
        }
    val layoutType =
        navigationSuiteLayoutType(
            defaultLayoutType = defaultLayoutType,
            isTopLevel = isTopLevel,
            isListPaneBeside = isListPaneBeside,
            isInPip = isInPip,
            isXr = isXr,
            isWideWindow = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND),
            isTabletop = adaptiveInfo.windowPosture.isTabletop,
        )

    val onTabClick: (NavKey) -> Unit = { tapped ->
        // Re-tap on the active tab fires the generic tab-re-tap
        // signal. Each tab's screen interprets it: Feed/Profile
        // scroll their list to top, Search focuses the EditText
        // and opens the IME. Switching tabs navigates as before
        // — the destination tab comes back exactly as it was left
        // (stack, ViewModels, scroll position) because every tab's
        // entries stay decorated while off screen; see
        // `MainShellNavState.rememberDecoratedEntries`.
        // `mainShellNavState.topLevelKey` resolves the post-
        // mutation active tab so a rapid double-tap during a tab
        // switch animation behaves correctly (per the change's
        // design Decision 3).
        if (tapped == mainShellNavState.topLevelKey) {
            tabReTapSignal.tryEmit(Unit)
        } else {
            mainShellNavState.addTopLevel(tapped)
        }
    }

    // Hardware keyboard shortcuts (nubecita-h6kf.7): Ctrl+1-5 switch tabs, Ctrl+N
    // composes, / opens Search with its field focused. The shell is the focus anchor
    // of last resort, so these work before the user has focused anything; the feed
    // list anchors itself on top of it. Inert on touch-only devices. Post shortcuts
    // (j / k / r / l) live on PostCard.
    val hasHardwareKeyboard = rememberHasHardwareKeyboard()
    val focusAnchors = remember { KeyboardFocusAnchors() }
    var pendingSearchFocus by remember { mutableStateOf(false) }
    LaunchedEffect(pendingSearchFocus) {
        if (!pendingSearchFocus) return@LaunchedEffect
        // The re-tap signal has no replay, so wait for the Search screen to subscribe:
        // two frames let the old tab's collector finish cancelling and the new one start.
        withFrameNanos { }
        withFrameNanos { }
        withTimeoutOrNull(SEARCH_FOCUS_TIMEOUT_MS) { tabReTapSignal.subscriptionCount.first { it > 0 } }
        tabReTapSignal.tryEmit(Unit)
        pendingSearchFocus = false
    }
    val currentOnTabClick by rememberUpdatedState(onTabClick)
    val onShortcut: (KeyEvent) -> Boolean = { event ->
        val tab = TAB_KEYS.indexOfFirst { event.isCtrlPress(it) }
        when {
            tab >= 0 -> {
                TopLevelDestinations.getOrNull(tab)?.let { currentOnTabClick(it.key) }
                true
            }
            event.isCtrlPress(Key.N) -> {
                mainShellNavState.add(ComposerRoute())
                true
            }
            event.isPlainPress(Key.Slash) -> {
                if (mainShellNavState.topLevelKey == Search) {
                    tabReTapSignal.tryEmit(Unit)
                } else {
                    mainShellNavState.addTopLevel(Search)
                    pendingSearchFocus = true
                }
                true
            }
            else -> false
        }
    }
    // Full Space only: its list panel is a window of its own and gets the shortcuts through this.
    val workspace = rememberSpatialWorkspaceState(onShortcut)
    val keyboardShortcuts =
        if (!hasHardwareKeyboard || !isCurrent) {
            Modifier
        } else {
            // When nothing in the shell holds focus any more, hand it back to the newest
            // anchor (the feed list when one is showing, else the shell itself).
            Modifier
                .workspacePanelKeys(workspace, WorkspacePanel.Main, focusAnchors)
                .keyboardFocusAnchor(enabled = true, anchors = focusAnchors)
                .onKeyEvent(onShortcut)
        }

    CompositionLocalProvider(
        LocalMainShellNavState provides mainShellNavState,
        LocalTabReTapSignal provides readOnlyTabReTapSignal,
        LocalGifAutoplayEnabled provides gifAutoplayEnabled,
        // Only with a hardware keyboard: PostCard and the feed list read this static local
        // (not LocalConfiguration) to decide whether to set up shortcuts at all, so a
        // configuration change, e.g. each step of an XR panel resize, does not recompose
        // every card.
        LocalKeyboardFocusAnchors provides if (hasHardwareKeyboard && isCurrent) focusAnchors else null,
        LocalWindowInfo provides if (isXr) rememberWorkspacePanelWindowInfo(workspace, WorkspacePanel.Main) else LocalWindowInfo.current,
        // Raycast / pinch targets for dense inline actions (post action row) on XR;
        // touch devices keep Compose's built-in 48dp touch extension.
        LocalSpatialMinimumTargetSize provides if (isXr) SpatialMinimumTargetSize else Dp.Unspecified,
    ) {
        MainShellChrome(
            activeKey = mainShellNavState.topLevelKey,
            // No badges for a guest, even if a store still holds the ended session's count.
            notificationsUnreadCount = if (isSignedIn) notificationsUnreadCount else 0,
            chatsUnreadCount = if (isSignedIn) chatsUnreadCount else 0,
            onTabClick = onTabClick,
            layoutType = layoutType,
            modifier = modifier.then(keyboardShortcuts),
            workspace = workspace,
            // XR keeps its own capsule items whatever the panel's height.
            isCompactHeight = !isXr && !adaptiveInfo.windowSizeClass.isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND),
        ) {
            // The inner `NavDisplay` is deliberately NOT wrapped in a `key(...)` on the pane
            // count. `MainActivity` handles rotation and fold via `configChanges` (no Activity
            // recreation — required for PiP), so a one-pane ↔ two-pane crossing happens inside
            // this composition and entry state simply carries across it.
            //
            // A `key(isTwoPane)` used to sit here as a workaround for nubecita-bm14: on
            // adaptive-navigation3 1.3.0-rc01 the collapsed two-pane scene was not disposed and
            // left the Feed list pinned at the old list-pane width. Re-keying discarded the
            // stale scene, but it also disposed the entry decorators, and the ViewModel
            // decorator clears every store when it leaves composition — so each fold, unfold
            // or boundary-crossing rotation rebuilt every screen from scratch (nubecita-owmt.3).
            // On adaptive-navigation3 1.3.0 / navigation3 1.2.1 the stale scene no longer
            // reproduces (fold and rotation round trips leave the list at full width and
            // scrolling), so the workaround is gone. If bm14 ever resurfaces, do not bring the
            // key back around the decorators.
            Box(modifier = Modifier.fillMaxSize()) {
                // Decorate every tab's stack, not just the displayed one, so a tab's
                // ViewModels and saved state survive while the user is on another tab
                // (nubecita-owmt.2) — see `MainShellNavState.rememberDecoratedEntries`.
                //
                // SceneSetupNavEntryDecorator is internal in nav3-ui — NavDisplay applies
                // it itself. Supply only the public decorators required for hiltViewModel()
                // and saved state to work inside NavEntries, plus the detail-pane focus
                // decorator (nubecita-5j0u). The first decorator is the outermost; the
                // focus one is last so it wraps only the entry's content and stays inside
                // the saved-state and ViewModel scopes, which it does not touch.
                val entries =
                    mainShellNavState.rememberDecoratedEntries(
                        entryProvider = mainShellEntryProvider,
                        entryDecorators = {
                            listOf(
                                rememberSaveableStateHolderNavEntryDecorator(),
                                rememberViewModelStoreNavEntryDecorator(),
                                rememberDetailPaneFocusNavEntryDecorator(),
                                rememberOnePageNavEntryDecorator(),
                            )
                        },
                        contentGate = guestEntryGate,
                    )
                val companion =
                    rememberCompanionPanel(
                        isAvailable = isSpatialUiEnabled && !isGuest && canShowCompanionPanel(),
                        activeTabKey = activeTabKey,
                        preference = remember(entryPoint) { entryPoint.companionPanelPreference() },
                        pinnedFeedsRepository = remember(entryPoint) { entryPoint.pinnedFeedsRepository() },
                        entryProvider = mainShellEntryProvider,
                    )
                // Gives routes the width a full-screen route gets (the window minus the
                // rail), so a screen can tell full-screen from the dialog card. Wraps only
                // the NavDisplay; it must not re-key it (see the decorators above).
                NavHostWidthProvider(modifier = Modifier.fillMaxSize()) {
                    NavDisplay(
                        entries = entries,
                        onBack = { mainShellNavState.removeLast() },
                        // The list-detail strategy is scoped to the active tab's segment
                        // so a tab switch doesn't render the previous tab's detail entry
                        // next to the new tab's list (nubecita-xqp7 / nubecita-s1f3).
                        // The overlay (dialog and sheet) strategies stay first. The workspace
                        // strategy only applies in Full Space on XR.
                        sceneStrategies =
                            listOf(
                                dialogStrategy,
                                sheetStrategy,
                                SpatialWorkspaceSceneStrategy(isSpatialUiEnabled, workspace, companion) {
                                    mainShellNavState.topLevelKey
                                },
                                ActiveTabScopedSceneStrategy(sceneStrategy) {
                                    mainShellNavState.topLevelKey
                                },
                            ),
                    )
                }
                SnackbarHost(
                    hostState = shellSnackbarHostState,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .imePadding(),
                )
            }
        }
    }
}

/**
 * Hilt-free chrome wrapper isolated from `MainShell` so previews and
 * screenshot tests can exercise the bar/rail swap, selected-state
 * indicators, and badge overlay without standing up an entry-point or
 * a back stack.
 *
 * @param activeKey The currently selected top-level destination's [NavKey].
 *   Drives which item renders in selected (filled icon) state.
 * @param notificationsUnreadCount The current unread-count from
 *   `NotificationsUnreadCountStore`. Drives the `Badge` lambda passed to
 *   `NavigationSuiteItem`'s `badge` slot on the Notifications tab — the
 *   slot lambda is null (no badge rendered) when the count is zero,
 *   renders the digit verbatim for 1–99, and clamps to "99+" via the
 *   [formatUnreadCount] helper beyond that. Passed as a plain `Int` so
 *   previews can sweep each rendering threshold without touching Hilt
 *   or the store.
 * @param chatsUnreadCount The aggregate unread-DM count from
 *   `ChatsUnreadCountStore`. Drives the Chats tab's `Badge` slot with the
 *   same 0 / 1–99 / 99+ rules as [notificationsUnreadCount]; plain `Int`
 *   for preview sweeps.
 * @param onTabClick Invoked when the user taps a navigation item.
 * @param layoutType Forces a specific [NavigationSuiteType]. Production
 *   callers compute this from `currentWindowAdaptiveInfoV2()`; previews and
 *   tests pass a fixed value to assert each layout independently.
 * @param isCompactHeight The window is under 480dp tall (a phone in landscape, a
 *   short desktop window). A rail there gets 48dp items instead of 56dp, so its five
 *   destinations fit a 360dp-tall window with nothing clipped; taller windows are
 *   unchanged.
 * @param content The inner content rendered alongside the bar/rail —
 *   typically the inner `NavDisplay`.
 */
@Composable
internal fun MainShellChrome(
    activeKey: NavKey,
    notificationsUnreadCount: Int,
    onTabClick: (NavKey) -> Unit,
    layoutType: NavigationSuiteType,
    modifier: Modifier = Modifier,
    // Defaulted (ktlint param-order puts defaults after the modifier) so the
    // existing chrome/list-detail screenshot fixtures — which only exercise the
    // Notifications badge + layouts — don't all need updating; the dedicated
    // chats-badge screenshot passes a non-zero value explicitly.
    chatsUnreadCount: Int = 0,
    isCompactHeight: Boolean = false,
    workspace: SpatialWorkspaceState? = null,
    content: @Composable () -> Unit,
) {
    val itemModifier =
        if (isCompactHeight && layoutType == NavigationSuiteType.NavigationRail) {
            Modifier.height(CompactHeightRailItemHeight)
        } else {
            Modifier
        }
    // Use the `navigationItems` / `navigationSuiteType` overload (not the
    // older `navigationSuiteItems` / `layoutType` one). The M3 1.5.0-alpha19
    // library itself recommends this — see NavigationSuiteScaffold.kt:274
    // ("It is recommended to use the NavigationSuiteScaffold function with
    // the navigationItems param that accepts NavigationSuiteItems instead
    // of this one"). The recommended overload internally applies
    // `navigationSuiteScaffoldConsumeWindowInsets` (NavigationSuiteScaffold.kt:1521)
    // which correctly consumes the bottom system inset for
    // `ShortNavigationBarCompact` / `ShortNavigationBarMedium`; the older
    // overload's inline switch misses those variants and leaves child
    // Scaffolds anchoring FABs above the system inset rather than above
    // the visually-rendered bar (creating a ~32dp gap).
    SpatialScaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        navigationSuiteType = layoutType,
        workspace = workspace,
        navigationItems = {
            TopLevelDestinations.forEach { destination ->
                val isSelected = activeKey == destination.key
                // Use NavigationSuiteItem's built-in `badge` slot (M3
                // 1.5.0-alpha20+) rather than wrapping the icon in
                // `BadgedBox` manually. The library positions the badge
                // correctly for each NavigationSuiteType (compact bar vs
                // medium rail vs expanded rail), which a hand-rolled
                // BadgedBox doesn't track.
                // `clearAndSetSemantics` replaces the bare count Text ("99+")
                // with the full plurals string so TalkBack reads e.g. "5 unread
                // notifications" — merged into the item it becomes
                // "Notifications, 5 unread notifications, selected". The visual
                // still shows the capped count via `formatUnreadCount`; the a11y
                // string uses the true count.
                val badge: @Composable (() -> Unit)? =
                    when {
                        destination.key == NotificationsTab && notificationsUnreadCount > 0 -> {
                            {
                                val unreadDescription =
                                    pluralStringResource(
                                        R.plurals.notifications_unread,
                                        notificationsUnreadCount,
                                        notificationsUnreadCount,
                                    )
                                Badge(
                                    modifier =
                                        Modifier.clearAndSetSemantics {
                                            contentDescription = unreadDescription
                                        },
                                ) {
                                    Text(text = formatUnreadCount(notificationsUnreadCount))
                                }
                            }
                        }
                        destination.key == Chats && chatsUnreadCount > 0 -> {
                            {
                                val unreadDescription =
                                    pluralStringResource(
                                        R.plurals.chats_unread,
                                        chatsUnreadCount,
                                        chatsUnreadCount,
                                    )
                                Badge(
                                    modifier =
                                        Modifier.clearAndSetSemantics {
                                            contentDescription = unreadDescription
                                        },
                                ) {
                                    Text(text = formatUnreadCount(chatsUnreadCount))
                                }
                            }
                        }
                        else -> null
                    }
                NavigationSuiteItem(
                    navigationSuiteType = layoutType,
                    modifier = itemModifier,
                    selected = isSelected,
                    onClick = { onTabClick(destination.key) },
                    icon = {
                        NubecitaIcon(
                            name = destination.iconName,
                            // Labels are hidden (icon-only bar — the localized
                            // names, especially "Notifications", are too wide), so
                            // the icon now carries the destination's accessible
                            // name. NavigationSuiteItem merges descendants, so this
                            // becomes the item's TalkBack label; the `selected` flag
                            // above still contributes the Tab role + selected state.
                            contentDescription = stringResource(destination.labelRes),
                            filled = isSelected,
                        )
                    },
                    badge = badge,
                    // `label = null` → icon-only. The accessible name moves to the
                    // icon's `contentDescription` above; visible text is dropped.
                    label = null,
                )
            }
        },
        content = content,
    )
}

/**
 * Format an unread count for the bottom-nav `Badge`. Caps at `"99+"`
 * per the Material Design 3 bottom-nav badge convention — three glyphs
 * are the most the badge real estate can fit without pushing the icon
 * off-center. Compose's `Badge` / `BadgedBox` do NOT truncate the
 * inner Text on their own; this helper is the sole source of the cap,
 * which keeps the preview matrix's 1 / 9 / 99 / 100+ sweep
 * deterministic across baseline regeneration.
 */
private fun formatUnreadCount(count: Int): String =
    if (count > NOTIFICATIONS_BADGE_OVERFLOW) {
        "$NOTIFICATIONS_BADGE_OVERFLOW+"
    } else {
        count.toString()
    }

private const val NOTIFICATIONS_BADGE_OVERFLOW = 99

/**
 * A rail item's height in a compact-height window: still a 48dp target, with the
 * 32dp indicator centred in it, 8dp shorter than the rail's 56dp default. Five of
 * them, with the rail's own 16dp above and 4dp gaps and padding, take 276dp.
 */
private val CompactHeightRailItemHeight = 48.dp

internal data class TopLevelDestination(
    val key: NavKey,
    val iconName: NubecitaIconName,
    val labelRes: Int,
)

/**
 * The five top-level destinations rendered in the navigation suite, in
 * display order (Feed first, You last). Order is load-bearing: the inner
 * `NavDisplay`'s flattened back stack is computed using Feed as the start
 * route per the recipe's "exit through home" rule, and the
 * `NavigationSuiteScaffold` items render in iteration order.
 *
 * Notifications sits between Search and Chats per Bluesky's official
 * layout (see openspec change `add-feature-notifications` design D7) —
 * splitting the discovery surfaces (Feed, Search) on the left from the
 * personal-activity surfaces (Notifications, Chats, You) on the right.
 */
internal val TopLevelDestinations: List<TopLevelDestination> =
    listOf(
        TopLevelDestination(
            key = Feed,
            iconName = NubecitaIconName.Home,
            labelRes = R.string.main_shell_tab_feed,
        ),
        TopLevelDestination(
            key = Search,
            iconName = NubecitaIconName.Search,
            labelRes = R.string.main_shell_tab_search,
        ),
        TopLevelDestination(
            key = NotificationsTab,
            iconName = NubecitaIconName.Notifications,
            labelRes = R.string.main_shell_tab_notifications,
        ),
        TopLevelDestination(
            key = Chats,
            iconName = NubecitaIconName.ChatBubble,
            labelRes = R.string.main_shell_tab_chats,
        ),
        TopLevelDestination(
            key = Profile(handle = null),
            iconName = NubecitaIconName.Person,
            labelRes = R.string.main_shell_tab_you,
        ),
    )

/**
 * Calculates the [PaneScaffoldDirective] for the list-detail scene strategy.
 *
 * - Compact (< 600dp): single pane.
 * - Medium (600dp-840dp): dual pane with 412dp list pane (foldables unfolded / portrait tablet).
 * - Expanded (>= 840dp): dual pane with 440dp list pane (landscape tablet).
 *
 * Applies unchanged to Android XR panels, whose window size class follows the
 * user's freeform resizing.
 *
 * Turns the scaffold's own auto-focus off (`shouldAutoFocusCurrentDestination = false`)
 * because it also fires in touch mode and opens the IME on the Search tab after a fold,
 * unfold or rotation (nubecita-uapw). The trade-off: the scaffold no longer moves focus
 * into a newly shown pane at all. The shell's detail-pane focus decorator
 * (`rememberDetailPaneFocusNavEntryDecorator`, nubecita-5j0u) restores that move for
 * keyboard / D-pad input only, and only for `detailPane()` entries, so touch keeps the
 * uapw behaviour and focus is never pushed into a list pane.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun calculateListDetailDirective(adaptiveInfo: WindowAdaptiveInfo): PaneScaffoldDirective {
    val baseDirective = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(adaptiveInfo)
    val widthClass = adaptiveInfo.windowSizeClass
    // Built with the primary constructor, not `copy()`, so auto-focus can be turned off:
    // the scaffold's auto-focus runs whenever it re-enters composition (theme change,
    // rotation, fold) and lands on the Search pill, which expands on focus in touch
    // mode and opens the IME (nubecita-uapw). `copy()` cannot carry the flag in
    // adaptive 1.3.0 (it always rebuilds with it true). Keep every other value from
    // `baseDirective`.
    return PaneScaffoldDirective(
        maxHorizontalPartitions = baseDirective.maxHorizontalPartitions,
        horizontalPartitionSpacerSize = baseDirective.horizontalPartitionSpacerSize,
        maxVerticalPartitions = baseDirective.maxVerticalPartitions,
        verticalPartitionSpacerSize = baseDirective.verticalPartitionSpacerSize,
        defaultPanePreferredWidth =
            when {
                widthClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) -> EXPANDED_LIST_PANE_WIDTH
                widthClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) -> 412.dp
                else -> baseDirective.defaultPanePreferredWidth
            },
        defaultPanePreferredHeight = baseDirective.defaultPanePreferredHeight,
        excludedBounds = baseDirective.excludedBounds,
        shouldAutoFocusCurrentDestination = false,
    )
}

/** The divider the user drags, between the list and detail panes. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val ListDetailDragHandle: @Composable ThreePaneScaffoldScope.(PaneExpansionState) -> Unit = { state ->
    val interactionSource = remember { MutableInteractionSource() }
    VerticalDragHandle(
        modifier =
            Modifier.paneExpansionDraggable(
                state = state,
                minTouchTargetSize = LocalMinimumInteractiveComponentSize.current,
                interactionSource = interactionSource,
            ),
        interactionSource = interactionSource,
    )
}

/**
 * Whether the list and detail panes meet at the fold, as the two pages of a device held
 * like a book, instead of at the user's divider (nubecita-96l4.2.2).
 *
 * Not when the fold is so near an edge of the window that a pane would be squeezed: a
 * freeform window can lie anywhere, and in split screen the fold is the window's edge.
 */
internal fun panesSplitAtHinge(
    posture: Posture,
    windowWidth: Dp,
    density: Density,
): Boolean {
    val hinge = posture.separatingVerticalHingeBounds.singleOrNull() ?: return false
    return with(density) { hinge.left.toDp() >= MIN_PAGE_WIDTH && windowWidth - hinge.right.toDp() >= MIN_PAGE_WIDTH }
}

/** The list/detail divider's resting positions and the one it starts at. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal data class ListDetailPaneExpansion(
    val anchors: List<PaneExpansionAnchor>,
    val initialAnchoredIndex: Int,
)

/**
 * Calculates where the list/detail divider may rest for a window of [windowWidth].
 *
 * - Medium (600dp-840dp): an even split only. Two panes barely fit, so there
 *   is no room for a narrower or wider list.
 * - Expanded, below 1200dp (unfolded foldables, small tablets): minimum list,
 *   even split, minimum detail — starting even. A fixed 440dp list would leave
 *   the detail pane narrower than a phone here.
 * - 1200dp and wider: the same, plus the 440dp list the directive prefers,
 *   which stays the starting point so large tablets keep a wide detail pane.
 * - Compact (< 600dp): every anchor of the rows above, starting even. Nothing is
 *   split at this width, but the expansion state replaces a position that is
 *   missing from the current anchors with this list's starting anchor, for good.
 *   So a folded foldable must keep its unfolded anchors for the user's choice to
 *   survive a fold, and a desktop window resized below 600dp and back must keep
 *   the 440dp list: with only the foldable's anchors here, 440dp became the even
 *   split and the list came back wider (nubecita-3aa1.7). A Medium window or one
 *   below 1200dp offers no 440dp anchor, so a resize through those still settles
 *   on its starting anchor.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun calculateListDetailPaneExpansion(windowWidth: Dp): ListDetailPaneExpansion {
    val even = PaneExpansionAnchor.Proportion(0.5f)
    val minList = PaneExpansionAnchor.Offset.fromStart(MIN_PANE_WIDTH)
    val minDetail = PaneExpansionAnchor.Offset.fromEnd(MIN_PANE_WIDTH)
    val largeAnchors = listOf(minList, PaneExpansionAnchor.Offset.fromStart(EXPANDED_LIST_PANE_WIDTH), even, minDetail)
    return when {
        windowWidth < WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp ->
            ListDetailPaneExpansion(anchors = largeAnchors, initialAnchoredIndex = largeAnchors.indexOf(even))
        windowWidth < WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND.dp ->
            ListDetailPaneExpansion(anchors = listOf(even), initialAnchoredIndex = 0)
        windowWidth < LARGE_WINDOW_WIDTH ->
            ListDetailPaneExpansion(anchors = listOf(minList, even, minDetail), initialAnchoredIndex = 1)
        else -> ListDetailPaneExpansion(anchors = largeAnchors, initialAnchoredIndex = 1)
    }
}

/**
 * The list/detail divider's state for a window of [windowWidth], with the anchors of
 * [calculateListDetailPaneExpansion].
 *
 * Also moves the divider when the window jumps into a band that lacks its anchor.
 * When the anchors change, the expansion state (adaptive-layout 1.3.0,
 * `PaneExpansionState.restore`) swaps a current anchor that is missing from the new
 * list for the new list's starting anchor, but it does that in an effect, after the
 * scaffold has already measured at the new width with the old anchor, and it does not
 * move the divider. The divider then stays where the old anchor put it until the width
 * changes again: a window restored from 1380dp to 700dp kept the 440dp list and left a
 * detail pane about 180dp wide (nubecita-3aa1.7). So when the band change drops the
 * anchor, this waits for the swap and animates to the new anchor. When the anchor is
 * still in the new list it leaves the state alone: the state re-places the divider
 * itself when it measures the new width.
 *
 * With [splitsAtHinge] it is another state, one without a position. The scaffold obeys the
 * expansion state before the directive's `excludedBounds`, so only a state that says
 * nothing lets it put the panes on either side of the fold. The user's own divider position
 * waits in the first state until the device is flattened.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun rememberListDetailPaneExpansionState(
    windowWidth: Dp,
    splitsAtHinge: Boolean = false,
): PaneExpansionState {
    val paneExpansion = remember(windowWidth) { calculateListDetailPaneExpansion(windowWidth) }
    val state =
        rememberPaneExpansionState(
            anchors = paneExpansion.anchors,
            initialAnchoredIndex = paneExpansion.initialAnchoredIndex,
        )
    // Read during the composition that brings the new anchors, so before the state's
    // own effect swaps it. Not observed: a settled drag must not recompose the shell.
    val anchorBeforeChange = remember(paneExpansion) { Snapshot.withoutReadObservation { state.currentAnchor } }
    // Keyed on the band's anchors, so it runs once per band change, not on every resize
    // step. With no move needed it waits, unused, until the next band change cancels it.
    LaunchedEffect(state, paneExpansion) {
        val anchor =
            snapshotFlow { anchorToSettleOn(anchorBeforeChange, state.currentAnchor, paneExpansion.anchors) }
                .filterNotNull()
                .first()
        state.animateTo(anchor)
    }
    val unspecified = rememberPaneExpansionState()
    return if (splitsAtHinge) unspecified else state
}

/**
 * Where the divider must be moved after a band change, or `null` when it needs no move.
 *
 * Only when the band dropped the anchor the divider rested on ([anchorBeforeChange] is
 * not in [anchors]) and the state has since swapped it for one that is
 * ([currentAnchor]). `null` while that swap is pending, and whenever the old anchor is
 * still offered.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun anchorToSettleOn(
    anchorBeforeChange: PaneExpansionAnchor?,
    currentAnchor: PaneExpansionAnchor?,
    anchors: List<PaneExpansionAnchor>,
): PaneExpansionAnchor? {
    if (anchorBeforeChange == null || anchorBeforeChange in anchors) return null
    return currentAnchor?.takeIf { it in anchors }
}

/** Narrowest side of a fold worth a pane of its own. The left one also holds the navigation rail. */
private val MIN_PAGE_WIDTH = 300.dp

/** Narrowest either pane may be dragged to; the M3 default pane width. */
private val MIN_PANE_WIDTH = 360.dp
private val EXPANDED_LIST_PANE_WIDTH = 440.dp
private val LARGE_WINDOW_WIDTH = 1200.dp

/** Ctrl+1 to Ctrl+5 select [TopLevelDestinations] in display order. */
private val TAB_KEYS = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five)

/** How long `/` waits for the Search screen to start listening before giving up. */
private const val SEARCH_FOCUS_TIMEOUT_MS = 1_000L
