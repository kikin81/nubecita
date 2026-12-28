package net.kikin.nubecita.core.preferences

import kotlinx.coroutines.flow.Flow

/**
 * Whether video is shown on a curved screen in Android XR Full Space (the player's "Curved screen"
 * button). Flat until the wearer picks the other one.
 *
 * Its own small preference for the same reason as [CompanionPanelPreference].
 */
interface CurvedScreenPreference {
    val isCurved: Flow<Boolean>

    suspend fun setCurved(curved: Boolean)
}
