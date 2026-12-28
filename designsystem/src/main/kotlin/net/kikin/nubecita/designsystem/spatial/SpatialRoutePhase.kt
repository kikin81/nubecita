package net.kikin.nubecita.designsystem.spatial

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition

/** Where a full-screen route with a layout of its own in Full Space is in its navigation transition. */
enum class SpatialRoutePhase {
    /** The screen it was opened from is still there, and still has the main panel. */
    Opening,
    Open,

    /** The screen below is back and needs the main panel. */
    Closing,
}

/** Null: a host without a transition, so the route is open. */
fun Transition<EnterExitState>?.spatialRoutePhase(): SpatialRoutePhase = if (this == null) SpatialRoutePhase.Open else spatialRoutePhase(currentState, targetState)

internal fun spatialRoutePhase(
    current: EnterExitState,
    target: EnterExitState,
): SpatialRoutePhase =
    when {
        target != EnterExitState.Visible -> SpatialRoutePhase.Closing
        current != EnterExitState.Visible -> SpatialRoutePhase.Opening
        else -> SpatialRoutePhase.Open
    }
