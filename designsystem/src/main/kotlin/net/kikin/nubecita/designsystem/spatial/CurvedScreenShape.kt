@file:SuppressLint("RestrictedApi") // Shape.CustomMesh and mediaBlendingMode: see showCurved.

package net.kikin.nubecita.designsystem.spatial

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.PorterDuff
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.scenecore.SurfaceEntity
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

/**
 * Curves the screen, in metres. The surface stays, so a video on it plays on.
 *
 * `CustomMesh` is not public API in scenecore 1.0 or 1.1, and there is no public way to curve a
 * rectangular video. Keep it in this file: if an update of the library breaks it, this file and the
 * "Curved screen" button go, and the flat screen is unaffected.
 */
internal fun SurfaceEntity.showCurved(
    width: Float,
    height: Float,
    radius: Float,
) {
    val mesh = arcMesh(width, height, radius)
    // The runtime draws a mesh at the size of the Quad before it: a 2 x 1 m screen twice as wide.
    shape = SurfaceEntity.Shape.Quad(FloatSize2d(1f, 1f))
    shape =
        SurfaceEntity.Shape.CustomMesh(
            leftEye =
                SurfaceEntity.Shape.TriangleMesh(
                    positions = mesh.positions.toDirectBuffer(),
                    texCoords = mesh.texCoords.toDirectBuffer(),
                    indices = mesh.indices.toDirectBuffer(),
                ),
            rightEye = null,
        )
}

/** Makes the screen see-through, for what is only there to be selected. Restricted like the curve that needs it. */
internal fun SurfaceEntity.showNothing() {
    mediaBlendingMode = SurfaceEntity.MediaBlendingMode.TRANSPARENT
    // One empty frame: without any, the runtime draws the last picture it had, the video.
    val surface = getSurface()
    val canvas = surface.lockCanvas(null)
    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
    surface.unlockCanvasAndPost(canvas)
}

private fun FloatArray.toDirectBuffer(): FloatBuffer =
    ByteBuffer
        .allocateDirect(size * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(this)
        .apply { rewind() }

private fun IntArray.toDirectBuffer(): IntBuffer =
    ByteBuffer
        .allocateDirect(size * Int.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .asIntBuffer()
        .put(this)
        .apply { rewind() }
