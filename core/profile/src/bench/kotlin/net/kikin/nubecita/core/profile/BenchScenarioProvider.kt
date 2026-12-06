package net.kikin.nubecita.core.profile

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * Bench only: applies the [BenchAccountScenario] named in a launch intent's
 * `scenario` extra before the activity is created, so the main shell's first
 * frame already sees that account:
 *
 * `adb shell am start -n net.kikin.nubecita/.MainActivity --es scenario new_account`
 *
 * A provider runs before `Application.onCreate` without touching `src/main`:
 * the production build has no scenario code at all.
 */
internal class BenchScenarioProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? Application ?: return false
        app.registerActivityLifecycleCallbacks(ScenarioFromLaunch)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}

private object ScenarioFromLaunch : Application.ActivityLifecycleCallbacks {
    override fun onActivityPreCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) {
        // A recreated activity keeps its scenario, and a launch without the
        // extra (or with a name this module doesn't know) keeps the current one.
        if (savedInstanceState != null) return
        val scenario = activity.intent?.getStringExtra(BenchAccountScenario.EXTRA)?.let(BenchAccountScenario::of) ?: return
        BenchAccountGraph.setScenario(scenario)
    }

    override fun onActivityCreated(
        activity: Activity,
        savedInstanceState: Bundle?,
    ) = Unit

    override fun onActivityStarted(activity: Activity) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(
        activity: Activity,
        outState: Bundle,
    ) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
