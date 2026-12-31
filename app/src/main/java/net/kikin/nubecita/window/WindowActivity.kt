package net.kikin.nubecita.window

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * An extra window of the app, beside `MainActivity`: the whole app, open on one post, profile or
 * photo, or on its own Home feed.
 *
 * Its manifest entry gives it a task affinity of its own, so the launcher, a notification and
 * the sign-in redirect never land in its task. Only the app itself can start it.
 */
@AndroidEntryPoint
class WindowActivity : AppWindowActivity() {
    override val appWindow = AppWindow.Extra

    /** Whoever opens a window from the app is past the intro. */
    override val introSeen: Flow<Boolean> = flowOf(true)

    override fun onWindowCreated(savedInstanceState: Bundle?) {
        // A recreated window restores its own stacks; the intent would push the route again.
        if (savedInstanceState != null) return
        intent.route()?.let(deepLinkRouter::tryPublish)
    }

    companion object {
        private const val SCHEME = "nubecita-window"

        /** Opens a new window on [route] or on Home, beside the current one where the system can. */
        fun intent(
            context: Context,
            route: NavKey? = null,
        ): Intent =
            Intent(context, WindowActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                        Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT,
                )
                // Data, not an extra: after an app update the system opens the window again from
                // its intent, without the extras.
                .setData(route?.let { Uri.fromParts(SCHEME, WindowRoute.encode(it), null) })

        private fun Intent.route(): NavKey? = data?.takeIf { it.scheme == SCHEME }?.schemeSpecificPart?.let(WindowRoute::decode)
    }
}
