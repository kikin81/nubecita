package net.kikin.nubecita.window

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import net.kikin.nubecita.BuildConfig
import net.kikin.nubecita.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The system's "New window" button starts the launcher activity again, which is `singleTask`:
 * the main window gets the intent and has to open the window itself.
 *
 * Bench only, like the other tests of the real activity: it starts signed in. For a phone or a
 * foldable: on a desktop the scenario can't finish the main activity after another window opened.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class NewWindowRequestTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @get:Rule
    val grantNotifications: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        assumeTrue("Needs the bench flavor", BuildConfig.FLAVOR == "bench")
        hiltRule.inject()
    }

    @Test
    fun theSystemsNewWindowButtonOpensAWindow() {
        ActivityScenario.launch(MainActivity::class.java).use {
            context.startActivity(launcherIntent(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK))
            assertEquals(1, windowsAfter(wanted = 1))
        }
    }

    @Test
    fun theLauncherIconOpensNone() {
        ActivityScenario.launch(MainActivity::class.java).use {
            context.startActivity(launcherIntent(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            assertEquals(0, windowsAfter(wanted = 1))
        }
    }

    private fun launcherIntent(flags: Int) =
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(context, MainActivity::class.java)
            .setFlags(flags)

    /**
     * How many extra windows there are, as soon as there are [wanted] or after a few seconds.
     * Closes them again.
     */
    private fun windowsAfter(wanted: Int): Int {
        val end = SystemClock.uptimeMillis() + WAIT_MS
        var count: Int
        do {
            SystemClock.sleep(POLL_MS)
            count = 0
            instrumentation.runOnMainSync { count = extraWindows().size }
        } while (count < wanted && SystemClock.uptimeMillis() < end)
        instrumentation.runOnMainSync { extraWindows().forEach(Activity::finishAndRemoveTask) }
        return count
    }

    /** Main thread only. */
    private fun extraWindows(): List<Activity> {
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        return listOf(Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED)
            .flatMap(monitor::getActivitiesInStage)
            .filter { it is WindowActivity }
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 200L
    }
}
