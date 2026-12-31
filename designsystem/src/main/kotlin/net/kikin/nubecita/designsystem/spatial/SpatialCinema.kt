package net.kikin.nubecita.designsystem.spatial

import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.subspace.SceneCoreEntity
import androidx.xr.compose.subspace.SpatialBox
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.subspace.draw.scale
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.rotate
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.subspace.semantics.contentDescription
import androidx.xr.compose.subspace.semantics.semantics
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.InputEvent
import androidx.xr.scenecore.InteractableComponent
import androidx.xr.scenecore.SurfaceEntity

/**
 * The cinema layout for a video in Full Space: the video on a screen of its own in the middle,
 * [mainPane] in the app's main panel on the left of it, [sidePane] on the right and [controls] below.
 *
 * Only for Full Space ([SpatialSessionEnvironment.isSpatialUiEnabled]), and for a full-screen route:
 * nothing else may be using the main panel. [sidePane] and [controls] are windows of their own, with
 * the same limits as the list panel of a [SpatialWorkspace]. The main panel's root takes
 * [workspacePanelKeys] for [WorkspacePanel.Main].
 *
 * @param hasVideo false while the video is loading or failed. There is only [mainPane] then, in the
 *   middle, to say so.
 * @param arePanesShown the panes and the controls come and go together; the video stays.
 * @param aspectRatio width / height of the video, `null` while it is not known.
 * @param hasPicture the video has a picture on the surface. Until then the last video's is still there,
 *   and the screen stays hidden if it would be stretched.
 * @param screenDescription what the video shows, for screen readers.
 * @param isCurved bends the screen around the wearer. Changing it does not touch the surface.
 * @param onSurfaceChange the surface to play the video on, `null` when it is gone.
 * @param onScreenClick the wearer selected the video itself.
 * @param sidePane `null` for none.
 */
@Composable
fun SpatialCinema(
    state: SpatialWorkspaceState,
    phase: SpatialRoutePhase,
    hasVideo: Boolean,
    arePanesShown: Boolean,
    aspectRatio: Float?,
    hasPicture: Boolean,
    screenDescription: String?,
    isCurved: Boolean,
    onSurfaceChange: (Surface?) -> Unit,
    onScreenClick: () -> Unit,
    sidePane: (@Composable () -> Unit)?,
    controls: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    mainPane: @Composable () -> Unit,
) {
    val session = LocalSession.current
    if (session != null) {
        val scale = cinemaScale(session.dpPerMeter())
        val contentLifecycleOwner = LocalLifecycleOwner.current
        ActivitySubspace {
            SpatialBox(SubspaceModifier.scale(scale)) {
                // Asked for while opening too: it changes hands without a moment in Home Space's size.
                if (phase != SpatialRoutePhase.Closing && (arePanesShown || !hasVideo)) {
                    SpatialMainPanel(if (hasVideo) SubspaceModifier.leftPane() else SubspaceModifier.placed(SpatialCinemaDefaults.Status))
                }
                if (phase == SpatialRoutePhase.Open && hasVideo) {
                    CinemaScreen(session, aspectRatio, hasPicture, screenDescription, isCurved, onSurfaceChange, onScreenClick)
                    if (arePanesShown) {
                        if (sidePane != null) {
                            SidePanel(state, WorkspacePanel.Companion, contentLifecycleOwner, SubspaceModifier.rightPane(), sidePane)
                        }
                        SidePanel(state, WorkspacePanel.BottomBar, contentLifecycleOwner, SubspaceModifier.controls(), controls)
                    }
                }
            }
        }
    }
    Box(modifier = modifier.fillMaxSize()) { mainPane() }
}

/** The screen's size when it last had a picture. Not a state: only the composition that sets it reads it. */
private class LastPicture {
    var size: DpSize? = null
}

