package net.kikin.nubecita.navigation

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.components.ActivityComponent
import net.kikin.nubecita.analytics.VisibleScreen
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.Navigator

/**
 * What each app window has for itself. The app can run in more than one window, so where
 * the reader is may never be a process singleton; [NavigationEntryPoint] has what the
 * windows share.
 */
@EntryPoint
@InstallIn(ActivityComponent::class)
interface WindowEntryPoint {
    fun navigator(): Navigator

    fun deepLinkRouter(): DeepLinkRouter

    /**
     * The route on screen across both stacks, written next to each host's
     * `TrackScreenViews` and read by the sign-in gate for its prompts.
     */
    fun visibleScreen(): VisibleScreen
}

/** The [WindowEntryPoint] of the window this is composed in. */
@Composable
internal fun rememberWindowEntryPoint(): WindowEntryPoint {
    val activity: Activity = checkNotNull(LocalActivity.current) { "The shells are composed in an activity" }
    return remember(activity) { EntryPointAccessors.fromActivity(activity, WindowEntryPoint::class.java) }
}
