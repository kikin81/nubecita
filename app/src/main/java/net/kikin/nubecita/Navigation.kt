package net.kikin.nubecita

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.compose.serialization.serializers.MutableStateSerializer
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.serialization.builtins.nullable
import net.kikin.nubecita.analytics.TrackScreenViews
import net.kikin.nubecita.core.common.navigation.LocalAnimatedVisibilityScope
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalAppWindowOpener
import net.kikin.nubecita.core.common.navigation.LocalGalleryStateSync
import net.kikin.nubecita.core.common.navigation.LocalSharedTransitionScope
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.rememberGalleryStateSync
import net.kikin.nubecita.designsystem.NubecitaPalette
import net.kikin.nubecita.designsystem.component.NubecitaLogomark
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.navigation.AppSignInGate
import net.kikin.nubecita.navigation.NavigationEntryPoint
import net.kikin.nubecita.navigation.PendingSignIn
import net.kikin.nubecita.navigation.WindowEntryPoint
import net.kikin.nubecita.navigation.rememberWindowEntryPoint
import net.kikin.nubecita.shell.MainShell
import net.kikin.nubecita.shell.adaptive.SignInOverlaySceneStrategy
import net.kikin.nubecita.window.AppWindow
import net.kikin.nubecita.window.rememberAppWindowOpener

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainNavigation(
    modifier: Modifier = Modifier,
    window: AppWindow = AppWindow.Main,
) {
    val context = LocalContext.current
    val entryPoint =
        remember(context) {
            EntryPointAccessors.fromApplication(context.applicationContext, NavigationEntryPoint::class.java)
        }
    val windowEntryPoint = rememberWindowEntryPoint()
    val navigator = remember(windowEntryPoint) { windowEntryPoint.navigator() }
    val outerInstallers = remember(entryPoint) { entryPoint.outerEntryProviderInstallers() }
    val analytics = remember(entryPoint) { entryPoint.analyticsClient() }
    val galleryStateSync = rememberGalleryStateSync()
    val signInGate = rememberSignInGate(navigator, entryPoint, windowEntryPoint, window)

    // Manual screen_view for the outer NavDisplay (Splash → Login →
    // Onboarding → Main). Splash and Main map to null — Main delegates to
    // MainShell's inner display, which tracks the real tab / sub-route.
    val outerTop = navigator.backStack.lastOrNull()
    TrackScreenViews(topRoute = outerTop, analytics = analytics)
    val visibleScreen = remember(windowEntryPoint) { windowEntryPoint.visibleScreen() }
    // Applied with the composition, before any effect below it launches, so a
    // prompt that reports itself this frame already sees the new visit.
    SideEffect { visibleScreen.onOuterTop(outerTop) }

    SharedTransitionLayout {
        CompositionLocalProvider(
            LocalAppNavigator provides navigator,
            LocalSharedTransitionScope provides this,
            LocalGalleryStateSync provides galleryStateSync,
            LocalSignInLauncher provides signInGate,
            LocalAppWindowOpener provides rememberAppWindowOpener(),
        ) {
            // A Box, so the sign-in overlay NavDisplay composes after its scenes
            // is drawn above them rather than laid out beside them.
            Box(modifier = modifier.fillMaxSize()) {
                NavDisplay(
                    backStack = navigator.backStack,
                    onBack = { navigator.goBack() },
                    // Login over browsing is an overlay, so the shell beneath stays
                    // composed and keeps its lists through sign-in.
                    sceneStrategies = listOf(signInOverlayStrategy),
                    // SceneSetupNavEntryDecorator is internal in nav3-ui — NavDisplay applies
                    // it itself. We supply the two decorators that are public + required for
                    // hiltViewModel() inside NavEntries to work and for state to survive
                    // recomposition / configuration change.
                    entryDecorators =
                        listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                    entryProvider =
                        entryProvider {
                            // The system SplashScreen API overlays this surface via
                            // setKeepOnScreenCondition while SessionStateProvider is still Loading.
                            // Once the bootstrap resolves, SessionRouter (driven by MainActivity)
                            // replaces it with Main or Onboarding.
                            //
                            // We render the brand cloud here (rather than an empty Box) so the
                            // brief window between the system splash dismissing and the route
                            // swap shows brand identity instead of an empty background.
                            entry<Splash> {
                                // Background is painted by MainActivity's outer Surface
                                // (MaterialTheme.colorScheme.background) — no .background()
                                // here to avoid an extra draw pass on every cold start.
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NubecitaLogomark(
                                        modifier = Modifier.size(96.dp),
                                        tint = NubecitaPalette.LauncherBlue,
                                    )
                                }
                            }
                            entry<Main> { key ->
                                // No `safeDrawingPadding` here — `NavigationSuiteScaffold`
                                // inside `MainShell` consumes the bottom system inset
                                // itself and draws its `surfaceContainer` background
                                // under the gesture-bar / nav-bar region. Wrapping it
                                // in `safeDrawingPadding` carves the inset OUT of the
                                // scaffold's drawable area, leaving the outer
                                // MainActivity Surface (`background` color) bleeding
                                // through behind the gesture pill — exactly the gap
                                // `add-feed-scroll-to-top`'s manual smoke surfaced.
                                // Per the edge-to-edge skill: "DO NOT apply
                                // `safeDrawingPadding` or similar modifiers to the
                                // `NavigationSuiteScaffold` parent. This clips and
                                // prevents an edge-to-edge screen." Per-screen content
                                // inside the inner `NavDisplay` (FeedScreen, etc.)
                                // owns its own inset handling via Scaffold padding.
                                //
                                // `LocalAnimatedVisibilityScope` is provided HERE,
                                // from the OUTER NavDisplay's AnimatedContent — not
                                // from MainShell's inner one. The media viewer is an
                                // `@OuterShell` entry, so the Main → MediaViewer
                                // transition is the OUTER AnimatedContent's. A shared
                                // element only matches when one half's
                                // `boundsAnimation.target` is true and the other's is
                                // false; a post card wired to the inner scope reports
                                // `target = true` throughout (the inner display isn't
                                // transitioning at all), so both halves read as
                                // targets, no match is found, and the transition
                                // silently does not run.
                                CompositionLocalProvider(
                                    LocalAnimatedVisibilityScope provides LocalNavAnimatedContentScope.current,
                                ) {
                                    // Only the shell on top is current. A session ending swaps this
                                    // entry for a new Main while the outer transition still shows
                                    // the old one, and the login overlay keeps this one composed
                                    // beneath it; neither may take keyboard focus.
                                    val isCurrent = navigator.backStack.lastOrNull() == key
                                    MainShell(
                                        modifier = Modifier.coveredUnless(isCurrent),
                                        isCurrent = isCurrent,
                                        window = window,
                                        pushGuard = signInGate,
                                    )
                                }
                            }
                            // `Onboarding`, `Login`, and other outer-shell routes are
                            // registered via `@Provides @IntoSet @OuterShell`
                            // EntryProviderInstaller multibindings in each feature's
                            // :impl module. The set is collected here and applied to
                            // this entryProvider scope.
                            outerInstallers.forEach { installer -> installer() }
                        },
                )
            }
        }
    }
}

