package net.kikin.nubecita.feature.notifications.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Notifications in the third panel of the Android XR workspace. Never on a back stack: the main
 * shell shows it beside whatever is.
 *
 * Not [NotificationsTab]: that screen marks everything as read when its tab is left, and this one is
 * on screen all the time without anyone having looked at it.
 */
@Serializable
data object CompanionNotifications : NavKey
