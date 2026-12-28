package net.kikin.nubecita.feature.settings.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation 3 destination key for Settings → Third panel: what the third panel of the Android XR
 * workspace shows, off by default.
 *
 * Pushed from a Settings row that only appears on a headset with room for three panels. Tagged
 * `adaptiveDialog()` in `SettingsNavigationModule` like the other Settings sub-pages.
 */
@Serializable
data object CompanionPanelSettings : NavKey