/**
 * Creates the sign-in gate, saves its pending action, and keeps it in step
 * with the session and the outer stack: it installs itself as the outer
 * stack's push guard, finishes the pending action once signed in, and drops it
 * when the login screen is closed while still signed out.
 */
@Composable
private fun rememberSignInGate(
    navigator: Navigator,
    entryPoint: NavigationEntryPoint,
    windowEntryPoint: WindowEntryPoint,
    window: AppWindow,
): AppSignInGate {
    val context = LocalContext.current
    val sessionStateProvider = remember(entryPoint) { entryPoint.sessionStateProvider() }
    val deepLinkRouter = remember(windowEntryPoint) { windowEntryPoint.deepLinkRouter() }
    val mainWindowSignIn = remember(entryPoint) { entryPoint.mainWindowSignIn() }
    val resumedActionRunner = remember(entryPoint) { entryPoint.resumedActionRunner() }
    val pending =
        rememberSerializable(serializer = MutableStateSerializer(PendingSignIn.serializer().nullable)) {
            mutableStateOf(null)
        }
    val gate =
        remember(navigator, sessionStateProvider, deepLinkRouter, resumedActionRunner, pending, window) {
            AppSignInGate(
                navigator = navigator,
                deepLinkRouter = deepLinkRouter,
                sessionState = { sessionStateProvider.state.value },
                pending = pending,
                resume = resumedActionRunner::resume,
                analytics = entryPoint.analyticsClient(),
                attribution = entryPoint.signInAttribution(),
                visibleScreen = windowEntryPoint.visibleScreen(),
                signInInMainWindow =
                    if (window == AppWindow.Main) {
                        null
                    } else {
                        { action, trigger ->
                            mainWindowSignIn.ask(action, trigger)
                            context.startActivity(MainActivity.bringToFront(context))
                        }
                    },
            )
        }
    DisposableEffect(navigator, gate) {
        navigator.setPushGuard(gate)
        onDispose { navigator.setPushGuard(null) }
    }
    LaunchedEffect(gate, sessionStateProvider) {
        sessionStateProvider.state.collect(gate::onSessionState)
    }
    if (window == AppWindow.Main) {
        LaunchedEffect(gate, navigator, mainWindowSignIn) {
            // An extra window may have just started this one: SessionRouter puts the shell
            // on the stack first, and Login goes above it.
            snapshotFlow { navigator.backStack.any { it is Main } }.first { it }
            mainWindowSignIn.requests.collect { gate.signInFor(it.action, it.trigger) }
        }
    }
    LaunchedEffect(gate, navigator) {
        snapshotFlow { Login in navigator.backStack }
            .distinctUntilChanged()
            // The first value is where the stack starts, not a change.
            .drop(1)
            .collect { shown -> if (!shown) gate.onLoginClosed() }
    }
    return gate
}

/**
 * Hides a screen from accessibility services and from keyboard focus while
 * something is drawn over it in the same window, as the login overlay is.
 */
private fun Modifier.coveredUnless(isCurrent: Boolean): Modifier =
    if (isCurrent) {
        this
    } else {
        this
            .clearAndSetSemantics {}
            .focusProperties { onEnter = { cancelFocusChange() } }
            .focusGroup()
    }

private val signInOverlayStrategy = SignInOverlaySceneStrategy<NavKey>()
