package net.kikin.nubecita.screenshots

import android.Manifest
import android.app.LocaleManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.annotation.StringRes
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.scenecore.scene
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import net.kikin.nubecita.BuildConfig
import net.kikin.nubecita.MainActivity
import net.kikin.nubecita.R
import net.kikin.nubecita.core.preferences.ThemePreference
import net.kikin.nubecita.core.preferences.TranslationPreferences
import net.kikin.nubecita.core.preferences.UserPreferencesRepository
import net.kikin.nubecita.core.testing.android.MockEngineHandlerHolder
import org.junit.After
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.ClassRule
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import tools.fastlane.screengrab.Screengrab
import tools.fastlane.screengrab.UiAutomatorScreenshotStrategy
import tools.fastlane.screengrab.locale.LocaleTestRule
import java.util.Locale
import javax.inject.Inject
import net.kikin.nubecita.feature.feed.impl.R as FeedR
import net.kikin.nubecita.feature.mediaviewer.impl.R as MediaViewerR

/**
 * fastlane screengrab journey: the Play Store captures, taken on the **bench
 * flavor** in its `marketing` scenario (signed in, bundled content written for
 * the listing, no network). Each `@Test` launches a fresh [MainActivity],
 * opens one screen and emits one Screengrab frame; the capture lanes in
 * `fastlane/Fastfile` run the class and turn the frames into store images.
 *
 * The first eight screens are the listing's storyboard, in order; 09 and 10
 * are for XR only. A capture's name is its place (`01_feed` ...
 * `08_profile`): Play orders a listing by file name, and the headline files
 * key on these names.
 *
 * Each screen is captured in the theme the storyboard gives it, so the
 * carousel alternates. The theme is set two ways before the launch: the
 * system's night mode (`cmd uimode night`), for the system bars and anything
 * the system draws, and the app's own theme setting, because left on "match
 * the system colours" the app takes its palette from the emulator's wallpaper
 * and not from the brand.
 *
 * Nothing here reads on-screen English: tabs are found by their localized
 * label, rows by `testTag` or by fixture text (a handle, a feed's name), so
 * the same journey captures every listing language.
 *
 * Bench-only: `FakeSessionStateProvider` boots signed-in, so on `production`
 * (no fake session) the screens never appear; the suite [assumeTrue]-skips.
 *
 * Navigation uses UiAutomator against tags surfaced by MainActivity's
 * `testTagsAsResourceId = true`: bottom-nav items by `contentDescription`
 * (By.desc, limited to the app's package: on Android XR, SystemUI's notification
 * shade is a node described "Notifications" that covers the display), lists/rows/
 * fields by their Compose `testTag` (By.res).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MarketingScreenshotJourney {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    // Pre-grant POST_NOTIFICATIONS so a fresh install's runtime-permission
    // dialog never covers the first screen (it silently blocked the feed on a
    // clean tablet install — the phone only passed because a prior run had
    // already granted it). API < 33: a no-op.
    @get:Rule
    val grantNotifications: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @Inject
    lateinit var network: MockEngineHandlerHolder

    @Inject
    lateinit var userPreferences: UserPreferencesRepository

    @Inject
    lateinit var translationPreferences: TranslationPreferences

    private lateinit var device: UiDevice

    /** The capture's locale once it has been applied as a per-app language; see [applyCaptureLocale]. */
    private var captureLocale: Locale? = null

    /**
     * `xrFullSpace=true` (instrumentation argument, passed by the XR store set):
     * each launch moves the app to Full Space. The list, the navigation and
     * the video's side panes are windows of their own there, which injected
     * taps never reach, so everything is pressed through accessibility
     * actions ([press]).
     */
    private val xrFullSpace: Boolean =
        InstrumentationRegistry.getArguments().getString("xrFullSpace") == "true"

    /**
     * `xrEmulatorControl=<port>,<token>` (instrumentation argument, passed by
     * the XR store set): lets a capture step back until the whole row of
     * panels is in a 16:9 frame. See [XrEmulatorHead].
     */
    private val xrHead: XrEmulatorHead? =
        InstrumentationRegistry.getArguments().getString("xrEmulatorControl")?.let(::XrEmulatorHead)

    /**
     * `expectWindowBounds=left,top,right,bottom` (instrumentation argument,
     * passed by the desktop store set): before each capture, the resumed
     * activity's window must have exactly these bounds, i.e. still be the
     * maximized desktop window. A full-display capture is the same size
     * whatever the window does, so this is what catches a screen that opened
     * in a smaller window.
     */
    private val expectWindowBounds: Rect? =
        InstrumentationRegistry
            .getArguments()
            .getString("expectWindowBounds")
            ?.split(",")
            ?.map { it.trim().toInt() }
            ?.let { (l, t, r, b) -> Rect(l, t, r, b) }

    @Before
    fun setUp() {
        assumeTrue("Marketing journey requires the bench flavor", BuildConfig.FLAVOR == "bench")
        hiltRule.inject()
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        Screengrab.setDefaultScreenshotStrategy(UiAutomatorScreenshotStrategy())
        serveBenchFixtures(network, InstrumentationRegistry.getInstrumentation().targetContext)
        // A translate tap is followed by "translate this language
        // automatically?" the first time. Mark the offer as already made, so
        // the dialog never covers the translated posts.
        runBlocking { translationPreferences.setAutoTranslateOffered(TRANSLATED_LANGUAGES) }
        applyCaptureLocale()
    }

    @After
    fun tearDown() {
        if (::network.isInitialized) network.reset()
    }

    /**
     * 01: the Following timeline, opening on a photo post and a quote post. In
     * XR the second panel is always there, so the quote post is open in it.
     */
    @Test
    fun a01Feed() =
        capture("01_feed", dark = false) {
            awaitFollowingFeed()
            if (xrFullSpace) openPost(QUOTE_POST_TEXT)
        }

    /**
     * 02: two posts in other languages, translated in place. Scrolls to the
     * first translate chip, brings its post to the top of the list, and taps
     * every chip on screen; the bench build answers from its translation table
     * in the capture's own language (no language pack, no network).
     *
     * In XR the first of them is opened beside the timeline instead: its
     * replies are in other languages too.
     */
    @Test
    fun a02Translate() =
        capture("02_translate", dark = true) {
            awaitFollowingFeed()
            if (xrFullSpace) {
                openPost(TRANSLATED_POST_TEXT)
            } else {
                dragToHeight(scrollListTo(By.res(TRANSLATE_CHIP)), fractionOfDisplay = TRANSLATED_POST_HEIGHT)
            }
            var taps = 0
            while (taps < MAX_TRANSLATE_TAPS) {
                val before = device.findObjects(By.res(TRANSLATE_CHIP)).size
                if (before == 0) break
                device.findObject(By.res(TRANSLATE_CHIP))?.press() ?: break
                // A translated post has no chip: wait for one fewer on screen.
                val deadline = SystemClock.uptimeMillis() + WAIT_MS
                while (device.findObjects(By.res(TRANSLATE_CHIP)).size >= before) {
                    if (SystemClock.uptimeMillis() > deadline) {
                        val offers = device.findObjects(By.res(TRANSLATE_CHIP)).map { chipNode -> chipNode.children.map { it.text } }
                        throw AssertionError("A tapped translate chip is still offering to translate (tap ${taps + 1}, $before before): $offers")
                    }
                    Thread.sleep(POLL_MS)
                }
                device.waitForIdle()
                taps++
            }
            // Both posts or no capture: one translated post, or a different
            // stretch of the feed, is not this screen.
            if (taps < TRANSLATED_POSTS) throw AssertionError("Translated $taps post(s) on screen, expected $TRANSLATED_POSTS")
        }

    /**
     * 03: the vertical video feed, mid-clip. Opened the way a reader opens it:
     * the Discover feed's trending-videos row. The capture waits for the clip
     * to be playing, so the frame is from the video and not its poster. In XR
     * the same videos play in the cinema layout, where a wide one shows more.
     */
    @Test
    fun a03Video() =
        capture(
            "03_video",
            dark = true,
            xrStepBack = CINEMA_STEP_BACK_M,
            // ActivityScenario.close() first waits for the main thread to go
            // idle, and it never does while a clip plays: the run sat here
            // for as long as the clip had left (40 s to 9 min). Leave the
            // player before the scenario closes.
            afterCapture = {
                device.pressBack()
                device.wait(Until.gone(By.res(if (xrFullSpace) CINEMA_QUEUE else VIDEO_FEED)), WAIT_MS)
                if (xrFullSpace) releaseClosedXrSurfaces()
            },
        ) {
            awaitTag(FEED_LIST)
            tap(By.pkg(BuildConfig.APPLICATION_ID).text(DISCOVER_FEED_NAME)) { "the Discover feed chip" }
            if (xrFullSpace) {
                val wideVideo =
                    device.wait({ it.findObjects(By.res(TRENDING_VIDEO_THUMB)).getOrNull(TRENDING_WIDE_VIDEO) }, WAIT_MS)
                        ?: throw AssertionError("The wide trending video is not on screen")
                wideVideo.press()
                awaitTag(CINEMA_QUEUE)
            } else {
                tap(By.res(TRENDING_VIDEO_THUMB)) { "a trending video" }
                awaitTag(VIDEO_FEED)
                awaitTag(VIDEO_FEED_CAPTION)
            }
            Thread.sleep(VIDEO_PLAYING_MS)
            if (device.hasObject(By.res(VIDEO_FEED_PAUSE_INDICATOR))) {
                throw AssertionError("The video is paused; the capture would show the pause indicator")
            }
        }

    /**
     * 04: a thread, through a deep link straight into the gallery post (the
     * `ridgewalk2357` thread fixture): the multi-image focus post and its
     * replies. Launches via the VIEW deep-link intent (the same path adb
     * uses), so no feed-row tap is needed.
     */
    @Test
    fun a04Thread() =
        captureDeepLink("04_thread", POST_DEEPLINK_URI, dark = false) {
            awaitTag(POST_DETAIL_LIST)
        }

    /**
     * 05: two panes. Only on a window wide enough for them (a tablet, an
     * unfolded foldable): the same thread, open beside the timeline it was
     * opened from. A phone skips this; the phone listing's fifth image is the
     * foldable's capture of it.
     */
    @Test
    fun a05BigScreen() {
        assumeTrue("Two panes need a window at least ${TWO_PANE_MIN_WIDTH_DP}dp wide", device.displaySizeDp.x >= TWO_PANE_MIN_WIDTH_DP)
        captureDeepLink("05_big_screen", POST_DEEPLINK_URI, dark = true) {
            awaitTag(POST_DETAIL_LIST)
            // Both panes, or this is just the thread again.
            awaitTag(FEED_LIST)
        }
    }

    /** 06: a group conversation. Chats tab, then the newest conversation (the group). */
    @Test
    fun a06Chat() =
        capture("06_chat", dark = false) {
            openTab(R.string.main_shell_tab_chats)
            tap(By.res(CHAT_CONVO_ITEM)) { "first conversation row" }
            awaitTag(CHAT_THREAD_LIST)
        }

    /** 07: Explore, the Search tab before a search: trending topics, people and feeds to follow. */
    @Test
    fun a07Explore() =
        capture("07_explore", dark = true) {
            openTab(R.string.main_shell_tab_search)
            // On a phone the landing page has no list tag of its own (the
            // tagged Explore list is the wide window's second pane), so wait
            // for its first row: the first trend of the marketing fixtures.
            device.wait(Until.findObject(By.pkg(BuildConfig.APPLICATION_ID).textContains(EXPLORE_FIRST_TREND)), WAIT_MS)
                ?: throw AssertionError("Explore did not show '$EXPLORE_FIRST_TREND' within ${WAIT_MS}ms")
        }

    /** 08: the signed-in account's profile, the "You" tab. */
    @Test
    fun a08Profile() =
        capture("08_profile", dark = true) {
            openTab(R.string.main_shell_tab_you)
            awaitTag(PROFILE_LIST)
            if (xrFullSpace) {
                openPost(OWN_POST_TEXT, list = PROFILE_LIST)
                // Back to the banner, which is what the screen is about.
                scrollToTop(PROFILE_LIST)
            }
        }

    /** 09, XR only: a post's photos, floating by themselves with a strip of them below. */
    @Test
    fun a09Photos() {
        assumeTrue("Photos float by themselves in XR Full Space only", xrFullSpace)
        capture(
            "09_photos",
            dark = true,
            xrStepBack = PHOTOS_STEP_BACK_M,
            afterCapture = {
                device.pressBack()
                device.wait(Until.hasObject(By.res(FEED_LIST)), WAIT_MS)
            },
        ) {
            awaitFollowingFeed()
            scrollToTop(FEED_LIST)
            tap(By.pkg(BuildConfig.APPLICATION_ID).descContains(GALLERY_PHOTO_ALT)) { "the first photo of the gallery post" }
            device.wait(Until.findObject(appDesc(appString(MediaViewerR.string.mediaviewer_close_content_description))), WAIT_MS)
                ?: throw AssertionError("The photo viewer did not open")
        }
    }

    /** 10, XR only: writing a post beside the timeline, with the composer's tools floating below. */
    @Test
    fun a10Composer() {
        assumeTrue("The composer opens beside the timeline in XR Full Space only", xrFullSpace)
        capture("10_composer", dark = false) {
            awaitFollowingFeed()
            scrollToTop(FEED_LIST)
            tap(appDesc(appString(FeedR.string.feed_compose_new_post))) { "the compose button" }
            awaitTag(COMPOSER_TEXT_FIELD)
            device.findObject(By.res(COMPOSER_TEXT_FIELD)).text = COMPOSED_POST_TEXT
        }
    }

    /**
     * Like [capture], but drives a screen via a VIEW deep-link [uri]. Launches
     * [MainActivity] the normal (class-based) way — `ActivityScenario` can't
     * monitor a `singleTask` activity launched straight from a VIEW intent (it
     * hangs at PRE_ON_CREATE) — then, once MainShell has mounted, delivers the
     * deep link to the running instance via `startActivity`. `singleTask` routes
     * it to `onNewIntent` → `MainActivity.handleIntent` → the deep-link matchers,
     * exactly as an external link / `adb am start` would. Waiting for the feed
     * first ensures the `DeepLinkRouter` emission is collected, not dropped
     * before MainShell subscribes.
     */
    private fun captureDeepLink(
        name: String,
        uri: String,
        dark: Boolean,
        navigate: () -> Unit,
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        applyTheme(dark)
        // ActivityScenario boots the app under the bench Hilt graph; once the
        // feed is up, deliver the deep link as a NEW_TASK VIEW intent so
        // singleTask routes it to onNewIntent -> MainActivity.handleIntent -> the
        // matchers (exactly like an external link / adb am start). onNewIntent
        // calls setIntent(), and ActivityScenario follows its activity by the
        // launch intent, so from here on it no longer sees this one: close()
        // would wait out its 45 s timeout and leave the activity running, and on
        // a desktop the next two launches then open in a default-size window
        // instead of the maximized one. So this capture finishes the activity
        // itself and never calls close().
        val scenario = ActivityScenario.launch<MainActivity>(marketingLaunch())
        try {
            enterFullSpaceIfAsked(scenario)
            awaitFollowingFeed()
            // Let MainShell's DeepLinkRouter collector subscribe before delivering
            // — otherwise a fast emission can land before the collector is ready
            // and the route is dropped (the post-detail then never appears).
            device.waitForIdle()
            Thread.sleep(SETTLE_MS)
            val intent =
                Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                    .setClass(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            navigate()
            hideKeyboardIfShown()
            shoot(name)
        } finally {
            finishActivities()
        }
    }

    /**
     * Finish the app's activities and wait until none is left. For a capture
     * whose activity ActivityScenario can no longer close: see [captureDeepLink].
     */
    private fun finishActivities() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        do {
            var left = 0
            instrumentation.runOnMainSync {
                val activities = LIVE_STAGES.flatMap { monitor.getActivitiesInStage(it) }
                left = activities.size
                activities.forEach { if (!it.isFinishing) it.finish() }
            }
            if (left == 0) return
            SystemClock.sleep(POLL_MS)
        } while (SystemClock.uptimeMillis() < deadline)
        Log.w(TAG, "An activity was still alive ${WAIT_MS}ms after the capture")
    }

    /**
     * Show the app in the capture's locale (screengrab's `testLocale`
     * argument) as a per-app language.
     *
     * [LocaleTestRule] is meant to do this by changing the device locale, but
     * it reaches for a hidden API that recent Android versions no longer
     * expose, logs the failure and leaves the device in English. A per-app
     * language needs no permission for the app's own package, and this test
     * runs in the app's process. Before API 33 the rule still works.
     */
    private fun applyCaptureLocale() {
        val tag = InstrumentationRegistry.getArguments().getString(TEST_LOCALE_ARG) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val wanted = LocaleList.forLanguageTags(tag)
        val locales = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(LocaleManager::class.java)
        if (locales.applicationLocales != wanted) locales.applicationLocales = wanted
        captureLocale = wanted[0]
    }

    /**
     * The app's string [id] in the capture's locale. Not read from the target
     * context as it is: the application's resources drop back to the device
     * language whenever the device configuration changes (each capture sets
     * the night mode), while activities keep the per-app language.
     */
    private fun appString(
        @StringRes id: Int,
    ): String {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val locale = captureLocale ?: return context.getString(id)
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(configuration).getString(id)
    }

    /**
     * The launch every capture starts from: [MainActivity] in the bench
     * build's `marketing` scenario. The extra is read before the activity is
     * created, and switches every bench data source to the listing's content.
     */
    private fun marketingLaunch(): Intent =
        Intent(InstrumentationRegistry.getInstrumentation().targetContext, MainActivity::class.java)
            .putExtra(SCENARIO_EXTRA, SCENARIO_MARKETING)

    /**
     * Put the device and the app in the [dark] or light theme before a launch.
     * The app's own setting is set as well as the system's: on "match the
     * system colours" the palette comes from the emulator's wallpaper, and the
     * listing has to show the brand's.
     */
    private fun applyTheme(dark: Boolean) {
        device.executeShellCommand("cmd uimode night ${if (dark) "yes" else "no"}")
        runBlocking { userPreferences.setThemePreference(if (dark) ThemePreference.DARK else ThemePreference.LIGHT) }
        device.waitForIdle()
    }

    /**
     * Settle, then take the frame. In XR from [xrStepBack] meters further back:
     * a launch puts the panels where they are read from, which is too close
     * for all of them to be in a 16:9 frame. The next launch puts them in
     * front of the head again, so it returns.
     */
    private fun shoot(
        name: String,
        xrStepBack: Float = WORKSPACE_STEP_BACK_M,
    ) {
        device.waitForIdle()
        xrHead?.stepBack(xrStepBack)
        try {
            Thread.sleep(SETTLE_MS)
            assertWindowBounds(name)
            Screengrab.screenshot(name)
        } finally {
            xrHead?.stepBack(-xrStepBack)
        }
    }

    /**
     * Drag the list under [node] until [node] sits [fractionOfDisplay] of the
     * way down the display. A slow drag, not a fling: the list stops where the
     * finger does.
     */
    private fun dragToHeight(
        node: UiObject2,
        fractionOfDisplay: Float,
    ) {
        val from = node.visibleCenter
        val to = (device.displayHeight * fractionOfDisplay).toInt()
        if (from.y <= to) return
        // Start beside the chip, on the post's text column: a drag that starts
        // on the chip can be taken as a tap on it. The end point is listed
        // twice so the finger rests there before it lifts. Lifting while it
        // still moves starts a fling, and with animations off (which every
        // capture lane sets) the list then stays "scrolling" without moving:
        // the next tap only stops that scroll and never reaches the chip.
        val start = Point(from.x, from.y - DRAG_START_OFFSET_PX)
        val end = Point(from.x, to - DRAG_START_OFFSET_PX)
        device.swipe(arrayOf(start, end, end), DRAG_STEPS)
        device.waitForIdle()
    }

    /**
     * Launch a fresh activity, run [navigate], let images settle, then shoot
     * [name]. [afterCapture] runs once the shot is taken, for a screen that
     * has to be left before the activity can close.
     */
    private fun capture(
        name: String,
        dark: Boolean,
        xrStepBack: Float = WORKSPACE_STEP_BACK_M,
        afterCapture: () -> Unit = {},
        navigate: () -> Unit,
    ) {
        applyTheme(dark)
        ActivityScenario.launch<MainActivity>(marketingLaunch()).use { scenario ->
            enterFullSpaceIfAsked(scenario)
            navigate()
            // Marketing shots must show the screen, not the IME. Search auto-focuses
            // its field (and calls keyboardController.show()), and a soft keyboard
            // raised on one screen persists at the window level into later captures.
            // Dismiss it before settling so the keyboard never bleeds into a frame.
            hideKeyboardIfShown()
            shoot(name, xrStepBack)
            afterCapture()
        }
    }

    /**
     * Dismiss the soft keyboard iff it is currently shown, then dispatch a single
     * back press — which the system routes to the IME to hide it. The guard
     * matters: a back press with no keyboard up would instead pop the navigation
     * stack and ruin the capture.
     *
     * Whether it is shown comes from `dumpsys input_method` (`mInputShown`). The
     * accessibility window list is the fallback only: on Android XR it lists the
     * IME window ([AccessibilityWindowInfo.TYPE_INPUT_METHOD]) while the keyboard
     * is hidden, and the back press then closed the open chat thread.
     */
    private fun hideKeyboardIfShown() {
        val shownFlag =
            Regex("""mInputShown=(true|false)""")
                .find(device.executeShellCommand("dumpsys input_method"))
                ?.groupValues
                ?.get(1)
        val keyboardShown =
            if (shownFlag != null) {
                shownFlag == "true"
            } else {
                val windows = InstrumentationRegistry.getInstrumentation().uiAutomation.windows
                val listed = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                // The returned infos are caller-owned pooled instances on API 28–32
                // (our minSdk floor); release them so the journey doesn't leak across
                // its eight captures. recycle() is a documented no-op from API 33 on.
                @Suppress("DEPRECATION")
                windows.forEach { it.recycle() }
                listed
            }
        if (keyboardShown) {
            device.pressBack()
            device.waitForIdle()
        }
    }

    /**
     * A node of the app described [desc]. Limited to the app's package because
     * other windows can carry the same description: on Android XR, SystemUI's
     * notification shade is a "Notifications" node covering the display, and a
     * tap on it lands on the environment and hides the app's panel.
     */
    private fun appDesc(desc: String): BySelector = By.pkg(BuildConfig.APPLICATION_ID).desc(desc)

    /** With `expectWindowBounds`, fail [name] unless the resumed activity's window has those bounds. */
    private fun assertWindowBounds(name: String) {
        val expected = expectWindowBounds ?: return
        // WindowMetrics is API 30+; the desktop image that passes the argument is far newer.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        var actual: Rect? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            actual =
                resumed
                    .firstOrNull()
                    ?.windowManager
                    ?.currentWindowMetrics
                    ?.bounds
        }
        if (actual != expected) {
            throw AssertionError("$name: the app's window is $actual, not $expected; not capturing it")
        }
    }

    /**
     * Open the top-level destination labelled [label] (one of the
     * `main_shell_tab_*` strings). The label is read from the app's resources
     * in the capture's locale, which is what the navigation item is described
     * with.
     */
    private fun openTab(
        @StringRes label: Int,
    ) {
        val desc = appString(label)
        tap(appDesc(desc)) { "$desc navigation item" }
    }

    /**
     * The XR runtime lets go of the surface of a closed video when it
     * is garbage collected, and aborts the process, and the run with it, if
     * the activity is destroyed before that (nubecita-l8ls.13).
     */
    private fun releaseClosedXrSurfaces() {
        repeat(XR_SURFACE_GC_ROUNDS) {
            Runtime.getRuntime().gc()
            Runtime.getRuntime().runFinalization()
            Thread.sleep(SETTLE_MS)
        }
    }

    /** Open the post of [list] whose text contains [text] and wait for its thread. */
    private fun openPost(
        text: String,
        list: String = FEED_LIST,
    ) {
        scrollListTo(By.pkg(BuildConfig.APPLICATION_ID).textContains(text), list).press()
        awaitTag(POST_DETAIL_LIST)
    }

    /**
     * Click this node. In XR Full Space through an accessibility action: a
     * node's bounds are those of its own window, and an injected touch goes to
     * the main panel whatever window the node is in.
     */
    private fun UiObject2.press() {
        if (!xrFullSpace) return click()
        var node: AccessibilityNodeInfo? = accessibilityNodeInfo
        while (node != null && !node.isClickable) node = node.parent
        if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) {
            throw AssertionError("Could not click '${text ?: contentDescription ?: resourceName}'")
        }
    }

    private fun UiObject2.perform(action: Int): Boolean = accessibilityNodeInfo.performAction(action)

    /**
     * With `xrFullSpace`, move the just-launched activity to Full Space (each
     * test launches a new task, which starts in Home Space) and wait until the
     * system reports it.
     */
    private fun enterFullSpaceIfAsked(scenario: ActivityScenario<MainActivity>) {
        if (!xrFullSpace) return
        scenario.onActivity { activity ->
            when (val result = Session.create(activity)) {
                is SessionCreateSuccess -> result.session.scene.requestFullSpace()
                else -> throw AssertionError("No XR session for Full Space: $result")
            }
        }
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!device.executeShellCommand("dumpsys activity activities").contains("xrDesktopMode=full-space")) {
            if (SystemClock.uptimeMillis() > deadline) throw AssertionError("The app did not enter Full Space")
            Thread.sleep(POLL_MS)
        }
        device.waitForIdle()
    }

    /** Wait for a Compose testTag (surfaced as a bare resource-id) to appear. */
    private fun awaitTag(resId: String) {
        device.wait(Until.findObject(By.res(resId)), WAIT_MS)
            ?: throw AssertionError(
                "Tag '$resId' did not appear within ${WAIT_MS}ms — verify the bench fake " +
                    "is bound and the testTag is still applied.",
            )
    }

    /**
     * Wait for the feed, and for it to be the Following timeline. The feed
     * pager has been seen to move to Discover on its own a moment after a
     * launch (about every other launch, no touch involved), and every feed
     * capture here is written against Following: without this the journey
     * passed with the wrong feed in the frame.
     */
    private fun awaitFollowingFeed() {
        awaitTag(FEED_LIST)
        // The move comes within a few frames of the first one: look after it.
        device.waitForIdle()
        Thread.sleep(SETTLE_MS)
        val label = By.pkg(BuildConfig.APPLICATION_ID).text(FOLLOWING_FEED_NAME)
        // The chip is the label's parent, and the selected state is the chip's.
        val selectedChip = By.pkg(BuildConfig.APPLICATION_ID).selected(true).hasChild(By.text(FOLLOWING_FEED_NAME))
        val chipLabel =
            device.wait(Until.findObject(label), WAIT_MS)
                ?: throw AssertionError("The '$FOLLOWING_FEED_NAME' feed chip is not on screen")
        if (!device.hasObject(selectedChip)) {
            Log.w(TAG, "The feed opened on another feed; going back to $FOLLOWING_FEED_NAME")
            chipLabel.press()
            if (!device.wait(Until.hasObject(selectedChip), WAIT_MS)) {
                throw AssertionError("The '$FOLLOWING_FEED_NAME' feed did not open")
            }
            device.waitForIdle()
        }
        awaitTag(FEED_LIST)
    }

    /** Tap the first node matching [selector], failing with [describe] if absent. */
    private fun tap(
        selector: BySelector,
        describe: () -> String,
    ) {
        val node =
            device.wait(Until.findObject(selector), WAIT_MS)
                ?: throw AssertionError("Could not find ${describe()} within ${WAIT_MS}ms")
        node.press()
        device.waitForIdle()
    }

    /** Find [selector] in the feed, or in another [list], scrolling down up to [SCROLL_TRIES] times if needed. */
    private fun scrollListTo(
        selector: BySelector,
        list: String = FEED_LIST,
    ): UiObject2 {
        repeat(SCROLL_TRIES) {
            device.findObject(selector)?.let { return it }
            val scrollable = device.findObject(By.res(list))
            if (xrFullSpace) {
                scrollable?.perform(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                // It is animated, and a row found on the way may not stay.
                Thread.sleep(SETTLE_MS)
            } else {
                scrollable?.scroll(Direction.DOWN, SCROLL_PERCENT)
            }
            device.waitForIdle()
        }
        // Final attempt waits a full window: a tile that just scrolled into view
        // may not have composed its node yet, and a non-blocking findObject would
        // miss it and fail spuriously on slower devices.
        return device.wait(Until.findObject(selector), WAIT_MS)
            ?: throw AssertionError("$selector not found after $SCROLL_TRIES scrolls of $list")
    }

    /**
     * Scroll [list] back to its top, in XR. The feed needs it too: it opens
     * where the last capture left it.
     */
    private fun scrollToTop(list: String) {
        repeat(SCROLL_TRIES) {
            if (device.findObject(By.res(list))?.perform(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != true) return
            Thread.sleep(SETTLE_MS)
        }
    }

    private companion object {
        // Tags contracted with the feature modules (mirrors the macrobench
        // FEED_LIST_RES_ID convention); single-arg By.res matches the
        // unqualified resource-id Compose emits under testTagsAsResourceId.
        const val TAG = "MarketingJourney"

        // Every stage of an activity that has not been destroyed.
        val LIVE_STAGES = listOf(Stage.PRE_ON_CREATE, Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.RESTARTED)
        const val FEED_LIST = "feed_list"
        const val TRANSLATE_CHIP = "post_card_translate_chip"
        const val TRENDING_VIDEO_THUMB = "trending_video_thumb"

        // The marketing scenario's third trending video is 16:9, the first is tall.
        const val TRENDING_WIDE_VIDEO = 2
        const val VIDEO_FEED = "video_feed"
        const val VIDEO_FEED_CAPTION = "video_feed_caption"
        const val VIDEO_FEED_PAUSE_INDICATOR = "video_feed_pause_indicator"
        const val CINEMA_QUEUE = "video_player_more_videos"
        const val COMPOSER_TEXT_FIELD = "composer_text_field"
        const val CHAT_CONVO_ITEM = "chat_convo_item"
        const val CHAT_THREAD_LIST = "chat_thread_list"
        const val PROFILE_LIST = "profile_list"
        const val POST_DETAIL_LIST = "post_detail_list"

        // The launch extra the bench build reads its scenario from
        // (BenchAccountScenario in :core:profile's bench source set, which
        // this source set, shared with the production flavor, cannot name).
        const val SCENARIO_EXTRA = "scenario"
        const val SCENARIO_MARKETING = "marketing"

        // The foreign-language posts of the marketing fixtures
        // (scripts/benchmark/bench_marketing_content.py).
        val TRANSLATED_LANGUAGES = setOf("ja", "fr")

        // A pinned feed's name comes from the fixtures, not from a string
        // resource, so it reads the same in every locale.
        const val DISCOVER_FEED_NAME = "Discover"
        const val FOLLOWING_FEED_NAME = "Following"

        // The first trend Explore lists in the marketing scenario
        // (BenchFakeExploreRepository in :feature:search:impl's bench source
        // set). Fixture text too, so the same in every locale.
        const val EXPLORE_FIRST_TREND = "Wildflower season"

        // Deep link into the marketing gallery post (gallery_post in
        // scripts/benchmark/bench_marketing_content.py). The rkey is a valid 13-char TID so the post
        // deep-link matcher (isValidRkey) accepts it.
        const val POST_DEEPLINK_URI = "https://bsky.app/profile/jess.trails/post/ridgewalk2357"

        // Where the first translated post's chip is dragged to: high enough
        // that the post under it, with its photo, is in the capture too.
        const val TRANSLATED_POST_HEIGHT = 0.26f
        const val MAX_TRANSLATE_TAPS = 4

        // The posts in other languages that the translate capture shows.
        const val TRANSLATED_POSTS = 2
        const val DRAG_STEPS = 120

        const val DRAG_START_OFFSET_PX = 60

        // Text of the marketing fixtures' posts that the XR captures open.
        const val QUOTE_POST_TEXT = "Jonas once told me"
        const val TRANSLATED_POST_TEXT = "今朝の代々木公園"
        const val OWN_POST_TEXT = "The poppies are out along"
        const val GALLERY_PHOTO_ALT = "A wide valley under broken cloud"
        const val COMPOSED_POST_TEXT = "Up on the ridge before the sun was. Worth every step of the climb."

        // How far back an XR capture is taken from. Measured on
        // Nubecita_Bench_XR, against the store crop in the Fastfile.
        const val WORKSPACE_STEP_BACK_M = 0.35f
        const val CINEMA_STEP_BACK_M = 0.35f
        const val PHOTOS_STEP_BACK_M = 1.15f

        const val XR_SURFACE_GC_ROUNDS = 3

        // Long enough for the first frames to decode and the clip to be a few
        // seconds in; the shortest bundled clip is nine seconds.
        const val VIDEO_PLAYING_MS = 3_500L
        const val TWO_PANE_MIN_WIDTH_DP = 840
        const val TEST_LOCALE_ARG = "testLocale"
        const val WAIT_MS = 10_000L
        const val SETTLE_MS = 1_200L
        const val POLL_MS = 200L

        // Half-list steps: on a phone-shaped folded display a scroll of 80% of
        // the list flung a row past between two looks.
        const val SCROLL_PERCENT = 0.5f
        const val SCROLL_TRIES = 30

        @JvmField
        @ClassRule
        val localeTestRule = LocaleTestRule()

        /** Hand the app back in the device's language; see [applyCaptureLocale]. */
        @JvmStatic
        @AfterClass
        fun clearCaptureLocale() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext
                .getSystemService(LocaleManager::class.java)
                .applicationLocales = LocaleList.getEmptyLocaleList()
        }
    }
}
