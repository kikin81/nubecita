package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.metadata

/**
 * Tags an outer-shell `entry` as "draw me over the screen beneath instead of
 * replacing it": full screen on compact windows, a centred dialog over a scrim
 * from 600dp. The screen beneath stays composed, with its ViewModels and
 * loaded lists. `:app`'s `SignInOverlaySceneStrategy` reads [SignInOverlayKey].
 *
 * Only the login screen uses it, so sign-in started while browsing keeps the
 * browsing alive.
 */
fun signInOverlay(): Map<String, Any> = metadata { put(SignInOverlayKey, true) }

/** Metadata marker read by `SignInOverlaySceneStrategy`. See [signInOverlay]. */
object SignInOverlayKey : NavMetadataKey<Boolean>
