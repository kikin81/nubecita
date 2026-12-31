package net.kikin.nubecita.window

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.MainNavigation
import net.kikin.nubecita.applyMinimumTopInset
import net.kikin.nubecita.core.auth.SessionEndNotice
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.FullSpaceWindow
import net.kikin.nubecita.core.common.navigation.LocalPipController
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.core.video.PipController
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.WindowPlayback
import net.kikin.nubecita.designsystem.AppTheme
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.resolvesToDark
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.navigation.SessionChange
import net.kikin.nubecita.navigation.SessionRouter
import net.kikin.nubecita.pip.ActivityPipBridge
import net.kikin.nubecita.shell.nubecitaKeyboardShortcutGroups
import net.kikin.nubecita.theme.AppThemeState
import timber.log.Timber
import javax.inject.Inject

/** Which of the app's windows an activity is. */
enum class AppWindow {
    /**
     * `MainActivity`: the window the launcher opens. Every intent from outside goes to it, and
     * it alone signs in, updates the app and asks for permissions.
     */
    Main,

    /** `WindowActivity`: opened with "Open in new window" or the system's button, any number of times. */
    Extra,
}

/**
 * What every window of the app does: the theme, the two shells, keyboard shortcuts,
 * picture-in-picture, and keeping its own back stack in step with the shared session.
 */
