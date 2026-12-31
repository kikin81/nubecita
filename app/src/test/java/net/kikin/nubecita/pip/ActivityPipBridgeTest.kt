package net.kikin.nubecita.pip

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import net.kikin.nubecita.core.video.OpenedVideo
import net.kikin.nubecita.core.video.PipController
import net.kikin.nubecita.core.video.SharedVideoPlayer
import net.kikin.nubecita.core.video.VideoWindows
import net.kikin.nubecita.core.video.WindowPlayback
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ActivityPipBridgeTest {
    private val activity = mockk<ComponentActivity>(relaxed = true)
    private val packageManager = mockk<PackageManager>(relaxed = true)
    private val lifecycle = mockk<Lifecycle>(relaxed = true)
    private val pipController = mockk<PipController>(relaxed = true)
    private val sharedVideoPlayer = mockk<SharedVideoPlayer>(relaxed = true)

    private val windows = VideoWindows()
    private val thisWindow = WindowPlayback(windows)
    private val otherWindow = WindowPlayback(windows)
    private val openedVideo = mockk<OpenedVideo>(relaxed = true)

    private val isInPipFlow = MutableStateFlow(false)
    private val lifecycleObserverSlot = slot<DefaultLifecycleObserver>()
    private val receiverSlot = slot<BroadcastReceiver>()
    private val pipModeListenerSlot = slot<Consumer<PictureInPictureModeChangedInfo>>()

    @BeforeEach
    fun setUp() {
        thisWindow.take(openedVideo)
        mockkStatic(androidx.core.content.ContextCompat::class)
        every {
            androidx.core.content.ContextCompat
                .registerReceiver(any(), capture(receiverSlot), any(), any())
        } returns null

        every { activity.packageManager } returns packageManager
        every { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) } returns true
        every { activity.lifecycle } returns lifecycle
        every { pipController.isInPip } returns isInPipFlow
        every { sharedVideoPlayer.isPlaying } returns MutableStateFlow(false)
        every { sharedVideoPlayer.isEnded } returns MutableStateFlow(false)
        every { sharedVideoPlayer.videoAspectRatio } returns MutableStateFlow(null)
        every { activity.lifecycle.addObserver(capture(lifecycleObserverSlot)) } returns Unit
        every { activity.addOnPictureInPictureModeChangedListener(capture(pipModeListenerSlot)) } returns Unit
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(androidx.core.content.ContextCompat::class)
    }

    @Test
    fun `pipModeListener updates pipController isInPip`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()

        assertTrue(pipModeListenerSlot.isCaptured)
        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        verify { pipController.setInPip(activity, true) }

        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(false))
        verify { pipController.setInPip(activity, false) }
    }

    @Test
    fun `onStop when in PiP resets isInPip and pauses playback`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()

        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        assertTrue(lifecycleObserverSlot.isCaptured)

        val owner = mockk<LifecycleOwner>()
        lifecycleObserverSlot.captured.onStop(owner)

        verify(exactly = 1) { pipController.setInPip(activity, false) }
        verify(exactly = 1) { sharedVideoPlayer.pause() }
    }

    @Test
    fun `onStop when NOT in PiP does not pause playback or reset isInPip`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()

        assertTrue(lifecycleObserverSlot.isCaptured)

        val owner = mockk<LifecycleOwner>()
        lifecycleObserverSlot.captured.onStop(owner)

        verify(exactly = 0) { pipController.setInPip(activity, false) }
        verify(exactly = 0) { sharedVideoPlayer.pause() }
    }

    @Test
    fun `stop unregisters observers and resets isInPip if in PiP`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()

        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        bridge.stop()

        verify { activity.lifecycle.removeObserver(lifecycleObserverSlot.captured) }
        verify { activity.removeOnPictureInPictureModeChangedListener(pipModeListenerSlot.captured) }
        verify(exactly = 1) { pipController.setInPip(activity, false) }
        verify(exactly = 1) { sharedVideoPlayer.pause() }
    }

    @Test
    fun `stopping a window leaves another window's picture-in-picture playing`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()
        // The other window is in PiP; this one never was.
        isInPipFlow.value = true

        lifecycleObserverSlot.captured.onStop(mockk())
        bridge.stop()

        verify(exactly = 0) { pipController.setInPip(activity, false) }
        verify(exactly = 0) { sharedVideoPlayer.pause() }
    }

    @Test
    fun `only the window in picture-in-picture answers its play button`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()
        val press = mockk<Intent> { every { action } returns ActivityPipBridge.ACTION_TOGGLE }

        receiverSlot.captured.onReceive(mockk(), press)
        verify(exactly = 0) { sharedVideoPlayer.play() }

        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        receiverSlot.captured.onReceive(mockk(), press)
        verify(exactly = 1) { sharedVideoPlayer.play() }
    }

    @Test
    fun `the play button takes the player back from another window`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()
        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        otherWindow.take(mockk(relaxed = true))

        receiverSlot.captured.onReceive(mockk(), mockk { every { action } returns ActivityPipBridge.ACTION_TOGGLE })

        verify(exactly = 1) { openedVideo.resume() }
        verify(exactly = 0) { sharedVideoPlayer.play() }
    }

    @Test
    fun `closing picture-in-picture leaves another window's video playing`() {
        val bridge = ActivityPipBridge(activity, pipController, sharedVideoPlayer, thisWindow)
        bridge.start()
        pipModeListenerSlot.captured.accept(PictureInPictureModeChangedInfo(true))
        otherWindow.take(mockk(relaxed = true))

        lifecycleObserverSlot.captured.onStop(mockk())

        verify(exactly = 1) { pipController.setInPip(activity, false) }
        verify(exactly = 0) { sharedVideoPlayer.pause() }
    }
}
