package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import javax.inject.Inject

internal class DefaultNavigator
    @Inject
    constructor(
        @StartDestination start: NavKey,
        private val deepLinkRouter: DeepLinkRouter,
    ) : Navigator {
        override val backStack: SnapshotStateList<NavKey> = mutableStateListOf(start)

        private var pushGuard: PushGuard? = null

        override fun goTo(key: NavKey) {
            if (pushGuard?.mayPush(key, TargetStack.Outer) == false) return
            backStack.add(key)
        }

        override fun setPushGuard(guard: PushGuard?) {
            pushGuard = guard
        }

        override fun goBack() {
            // Never empty the stack: the outer NavDisplay requires >= 1 entry, so a
            // double-pop — an effect-driven goBack (VideoPlayer NavigateBack /
            // MediaViewer onDismiss) racing the NavDisplay back handler, or a rapid
            // double back — would otherwise crash it with "NavDisplay backstack
            // cannot be empty" (nubecita-yqva). At the root there is nothing to pop;
            // the platform's own back handling (finish the Activity) takes over.
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        }

        override fun closeAndOpenInMainShell(key: NavKey) {
            // At the root there is no outer screen to close, and MainShell may
            // never collect: after replaceTo(Login) the route would wait for
            // the next session.
            if (backStack.size <= 1) return
            deepLinkRouter.tryPublish(key)
            goBack()
        }

        override fun replaceTo(key: NavKey) {
            // No-op when the stack is already a single-entry stack on this key
            // — without the guard, a second `replaceTo(SameKey)` would
            // clear+re-add the entry, dropping any `rememberSaveable` /
            // ViewModel state the destination accumulated since the first call.
            // This matters for the onboarding → login path where both the
            // screen Composable (on persistence success) and `MainActivity`'s
            // reactive collector (on the flag flip) try to navigate to
            // `Login`; with idempotent `replaceTo`, whichever lands first does
            // real work and the second is a no-op.
            if (backStack.size == 1 && backStack[0] == key) return
            backStack.clear()
            backStack.add(key)
        }
    }