abstract class AppWindowActivity :
    ComponentActivity(),
    FullSpaceWindow {
    @Inject
    lateinit var sessionStateProvider: SessionStateProvider

    @Inject
    lateinit var reviewManager: ReviewManager

    @Inject
    lateinit var navigator: Navigator

    @Inject
    lateinit var deepLinkRouter: DeepLinkRouter

    @Inject
    lateinit var pipController: PipController

    @Inject
    lateinit var sharedVideoPlayer: SharedVideoPlayer

    @Inject
    lateinit var windowPlayback: WindowPlayback

    @Inject
    lateinit var appThemeState: AppThemeState

    @Inject
    lateinit var sessionEndNotice: SessionEndNotice

    protected abstract val appWindow: AppWindow

    /** Whether the reader is past the intro; until then a signed-out window shows it. */
    protected abstract val introSeen: Flow<Boolean>

    /**
     * The Activity-side Picture-in-Picture bridge (design D5). Created in
     * [onCreate] once Hilt has injected [pipController] / [sharedVideoPlayer];
     * the Compose layer reaches it through `LocalPipController`.
     */
    private lateinit var pipBridge: ActivityPipBridge

    final override var isFullSpace = false
        private set

    // Lists the hardware keyboard shortcuts in the system Keyboard Shortcut Helper.
    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += nubecitaKeyboardShortcutGroups(this, hasPanels = isFullSpace)
    }

    /** Runs in [onCreate] with the content set, before the session decides what is on the stack. */
    protected open fun onWindowCreated(savedInstanceState: Bundle?) = Unit

    /** A session was there when the window opened, or has just started. */
    protected open suspend fun onSignedIn(introSeen: Boolean) = Unit

    /** Drawn over the shells, across screen and tab changes. */
    @Composable
    protected open fun BoxScope.Overlay() = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        // installSplashScreen() must run BEFORE super.onCreate so the splash claims the
        // first frame. The keep-on-screen predicate captures `sessionStateProvider`,
        // which Hilt's @AndroidEntryPoint generated base class injects during
        // super.onCreate — set the predicate AFTER super to keep the field-access edge
        // unambiguously safe (canonical Google SplashScreen sample order).
        val splashScreen = installSplashScreen()

        super.onCreate(savedInstanceState)

        // setKeepOnScreenCondition is invoked on every platform frame callback (not a
        // coroutine), so the lambda reads state.value synchronously off the StateFlow.
        //
        // The theme is a second not-ready condition: it is read asynchronously from
        // DataStore, and drawing before it resolves would flash a light first frame
        // at anyone who chose Dark. Holding the splash is the right lever — blocking
        // the main thread on the read instead would cost startup TTID, which is a
        // tracked metric. In practice the session restore dominates, so this adds no
        // measurable splash time. AppThemeState is a @Singleton started eagerly, so
        // this only ever gates the first Activity of the process.
        splashScreen.setKeepOnScreenCondition {
            sessionStateProvider.state.value is SessionState.Loading ||
                appThemeState.appTheme.value == null
        }

        // Edge-to-edge with the OS-derived default polarity, so the window is set
        // up before the first frame. The composition re-applies it via
        // applySystemBarStyle once the app's own theme resolves — see setContent.
        enableEdgeToEdge()
        disableNavigationBarContrast()
        // A window with no top inset (an XR panel, the lower half of a split screen)
        // still gives its headers 12dp above them; see MinimumTopInset.kt.
        applyMinimumTopInset()

        // Activity PiP bridge: mirrors system PiP mode into PipController and
        // services the in-window play/pause action. PiP is entered strictly upon
        // explicit user action (e.g. pop-out button).
        pipBridge = ActivityPipBridge(this, pipController, sharedVideoPlayer, windowPlayback)
        pipBridge.start()

        setContent {
            // Null until DataStore answers; the splash predicate above holds the
            // first frame back until then, so this only ever composes with a
            // resolved theme. The elvis is a formality for the type system —
            // reaching it would mean the splash gate was removed.
            val appTheme by appThemeState.appTheme.collectAsStateWithLifecycle()
            val resolved = appTheme ?: AppTheme.Dynamic

            NubecitaTheme(appTheme = resolved) {
                // System bar icon polarity must follow the *app's* theme, not the
                // OS. enableEdgeToEdge's default SystemBarStyle.auto reads the OS
                // uiMode, so an app themed Dark on an OS in light mode would draw
                // dark icons over a dark surface and they'd vanish. Keyed on the
                // resolved darkness so a runtime theme change re-applies it;
                // enableEdgeToEdge is idempotent and designed to be re-called.
                //
                // DisposableEffect, not LaunchedEffect: the latter's body is
                // dispatched through AndroidUiDispatcher and first runs on the
                // *next* frame, so the bars would lag the theme by a frame —
                // precisely the wrong-polarity flash this is here to prevent.
                // DisposableEffect runs in the commit phase, before the frame is
                // drawn. Matches the enableEdgeToEdge pattern in Now in Android.
                val isDark = resolved.resolvesToDark()
                DisposableEffect(isDark) {
                    applySystemBarStyle(isDark)
                    onDispose {}
                }

                // A hardware Esc nothing on screen handled goes back one level,
                // like Back. The activity window never does this on its own;
                // dialogs and sheets are separate windows and opt in themselves.
                EscapeKeyGoesBack()

                val isSpatialUiEnabled = rememberSpatialSessionEnvironment().isSpatialUiEnabled
                SideEffect { isFullSpace = isSpatialUiEnabled }

                // testTagsAsResourceId surfaces Compose `Modifier.testTag(...)`
                // values to UIAutomator as Android resource ids — required so
                // the :benchmark Macrobenchmark module can locate Compose
                // nodes via the single-arg `By.res("<tag>")`. Compose tags
                // surface as bare `resource-id` values (no package qualifier),
                // so the two-arg `By.res(packageName, id)` form silently never
                // matches. The flag belongs at the topmost composable so
                // every descendant's testTag participates, regardless of
                // which feature module declared it.
                Surface(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true },
                    color = MaterialTheme.colorScheme.background,
                ) {
                    // Provide the PiP bridge above BOTH NavDisplays — the
                    // fullscreen video player is an @OuterShell route, so it
                    // can't reach a local scoped inside MainShell.
                    CompositionLocalProvider(LocalPipController provides pipBridge) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            MainNavigation(window = appWindow)
                            Overlay()
                        }
                    }
                }
            }
        }
        onWindowCreated(savedInstanceState)

        // Drive the initial session state read off the splash. Once refresh() completes,
        // state transitions to SignedIn or SignedOut; the collector below reacts.
        lifecycleScope.launch { sessionStateProvider.refresh() }

        // Reactive routing: SessionRouter turns each (session, intro seen) pair into the
        // outer stack — browsing for a guest, the shell for a session, and a fresh shell
        // when a session ends (see its table). Its stack edits are idempotent, so a
        // repeated emission changes nothing.
        //
        // Side-effects live in `onEach`, not `collect`, so a throw inside the
        // routing logic is observed by the downstream `.catch` rather than
        // tearing the coroutine down silently. The `.catch` itself is a
        // last-resort backstop — by the time it fires, both flows already
        // absorb their expected failure modes (preferences swallow IOException
        // upstream; the inner try/catch wraps the opportunistic write). If
        // catch ever lands, the activity loses reactive routing for the rest
        // of its lifecycle, which is the correct degraded behavior: the user
        // is on *some* screen and we'd rather they see "stuck" than crash.
        val sessionRouter = SessionRouter(navigator.backStack)
        combine(
            sessionStateProvider.state,
            introSeen,
        ) { session, seen -> session to seen }
            .distinctUntilChanged()
            .onEach { (session, seen) ->
                try {
                    val change = sessionRouter.onState(session, seen)
                    when (change) {
                        SessionChange.Ended -> sessionEndNotice.onSessionEnded()
                        SessionChange.Restored, SessionChange.SignedIn -> {
                            sessionEndNotice.onSignedIn()
                            onSignedIn(introSeen = seen)
                        }
                        SessionChange.None -> Unit
                    }
                } catch (error: Exception) {
                    Timber.e(error, "Routing side-effect threw for ($session, seen=$seen)")
                }
            }.catch { error -> Timber.e(error, "Bootstrap routing flow threw upstream; navigation will not react to further state changes") }
            .launchIn(lifecycleScope)
    }

    override fun onStart() {
        super.onStart()
        windowPlayback.onStart()
    }

    override fun onResume() {
        super.onResume()
        // Older versions have one resumed activity: this one. Later ones say which is in use.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) windowPlayback.onActive()
        // One active day per local day, for the review prompt's reader path.
        lifecycleScope.launch { reviewManager.recordActiveDay() }
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        if (isTopResumedActivity) windowPlayback.onActive()
    }

    override fun onStop() {
        super.onStop()
        // Recreated, the window goes on where it was.
        if (!isChangingConfigurations) windowPlayback.onStop()
    }

    /**
     * Re-declares edge-to-edge with the system bar polarity pinned to the app's
     * own theme rather than the OS's.
     *
     * The default `SystemBarStyle.auto` reads the OS `uiMode`, so with the app
     * themed [AppTheme.Dark] on an OS in light mode the platform draws dark
     * status-bar icons over our dark surface and they disappear. Passing
     * `dark`/`light` explicitly makes the icon polarity follow what the user
     * actually chose.
     *
     * Safe to call repeatedly — `enableEdgeToEdge` is idempotent by design.
     */
    private fun applySystemBarStyle(isDark: Boolean) {
        enableEdgeToEdge(
            statusBarStyle =
                if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                },
            navigationBarStyle =
                if (isDark) {
                    SystemBarStyle.dark(NAVIGATION_BAR_DARK_SCRIM)
                } else {
                    SystemBarStyle.light(NAVIGATION_BAR_LIGHT_SCRIM, NAVIGATION_BAR_DARK_SCRIM)
                },
        )
        // enableEdgeToEdge resets this to true on every call, so it has to be
        // re-applied here or the re-declaration would silently reintroduce the
        // gesture-handle scrim this Activity deliberately disables.
        disableNavigationBarContrast()
    }

    /**
     * `enableEdgeToEdge` flips `isNavigationBarContrastEnforced` to `true` by
     * default, which has the system paint a translucent scrim under the
     * gesture-bar handle. With our `NavigationSuiteScaffold` already drawing a
     * `surfaceContainer` background to that region, the scrim layers on top and
     * creates a visible gap between the nav-suite labels and the bottom edge of
     * the screen. Disable it on API 29+ so the bottom-bar surface extends fully
     * to the gesture handle (per the edge-to-edge skill checklist for any
     * Activity hosting a `NavigationBar` / `NavigationSuiteScaffold` bottom bar).
     */
    private fun disableNavigationBarContrast() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    override fun onDestroy() {
        // Guard against teardown of a half-constructed Activity: if Hilt injection
        // or anything before the onCreate assignment throws, onDestroy still fires
        // and an unguarded lateinit access would mask the original failure.
        if (::pipBridge.isInitialized) pipBridge.stop()
        super.onDestroy()
    }
}

// Mirrors the (private) scrim defaults `enableEdgeToEdge` applies to the
// navigation bar, so re-declaring edge-to-edge with an explicit polarity keeps
// the platform's own three-button/gesture-nav fallback appearance on API < 29
// rather than silently switching it to transparent. The status bar keeps
// TRANSPARENT on both sides, matching the androidx default there.
private const val NAVIGATION_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
private const val NAVIGATION_BAR_DARK_SCRIM = 0x801B1B1B.toInt()
