package net.kikin.nubecita

import android.Manifest
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.invoke
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import net.kikin.nubecita.appfunctions.PreparePostIntents
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.NotificationSource
import net.kikin.nubecita.core.analytics.NotificationTap
import net.kikin.nubecita.core.analytics.NotificationTapExtras
import net.kikin.nubecita.core.auth.OAuthRedirectBroker
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.common.navigation.NavKeyDeepLinkMatcher
import net.kikin.nubecita.core.posting.ShareIntentParser
import net.kikin.nubecita.core.posting.SharedContent
import net.kikin.nubecita.core.posting.SharedMediaStore
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.push.NotificationsPromptDecider
import net.kikin.nubecita.core.push.PushNotificationBuilder
import net.kikin.nubecita.core.push.PushPayload
import net.kikin.nubecita.core.push.toNotificationType
import net.kikin.nubecita.core.update.InAppUpdateController
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.postdetail.api.PostDeepLinkKey
import net.kikin.nubecita.feature.postdetail.api.toPostDetailRoute
import net.kikin.nubecita.update.InAppUpdateHost
import net.kikin.nubecita.window.AppWindow
import net.kikin.nubecita.window.AppWindowActivity
import net.kikin.nubecita.window.WindowActivity
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppWindowActivity() {
    @Inject
    lateinit var oauthRedirectBroker: OAuthRedirectBroker

    @Inject
    lateinit var userPreferences: UserPreferencesRepository

    @Inject
    lateinit var deepLinkMatchers: Set<@JvmSuppressWildcards NavKeyDeepLinkMatcher>

    @Inject
    lateinit var inAppUpdateController: InAppUpdateController

    @Inject
    lateinit var sharedMediaStore: SharedMediaStore

    @Inject
    lateinit var analytics: AnalyticsClient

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

    override val appWindow = AppWindow.Main

    override val introSeen: Flow<Boolean> get() = userPreferences.hasSeenOnboarding

    override fun onWindowCreated(savedInstanceState: Bundle?) {
        // In-app updates (nubecita-cf13). registerForActivityResult MUST run
        // before the Activity is RESUMED — onCreate satisfies that. RESULT_OK /
        // RESULT_CANCELED are handled inside the controller's update flow, so
        // the callback is a no-op. The check itself is fail-silent in the impl.
        updateLauncher =
            registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                // No-op: outcome is observed via the controller's state flow.
            }
        lifecycleScope.launch { inAppUpdateController.checkAndMaybePrompt(updateLauncher) }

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
    }

    /**
     * A signed-in person counts as having seen the intro: if the flag was never set
     * (upgrading from a pre-onboarding build) it is set here, so a later sign-out
     * lands on the shell instead of the intro.
     */
    override suspend fun onSignedIn(introSeen: Boolean) {
        // Don't let a transient preferences write failure cancel the
        // routing of THIS emission — the user can re-see onboarding
        // once on the next launch in the worst case.
        if (!introSeen) {
            try {
                userPreferences.markOnboardingSeen()
            } catch (error: Exception) {
                Timber.w(error, "Failed to persist hasSeenOnboarding=true for signed-in user")
            }
        }
        promptForNotifications()
    }

    /**
     * The update snackbar floats over the nav so the FLEXIBLE "downloaded → restart" prompt
     * persists across screen and tab changes.
     */
    @Composable
    override fun BoxScope.Overlay() {
        InAppUpdateHost(
            controller = inAppUpdateController,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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
        // In-app-update catch-up: resume an interrupted IMMEDIATE flow or surface a
        // FLEXIBLE update that finished downloading in the background.
        lifecycleScope.launch {
            inAppUpdateController.onResume(updateLauncher)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.asksForNewWindow()) {
            openNewWindow()
            return
        }
        // Warm-start case: launchMode="singleTask" + the intent filter route the redirect
        // back to this existing instance instead of spawning a new task.
        setIntent(intent)
        handleIntent(intent)
    }

    /**
     * To start this activity again the system also moves its window: a little, or over the
     * extra window whose button was pressed. The metrics still have the old place here.
     */
    private fun openNewWindow() {
        if (isInMultiWindowMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val place = ActivityOptions.makeBasic().setLaunchBounds(windowManager.currentWindowMetrics.bounds)
            startActivity(bringToFront(this), place.toBundle())
        }
        startActivity(WindowActivity.intent(this))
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

    companion object {
        /** Shows the main window as it is, or starts it. For an extra window that needs it. */
        internal fun bringToFront(context: Context): Intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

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

/**
 * The system's "New window" button, which the manifest's `MULTI_INSTANCE` property brings: the
 * launcher's intent, but for a task of its own. This activity can't have a second one.
 */
private fun Intent.asksForNewWindow(): Boolean =
    action == Intent.ACTION_MAIN &&
        hasCategory(Intent.CATEGORY_LAUNCHER) &&
        flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK != 0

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
