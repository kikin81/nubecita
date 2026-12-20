package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.metadata

/**
 * Tags a Navigation 3 `entry` as "present me over the screen I was opened from:
 * as a bottom sheet below 840dp wide, as a centered dialog from 840dp." Pass to
 * `entry(metadata = …)`; the `:app` `AdaptiveSheetSceneStrategy` reads
 * [AdaptiveSheetKey] and does the rest. The route is pushed like any other
 * (`navState.add(route)`) and closing the sheet or dialog pops it.
 *
 * Use it for a short card that belongs to the screen behind it (the live card).
 * A full screen that should become a dialog on a tablet is [adaptiveDialog]
 * instead: that one is full-screen on a phone, this one never is.
 *
 * The entry's content is the card's body only. It must not draw a sheet, a
 * dialog, a scrim or a drag handle of its own, and it should wrap its height:
 * the sheet and the dialog both size to it and scroll it when it is taller than
 * the window.
 *
 * Pure data (navigation3-runtime only) so feature modules can reference it.
 */
fun adaptiveSheet(): Map<String, Any> = metadata { put(AdaptiveSheetKey, true) }

/** Metadata marker read by `AdaptiveSheetSceneStrategy`. See [adaptiveSheet]. */
object AdaptiveSheetKey : NavMetadataKey<Boolean>
