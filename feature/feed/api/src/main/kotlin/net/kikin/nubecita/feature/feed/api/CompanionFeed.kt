package net.kikin.nubecita.feature.feed.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * A pinned feed in the third panel of the Android XR workspace. Never on a back stack: the main
 * shell shows it beside whatever is.
 *
 * Unlike [FeedView] it has nothing to go back to, and its videos wait for a tap: the app has one
 * video player, which belongs to the panel being read.
 *
 * @property isList [feedUri] is a list of accounts and not a feed generator.
 */
@Serializable
data class CompanionFeed(
    val feedUri: String,
    val displayName: String,
    val isList: Boolean,
) : NavKey
