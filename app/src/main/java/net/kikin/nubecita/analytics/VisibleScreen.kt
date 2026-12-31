package net.kikin.nubecita.analytics

import androidx.navigation3.runtime.NavKey
import dagger.hilt.android.scopes.ActivityRetainedScoped
import javax.inject.Inject

/**
 * The route the reader is looking at in one app window, from the top of both stacks, and a
 * count of screen visits. The sign-in gate reads it to say which screen a
 * sign-in prompt was on, and to log each prompt once per visit.
 *
 * The outer stack's top wins when it is a tracked screen of its own (login,
 * the media viewer); otherwise, with `Main` on top, the shell's active route
 * is what shows. Written from the host composables, on the main thread.
 */
@ActivityRetainedScoped
class VisibleScreen
    @Inject
    constructor() {
        private var outer: NavKey? = null
        private var shell: NavKey? = null

        /** The route on screen, or null before either stack has reported. */
        var current: NavKey? = null
            private set

        /** Goes up each time [current] changes, so the same route seen again is a new visit. */
        var visit: Int = 0
            private set

        fun onOuterTop(key: NavKey?) {
            outer = key
            update()
        }

        fun onShellTop(key: NavKey?) {
            shell = key
            update()
        }

        private fun update() {
            val now = outer?.takeIf { it.toAnalyticsScreenOrNull() != null } ?: shell
            if (now != current) {
                current = now
                visit++
            }
        }
    }