@Composable
@SubspaceComposable
private fun CinemaScreen(
    session: Session,
    aspectRatio: Float?,
    hasPicture: Boolean,
    screenDescription: String?,
    isCurved: Boolean,
    onSurfaceChange: (Surface?) -> Unit,
    onClick: () -> Unit,
) {
    val currentOnSurfaceChange by rememberUpdatedState(onSurfaceChange)
    val screen = remember(session) { SurfaceEntity.create(session, stereoMode = SurfaceEntity.StereoMode.MONO) }
    DisposableEffect(screen) {
        currentOnSurfaceChange(screen.getSurface())
        onDispose { currentOnSurfaceChange(null) }
    }

    ClickEffect(session, screen, onClick)

    val size = cinemaScreenSize(aspectRatio)
    val lastPicture = remember(screen) { LastPicture() }
    if (hasPicture) lastPicture.size = size
    val isHidden = lastPicture.size?.let { isStretched(picture = it, screen = size) } ?: false
    // Before the new shape is set. The runtime ignores a surface's alpha, so the screen is switched off.
    // A flat one can't be selected then; the panes only stay away when the wearer closed them.
    DisposableEffect(screen, isHidden) {
        screen.setEnabled(!isHidden)
        onDispose { }
    }
    val dpPerMeter = session.dpPerMeter()
    DisposableEffect(screen, size, dpPerMeter, isCurved) {
        val width = size.width.value / dpPerMeter
        val height = size.height.value / dpPerMeter
        if (isCurved) {
            screen.showCurved(width, height, radius = SpatialCinemaDefaults.ScreenSize.width.value / dpPerMeter)
        } else {
            screen.shape = SurfaceEntity.Shape.Quad(FloatSize2d(width, height))
        }
        onDispose { }
    }
    SceneCoreEntity(
        factory = { screen },
        modifier =
            SubspaceModifier
                .width(size.width)
                .height(size.height)
                .semantics { if (screenDescription != null) contentDescription = screenDescription },
    )
    if (isCurved) CurvedScreenHitArea(session, size, onClick)
}

/**
 * What the wearer selects in place of a curved screen, which the runtime gives no hit area: an empty,
 * see-through screen across its opening. Not a panel: that would be one more window to route keys for.
 */
@Composable
@SubspaceComposable
private fun CurvedScreenHitArea(
    session: Session,
    size: DpSize,
    onClick: () -> Unit,
) {
    val hitArea =
        remember(session) {
            SurfaceEntity.create(session, stereoMode = SurfaceEntity.StereoMode.MONO).apply { showNothing() }
        }
    ClickEffect(session, hitArea, onClick)
    val opening = arcOpening(size, radius = SpatialCinemaDefaults.ScreenSize.width)
    val dpPerMeter = session.dpPerMeter()
    DisposableEffect(hitArea, opening, dpPerMeter) {
        hitArea.shape = SurfaceEntity.Shape.Quad(FloatSize2d(opening.size.width.value / dpPerMeter, opening.size.height.value / dpPerMeter))
        onDispose { }
    }
    SceneCoreEntity(factory = { hitArea }, modifier = SubspaceModifier.placed(opening))
}

/** Selecting [entity] with a pinch or a pointer. */
@Composable
internal fun ClickEffect(
    session: Session,
    entity: Entity,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    DisposableEffect(session, entity) {
        val clicks =
            InteractableComponent.create(session) { event ->
                if (event.action == InputEvent.Action.UP) currentOnClick()
            }
        entity.addComponent(clicks)
        onDispose { entity.removeComponent(clicks) }
    }
}

private fun SubspaceModifier.leftPane(): SubspaceModifier {
    val pane = SpatialCinemaDefaults.Pane
    return sized(pane).offset(x = -pane.x, y = pane.y, z = pane.z).rotate(yaw = pane.turn)
}

private fun SubspaceModifier.rightPane(): SubspaceModifier {
    val pane = SpatialCinemaDefaults.Pane
    return placed(pane).rotate(yaw = -pane.turn)
}

private fun SubspaceModifier.controls(): SubspaceModifier {
    val controls = SpatialCinemaDefaults.Controls
    return placed(controls).rotate(pitch = -controls.turn)
}

internal fun SubspaceModifier.placed(placement: CinemaPlacement): SubspaceModifier = sized(placement).offset(x = placement.x, y = placement.y, z = placement.z)

private fun SubspaceModifier.sized(placement: CinemaPlacement): SubspaceModifier = width(placement.size.width).height(placement.size.height)
