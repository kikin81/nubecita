package net.kikin.nubecita.feature.videoplayer.impl.ui

import androidx.compose.foundation.layout.GridConfigurationScope
import androidx.compose.foundation.layout.GridTrackSize
import androidx.compose.ui.unit.dp

/**
 * Named areas of the fullscreen player's single [androidx.compose.foundation.layout.Grid].
 *
 * The children are tagged once with `Modifier.gridItem(areaId = ...)` and never
 * move in the composition. Only the [VideoPlayerGridConfiguration] that maps
 * these ids to physical cells changes with the device posture.
 */
internal enum class VideoPlayerArea {
    /** Poster + Media3 `PlayerSurface`. */
    Player,

    /** Chrome: close, transport, seek bar, post actions. */
    Controller,
}

/**
 * The two geometries of the player grid. Both place the SAME two children, so
 * switching between them is a measure-only change: `Grid` reads its config
 * lambda during the measure pass, which means a fold or unfold relayouts the
 * player without recomposing it, and the `PlayerSurface` (a `SurfaceView`) is
 * never detached or recreated.
 *
 * The lambdas are stable singletons on purpose. A config lambda allocated
 * inline at the call site would get a new identity on every recomposition and
 * the position-polling tick recomposes this screen four times a second.
 */
internal object VideoPlayerGridConfiguration {
    /**
     * Flat posture: one cell. Both areas map to it and the controller overlays
     * the player because `Grid` draws children in declaration order.
     */
    val Default: GridConfigurationScope.() -> Unit = {
        column(1f)
        row(1f)
        area(areaId = VideoPlayerArea.Player, row = 1, column = 1)
        area(areaId = VideoPlayerArea.Controller, row = 1, column = 1)
    }

    /**
     * Tabletop posture: two half-height rows. The player sits on the upright
     * half above the fold, the controller on the flat half below it.
     */
    val Tabletop: GridConfigurationScope.() -> Unit = {
        column(1f)
        row(0.5f)
        row(0.5f)
        area(areaId = VideoPlayerArea.Player, row = 1, column = 1)
        area(areaId = VideoPlayerArea.Controller, row = 2, column = 1)
    }
}

/**
 * Named areas of the chrome's own grid. Same idea one level down: the three
 * bands are declared once and only their cells change.
 */
internal enum class VideoPlayerChromeArea {
    /** Close button. */
    TopBar,

    /** Skip back, play/pause, skip forward, plus the mute / pop-out row. */
    Transport,

    /** Seek bar, time labels, post action group. */
    BottomBar,
}

internal object VideoPlayerChromeGridConfiguration {
    /**
     * Overlay: one cell, the bands are pinned to its top, center and bottom
     * edges by their `gridItem` alignment. Identical to the previous `Box`.
     *
     * Below [OVERLAY_MIN_HEIGHT] the centered transport cluster (with its mute
     * / pop-out row) reaches down into the bottom band, and the seek bar,
     * drawn later, takes the touches: on a folded phone in landscape (443dp)
     * the pop-out button seeked the video instead of opening picture-in-picture
     * (nubecita-96l4.2.3). So a short window gets the [Stacked] rows. The
     * choice is made here, in the measure pass, so resizing or rotating is a
     * relayout and never a recomposition.
     */
    val Overlay: GridConfigurationScope.() -> Unit = {
        if (constraints.maxHeight.toDp() < OVERLAY_MIN_HEIGHT) {
            stackedTracks()
        } else {
            column(1f)
            row(1f)
            area(areaId = VideoPlayerChromeArea.TopBar, row = 1, column = 1)
            area(areaId = VideoPlayerChromeArea.Transport, row = 1, column = 1)
            area(areaId = VideoPlayerChromeArea.BottomBar, row = 1, column = 1)
        }
    }

    /**
     * Stacked: three rows. The half-height tabletop panel is too short for the
     * centered transport cluster to clear the bottom band when they share a
     * cell, so each band gets its own track. The middle track takes whatever
     * the two content-sized bands leave.
     */
    val Stacked: GridConfigurationScope.() -> Unit = { stackedTracks() }

    private fun GridConfigurationScope.stackedTracks() {
        column(1f)
        row(GridTrackSize.Auto)
        row(minmax(0.dp, 1.fr))
        row(GridTrackSize.Auto)
        area(areaId = VideoPlayerChromeArea.TopBar, row = 1, column = 1)
        area(areaId = VideoPlayerChromeArea.Transport, row = 2, column = 1)
        area(areaId = VideoPlayerChromeArea.BottomBar, row = 3, column = 1)
    }

    /**
     * Orbiter: the Stacked rows, but every track sized to its content. An Orbiter
     * is measured against the whole window, so a flexible row or column would
     * stretch the floating controls to the window's size.
     */
    val Orbiter: GridConfigurationScope.() -> Unit = {
        column(ORBITER_CHROME_WIDTH)
        row(GridTrackSize.Auto)
        row(GridTrackSize.Auto)
        row(GridTrackSize.Auto)
        area(areaId = VideoPlayerChromeArea.TopBar, row = 1, column = 1)
        area(areaId = VideoPlayerChromeArea.Transport, row = 2, column = 1)
        area(areaId = VideoPlayerChromeArea.BottomBar, row = 3, column = 1)
    }
}

/**
 * The shortest chrome that can overlay its three bands in one cell without the
 * centered transport cluster (about 130dp) reaching the bottom band (about
 * 145dp plus the navigation bar): about 470dp, with some room to spare. Phones
 * in portrait, tablets and unfolded foldables are taller; phones and folded
 * foldables in landscape, and short desktop windows, are not.
 */
internal val OVERLAY_MIN_HEIGHT = 520.dp

/** Width of the XR controls Orbiter: wide enough for a usable seek bar. */
private val ORBITER_CHROME_WIDTH = 480.dp
