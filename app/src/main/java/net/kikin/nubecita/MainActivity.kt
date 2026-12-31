package net.kikin.nubecita

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.invoke
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.appfunctions.PreparePostIntents
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.NotificationSource
import net.kikin.nubecita.core.analytics.NotificationTap
import net.kikin.nubecita.core.analytics.NotificationTapExtras
import net.kikin.nubecita.core.auth.OAuthRedirectBroker
import net.kikin.nubecita.core.auth.SessionEndNotice
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.input.EscapeKeyGoesBack
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.LocalPipController
import net.kikin.nubecita.core.common.navigation.NavKeyDeepLinkMatcher
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.posting.ShareIntentParser
import net.kikin.nubecita.core.posting.SharedContent
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.push.NotificationsPromptDecider
import net.kikin.nubecita.core.push.PushNotificationBuilder
import net.kikin.nubecita.core.push.PushPayload
import net.kikin.nubecita.core.push.toNotificationType
import net.kikin.nubecita.core.review.ReviewManager
import net.kikin.nubecita.core.update.InAppUpdateController
import net.kikin.nubecita.core.video.PipController
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.designsystem.AppTheme
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.resolvesToDark
import net.kikin.nubecita.designsystem.spatial.rememberSpatialSessionEnvironment
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.postdetail.api.PostDeepLinkKey
import net.kikin.nubecita.feature.postdetail.api.toPostDetailRoute
import net.kikin.nubecita.navigation.SessionChange
import net.kikin.nubecita.navigation.SessionRouter
import net.kikin.nubecita.pip.ActivityPipBridge
import net.kikin.nubecita.shell.nubecitaKeyboardShortcutGroups
import net.kikin.nubecita.theme.AppThemeState
import net.kikin.nubecita.update.InAppUpdateHost
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var oauthRedirectBroker: OAuthRedirectBroker

    @Inject
    lateinit var sessionStateProvider: SessionStateProvider

    @Inject
    lateinit var reviewManager: ReviewManager

    @Inject
    lateinit var navigator: Navigator

    @Inject
    lateinit var userPreferences: UserPreferencesRepository

    @Inject
    lateinit var deepLinkMatchers: Set<@JvmSuppressWildcards NavKeyDeepLinkMatcher>

    @Inject
    lateinit var deepLinkRouter: DeepLinkRouter

    @Inject
    lateinit var pipController: PipController

    @Inject
    lateinit var sharedVideoPlayer: SharedVideoPlayer

    @Inject
    lateinit var inAppUpdateController: InAppUpdateController

    @Inject
    lateinit var sharedMediaStore: SharedMediaStore

    @Inject
    lateinit var analytics: AnalyticsClient

    @Inject
    lateinit var appThemeState: AppThemeState

    @Inject
    lateinit var sessionEndNotice: SessionEndNotice

    @Inject
    lateinit var notificationsPromptDecider: NotificationsPromptDecider

    /**
     * Activity-scoped launcher for the in-app-update confirmation flow (Play's
     * IntentSender-based UI). Registered in [onCreate] before the Activity is
     * RESUMED and reused by [onResume] for the IMMEDIATE-resume / FLEXIBLE
     * catch-up paths. Passed per call into the singleton controller, never
     * stored there, so a recreated Activity hands in its fresh launcher.
     */
    private lateinit var updateLauncher: ActivityResultLauncher<IntentSenderRequest>

    /**
     * Asks for POST_NOTIFICATIONS once someone is signed in. It belongs to the Activity
     * and not to the login screen because that screen closes as soon as the session
     * starts. The answer is ignored: the push service checks the permission itself.
     */
    private val notificationsPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /**
     * The Activity-side Picture-in-Picture bridge (design D5). Created in
     * [onCreate] once Hilt has injected [pipController] / [sharedVideoPlayer];
     * the Compose layer reaches it via a `CompositionLocal` in a later task.
     */
    private lateinit var pipBridge: ActivityPipBridge

    private var isFullSpace = false

    // Lists the hardware keyboard shortcuts in the system Keyboard Shortcut Helper.
    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += nubecitaKeyboardShortcutGroups(this, hasPanels = isFullSpace)
    }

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
        pipBridge = ActivityPipBridge(this, pipController, sharedVideoPlayer)
        pipBridge.start()

        // In-app updates (nubecita-cf13). registerForActivityResult MUST run
        // before the Activity is RESUMED — onCreate satisfies that. RESULT_OK /
        // RESULT_CANCELED are handled inside the controller's update flow, so
        // the callback is a no-op. The check itself is fail-silent in the impl.
        updateLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                // No-op: outcome is observed via the controller's state flow.
            }
        lifecycleScope.launch { inAppUpdateController.checkAndMaybePrompt(updateLauncher) }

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
                        // The update snackbar floats over the nav as a sibling
                        // overlay so the FLEXIBLE "downloaded → restart" prompt
                        // persists across screen/tab changes.
                        Box(modifier = Modifier.fillMaxSize()) {
                            MainNavigation()
                            InAppUpdateHost(
                                controller = inAppUpdateController,
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
        // Cold-start case: the OAuth redirect arrived while the app was dead and Android
        // launched MainActivity with the redirect intent. The broker buffers until
        // LoginViewModel's init-time collector subscribes.
        //
        // Only on a genuine fresh start (savedInstanceState == null). On recreation
        // (a config change outside `configChanges`, or system-initiated process
        // death) the OS re-delivers a COPY of the original launch intent, and
        // in-place consumption (intent.data = null / removeExtra) doesn't persist
        // across that copy — so an unguarded call would re-fire the share /
        // deep-link / OAuth handler and, e.g., re-open the composer. onNewIntent
        // still handles warm deliveries.
        if (savedInstanceState == null) {
            handleIntent(intent)
        }

        // Drive the initial session state read off the splash. Once refresh() completes,
        // state transitions to SignedIn or SignedOut; the collector below reacts.
        lifecycleScope.launch { sessionStateProvider.refresh() }

        // Reactive routing: SessionRouter turns each (session, intro seen) pair into the
        // outer stack — browsing for a guest, the shell for a session, and a fresh shell
        // when a session ends (see its table). Its stack edits are idempotent, so a
        // repeated emission changes nothing.
        //
        // A signed-in person counts as having seen the intro: if the flag was never set
        // (upgrading from a pre-onboarding build) it is set here, so a later sign-out
        // lands on the shell instead of the intro.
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
            userPreferences.hasSeenOnboarding,
        ) { session, seen -> session to seen }
            .distinctUntilChanged()
            .onEach { (session, seen) ->
                try {
                    val change = sessionRouter.onState(session, seen)
                    when (change) {
                        SessionChange.Ended -> sessionEndNotice.onSessionEnded()
                        SessionChange.Restored, SessionChange.SignedIn -> {
                            sessionEndNotice.onSignedIn()
                            // Don't let a transient preferences write failure cancel the
                            // routing of THIS emission — the user can re-see onboarding
                            // once on the next launch in the worst case.
                            if (!seen) {
                                try {
                                    userPreferences.markOnboardingSeen()
                                } catch (error: Exception) {
                                    Timber.w(error, "Failed to persist hasSeenOnboarding=true for signed-in user")
                                }
                            }
                            promptForNotifications()
                        }
                        SessionChange.None -> Unit
                    }
                } catch (error: Exception) {
                    Timber.e(error, "Routing side-effect threw for ($session, seen=$seen)")
                }
            }.catch { error -> Timber.e(error, "Bootstrap routing flow threw upstream; navigation will not react to further state changes") }
            .launchIn(lifecycleScope)
    }

    /**
     * Once per install, on the first sign-in, or on the next start for a user whose sign-in
     * missed it. Launched apart so routing never waits for it.
     *
     * The user can leave the app before the sign-in finishes, so this waits until the activity
     * is visible before it spends the only prompt.
     */
    private fun promptForNotifications() {
        lifecycleScope.launch {
            lifecycle.withStarted { }
            val alreadyDeclined = shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            if (notificationsPromptDecider.claimPrompt(alreadyDeclined)) {
                notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // One active day per local day, for the review prompt's reader path.
        lifecycleScope.launch { reviewManager.recordActiveDay() }
        // In-app-update catch-up: resume an interrupted IMMEDIATE flow or surface a
        // FLEXIBLE update that finished downloading in the background.
        lifecycleScope.launch {
            inAppUpdateController.onResume(updateLauncher)
        }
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Warm-start case: launchMode="singleTask" + the intent filter route the redirect
        // back to this existing instance instead of spawning a new task.
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * Handle an inbound Android share (`ACTION_SEND`). Returns `true` if this was
     * a share intent (and was therefore consumed here), `false` if it's anything
     * else and normal [handleIntent] processing should continue.
     *
     * The `ACTION_SEND` intent-filter makes this already-exported Activity
     * launchable by any app with a share payload, so the extras are untrusted:
     * [ShareIntentParser] validates the MIME + scheme-allowlists the URL +
     * caps the length. A valid text/link opens the composer prefilled (via the
     * buffered deep-link router, which inherits the signed-out → buffer-until-
     * login gate for free); an invalid or blank share is consumed silently.
     *
     * Either way the share extras are stripped **in place** afterward — matching
     * the existing `intent.data = null` consumption convention — so a
     * configuration change or `onNewIntent` re-read can't replay the composer.
     */
    private fun handleShareIntent(intent: Intent): Boolean {
        if (intent.action != ShareIntentParser.ACTION_SEND) return false

        // getCharSequenceExtra, not getStringExtra: many senders (Chrome, Photos,
        // the system share sheet) put EXTRA_TEXT as a Spannable/CharSequence to
        // preserve formatting, and getStringExtra returns null for those —
        // silently dropping the share. Gate on the CharSequence length BEFORE
        // toString(): a world-launchable entry point could hand over a huge
        // EXTRA_TEXT, and materializing it to a String just to have the parser
        // reject it would defeat the parser's own OOM guard, so oversize input
        // is never stringified.
        val rawText =
            intent
                .getCharSequenceExtra(Intent.EXTRA_TEXT)
                ?.takeIf { it.length <= SHARE_TEXT_MAX_LENGTH }
                ?.toString()
        val parsed =
            ShareIntentParser.parse(
                action = intent.action,
                mimeType = intent.type,
                extraText = rawText,
                maxTextLength = SHARE_TEXT_MAX_LENGTH,
            )
        // Capture the stream URI BEFORE the extras are stripped below.
        val streamUri = if (parsed is SharedContent.Image) intent.extraStreamUri() else null

        when (parsed) {
            is SharedContent.Text ->
                lifecycleScope.launch { deepLinkRouter.publish(ComposerRoute(sharedText = parsed.text)) }
            is SharedContent.Image ->
                lifecycleScope.launch {
                    // Copy the transient content:// into app-private storage off the
                    // main thread (copyIn switches to IO internally); the composer only
                    // ever reads the app-owned copy, never the expiring grant.
                    val copied = streamUri?.let { sharedMediaStore.copyIn(it) }
                    if (copied == null && streamUri != null) {
                        Toast.makeText(this@MainActivity, R.string.share_image_unavailable, Toast.LENGTH_SHORT).show()
                    }
                    // The composer opens either way (design D5 §5): with the image when
                    // the copy succeeded, else caption-only or empty.
                    deepLinkRouter.publish(
                        ComposerRoute(sharedImageUri = copied?.toString(), sharedText = parsed.caption),
                    )
                }
            SharedContent.Invalid -> Unit
        }

        // Consume in place so rotation / onNewIntent can't replay. Strip only the
        // share payload (EXTRA_TEXT / EXTRA_STREAM / clipData); don't
        // setIntent(Intent()), which would also drop the action / flags / type
        // the rest of the Activity relies on.
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.clipData = null
        return true
    }

    @Suppress("DEPRECATION")
    private fun Intent.extraStreamUri(): Uri? =
        try {
            // World-launchable entry point: a hostile sender can put a non-Uri
            // object (ClassCastException) or a custom Parcelable not on our
            // classpath (BadParcelableException while the extras bundle unparcels)
            // in EXTRA_STREAM. Fail closed to null rather than crash. The API 33+
            // overload is already type-safe; `as? Uri` covers the legacy path.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
        } catch (e: RuntimeException) {
            Timber.w(e, "Malformed EXTRA_STREAM in shared intent; dropping the image")
            null
        }

    private fun handleIntent(intent: Intent) {
        logNotificationTap(intent)
        // Inbound share (ACTION_SEND) has no `intent.data`, so it must be handled
        // BEFORE the `uri == null` FCM branch below (which would otherwise swallow
        // it). Runs on both cold start and onNewIntent, so re-validation is
        // automatic on warm deliveries.
        if (handleShareIntent(intent)) return

        // A post an on-device agent prepared (AppFunctions). Opens the
        // composer through the same buffered router as a share, so a signed-out
        // user lands in it after logging in. Consumed in place, like the share.
        if (intent.action == PreparePostIntents.ACTION) {
            PreparePostIntents.routeOrNull(intent)?.let { route ->
                lifecycleScope.launch { deepLinkRouter.publish(route) }
            }
            PreparePostIntents.consume(intent)
            return
        }

        val uri = intent.data
        if (uri == null) {
            // FCM auto-display fallback: when the push gateway sends a
            // `notification` payload alongside `data`, Firebase Messaging on
            // the device auto-displays the notification while the app is
            // backgrounded — our custom PushNotificationBuilder's PendingIntent
            // never fires; instead, the tap delivers the launcher intent with
            // the `data` map flattened as Bundle extras. Reconstruct the
            // deep-link target from those extras here so the user lands on
            // PostDetail / Profile per the gateway-side AT-URI instead of the
            // start tab. Confirmed via on-device diagnostics on Pixel Tablet
            // and Pixel 10 Pro XL — see nubecita-1fy.6.
            handleFcmExtrasTap(intent)
            return
        }
        // Defense in depth: the manifest intent filters constrain scheme + host + path
        // at the OS level, but re-validate here so a misconfigured filter (or a future
        // unrelated deep link sharing a scheme or host) can't leak unrelated URIs into
        // the OAuth completeLogin path. See [isOAuthRedirect] for the predicate and
        // its accompanying unit tests for the exact accepted shapes.
        if (isOAuthRedirect(scheme = uri.scheme, host = uri.host, path = uri.path)) {
            val redirectUri = uri.toString()
            // Only the login screen's ViewModel finishes a redirect. After the app was
            // killed while the browser was open, the stack is rebuilt without one, so
            // add it; the router keeps it above the shell. A signed-in reader has no
            // sign-in to finish.
            if (Login !in navigator.backStack && sessionStateProvider.state.value !is SessionState.SignedIn) {
                navigator.goTo(Login)
            }
            lifecycleScope.launch { oauthRedirectBroker.publish(redirectUri) }
            // Consume so configuration changes (rotation, theme switch, dark-mode flip)
            // don't re-fire the redirect handler and double-invoke completeLogin.
            intent.data = null
            return
        }

        // A URI carrying the OAuth redirect path that fails validation (wrong
        // scheme/host — configuration drift between the manifest filter and
        // [isOAuthRedirect]) would otherwise fall through to the deep-link branch
        // and be logged at debug level (invisible to Crashlytics). Surface it as a
        // non-fatal — Timber.e routes through the planted CrashlyticsTree in
        // production. The URI is redacted (DID truncation, no query/userinfo) so
        // no auth code or PII is logged.
        if (isMalformedOAuthRedirect(scheme = uri.scheme, host = uri.host, path = uri.path)) {
            Timber.e("OAuth redirect failed validation (scheme/host mismatch): ${uri.redactForLog()}")
            intent.data = null
            return
        }

        // Deep-link branch: matchers are sorted by `patternSpecificity`
        // descending (path-segment count from the URI pattern) so the
        // first non-null match in the scan is deterministically the
        // most-specific shape. Hilt's `Set<T>` iteration order is not a
        // contract, so we cannot rely on Provides-declaration order to
        // break ties between e.g. `/profile/{h}/post/{r}` (4 segments)
        // and `/profile/{h}` (2 segments) — sorting first makes the
        // outcome stable. The matcher set is empty in this spike PR —
        // children kf6k.2 / kf6k.3 add the profile and post matchers
        // via `@Provides @IntoSet`. Plumbing ships here so those
        // children only need to register matchers. See decision
        // nubecita-kf6k.4 for the rationale and the source citations.
        val request = DeepLinkRequest(intent)
        val matched =
            deepLinkMatchers
                .sortedByDescending { it.patternSpecificity }
                .firstNotNullOfOrNull { it.match(request) }
        if (matched != null) {
            // `PostDeepLinkKey` is a pure transport key — the alpha03
            // UriDeepLinkMatcher needs a NavKey whose serializable
            // fields exactly mirror the URI placeholders
            // (`{handle}`, `{rkey}`), but the back-stack-eligible
            // destination is `PostDetailRoute(postUri = "at://...")`.
            // Convert here so the router and MainShell never see the
            // intermediate shape. See `PostDeepLinkKey` kdoc for the
            // rationale. Any other matched NavKey publishes as-is.
            val target =
                when (matched) {
                    is PostDeepLinkKey -> matched.toPostDetailRoute()
                    else -> matched
                }
            lifecycleScope.launch { deepLinkRouter.publish(target) }
            // Consume the data so a configuration change doesn't re-fire
            // the same deep link on the rebuilt MainShell.
            intent.data = null
        } else {
            // A URI passed the OAuth gate but no registered NavKey matcher
            // claimed it. Likely a misconfigured filter or a path shape we
            // forgot to register — surface in Crashlytics breadcrumbs
            // without spamming the issue inbox. Logged at debug level on
            // purpose (kf6k.5 §"Observability").
            //
            // The URI is redacted before logging: any `did:<method>:<id>`
            // path segment is truncated to its first 8 identifier chars
            // (see `String.redactDid()` for the project's PII-grade DID
            // convention), and userinfo / query / fragment are dropped —
            // they're not useful for diagnosing a missing matcher and
            // could carry arbitrary attacker-controlled content. Scheme +
            // host + port + path-shape are preserved because they're
            // exactly what we need to spot the configuration drift.
            Timber.d("Deep link did not match any registered matcher: ${uri.redactForLog()}")
            // Mirror the matched branch: consume the URI so a
            // configuration change (rotation, theme switch) doesn't
            // re-fire `handleIntent` on the rebuild and double-log the
            // same unmatched URI.
            intent.data = null
        }
    }

    /**
     * Logs a `notification_tap` when [intent] came from one of our own
     * notifications (push or DM poll), then strips the extras so a
     * re-delivered intent can't count the same tap twice.
     */
    private fun logNotificationTap(intent: Intent) {
        // This is the first read of the extras on every delivery, and the activity is
        // exported: a malformed bundle from another app throws while unparcelling
        // (BadParcelableException). Telemetry must never crash the launch.
        try {
            val tap =
                NotificationTapExtras.parse(
                    source = intent.getStringExtra(NotificationTapExtras.SOURCE),
                    type = intent.getStringExtra(NotificationTapExtras.TYPE),
                ) ?: return
            analytics.log(tap)
            intent.removeExtra(NotificationTapExtras.SOURCE)
            intent.removeExtra(NotificationTapExtras.TYPE)
        } catch (e: RuntimeException) {
            Timber.w(e, "Unreadable notification-tap extras")
        }
    }

    /**
     * Reconstructs the deep-link target from FCM `data` extras carried on
     * an auto-displayed notification's tap intent (action `MAIN`,
     * `data = null`). Parses the extras back into a [PushPayload], derives
     * the canonical `nubecita://...` URI via the same helper
     * [PushNotificationBuilder] uses to build its PendingIntent, then runs
     * the URI through the registered deep-link matcher set.
     *
     * Recipient-mismatch defence: if `recipientDid` in the extras doesn't
     * match the currently signed-in DID (e.g. the gateway delivered to all
     * tokens but only one matches the active session on this device), drop
     * the tap rather than routing the wrong account into PostDetail.
     */
    private fun handleFcmExtrasTap(intent: Intent) {
        val extras = intent.extras ?: return
        val data = extras.toFcmDataMap() ?: return
        val payload = PushPayload.parse(data) ?: return
        // Firebase displayed this one, so our builder's tap extras aren't here;
        // log the tap from the payload instead (nubecita-ccvy.2).
        analytics.log(NotificationTap(source = NotificationSource.Push, type = payload.reason.toNotificationType()))
        val activeDid = (sessionStateProvider.state.value as? SessionState.SignedIn)?.did
        if (activeDid != null && payload.recipientDid != activeDid) {
            // Multi-account leak guard: the gateway delivered this push to
            // every registered token, but only the recipient's session
            // should route into PostDetail. Drop without surfacing — the
            // OS-auto-displayed notification stays visible (FCM owns that),
            // but tapping it on the wrong-account device becomes a no-op.
            intent.replaceExtras(null as Bundle?)
            return
        }
        val deepLink = PushNotificationBuilder.deepLinkFor(payload) ?: return
        val synthetic =
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse(deepLink)).apply {
                setPackage(packageName)
            }
        val request = DeepLinkRequest(synthetic)
        val matched =
            deepLinkMatchers
                .sortedByDescending { it.patternSpecificity }
                .firstNotNullOfOrNull { it.match(request) }
        if (matched != null) {
            val target =
                when (matched) {
                    is PostDeepLinkKey -> matched.toPostDetailRoute()
                    else -> matched
                }
            lifecycleScope.launch { deepLinkRouter.publish(target) }
        }
        // Consume the extras so a configuration change doesn't re-publish.
        intent.replaceExtras(null as Bundle?)
    }

    /**
     * Projects an FCM-carried Bundle into the `Map<String, String>` shape
     * `PushPayload.parse` expects. Returns null if the required FCM data
     * keys aren't present (i.e. this is some other intent, not an
     * FCM-auto-displayed-notification tap).
     */
    private fun Bundle.toFcmDataMap(): Map<String, String>? {
        if (!containsKey(FCM_KEY_REASON) ||
            !containsKey(FCM_KEY_URI) ||
            !containsKey(FCM_KEY_ACTOR_DID) ||
            !containsKey(FCM_KEY_RECIPIENT_DID)
        ) {
            return null
        }
        return keySet()
            .mapNotNull { key ->
                val value = getString(key) ?: return@mapNotNull null
                key to value
            }.toMap()
    }

    private companion object {
        private const val FCM_KEY_REASON = "reason"
        private const val FCM_KEY_URI = "uri"
        private const val FCM_KEY_ACTOR_DID = "actorDid"
        private const val FCM_KEY_RECIPIENT_DID = "recipientDid"

        // Upper bound on shared text we'll accept (anti-exhaustion guard on an
        // untrusted world-launchable entry point). Generous vs the composer's
        // real grapheme limit — a shared URL/title is short; this only rejects a
        // pathologically large EXTRA_TEXT. The composer enforces the post limit.
        private const val SHARE_TEXT_MAX_LENGTH = 10_000
    }
}

// Mirrors the (private) scrim defaults `enableEdgeToEdge` applies to the
// navigation bar, so re-declaring edge-to-edge with an explicit polarity keeps
// the platform's own three-button/gesture-nav fallback appearance on API < 29
// rather than silently switching it to transparent. The status bar keeps
// TRANSPARENT on both sides, matching the androidx default there.
private const val NAVIGATION_BAR_LIGHT_SCRIM = 0xE6FFFFFF.toInt()
private const val NAVIGATION_BAR_DARK_SCRIM = 0x801B1B1B.toInt()

private fun android.net.Uri.redactForLog(): String {
    val scheme = scheme.orEmpty()
    // Use host (not authority) — authority is `[userinfo@]host[:port]` and
    // userinfo is attacker-controlled on an inbound VIEW intent. An incoming
    // `https://attacker:secret@bsky.app/profile/x` would otherwise commit
    // the userinfo to the log. Reconstruct from host + port instead.
    val host = host.orEmpty()
    val portSuffix = if (port >= 0) ":$port" else ""
    val redactedPath = redactDidsInPath(path.orEmpty())
    val authoritySeparator = if (host.isNotEmpty()) "//" else ""
    return "$scheme:$authoritySeparator$host$portSuffix$redactedPath"
}
